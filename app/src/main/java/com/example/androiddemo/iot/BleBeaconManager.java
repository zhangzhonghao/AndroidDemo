package com.example.androiddemo.iot;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.nio.ByteBuffer;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 进程级 BLE iBeacon 广播管理器。
 * 持有信标广播生命周期并监听系统蓝牙开关状态，确保页面退出重进后可准确反映当前信标状态。
 */
public final class BleBeaconManager {

    public static final int APPLE_MANUFACTURER_ID = 0x004C;
    /**
     * 兼容兜底用 16-bit Service UUID（部分国产 ROM 可能拦截或过滤 0x004C 厂商帧，通过扫描响应附带该服务数据确保可识别）。
     */
    public static final String COMPAT_SERVICE_UUID_STR = "0000FEAB-0000-1000-8000-00805F9B34FB";
    public static final UUID DEFAULT_UUID = UUID.fromString("E2C56DB5-DFFB-48D2-B060-D0F5A71096E0");
    public static final int DEFAULT_MAJOR = 1001;
    public static final int DEFAULT_MINOR = 1;
    public static final int DEFAULT_TX_POWER = -59;

    public interface StateListener {
        void onBeaconStateChanged(boolean advertising, @NonNull String statusMessage);
    }

    private static final class Holder {
        private static final BleBeaconManager INSTANCE = new BleBeaconManager();
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArraySet<StateListener> listeners = new CopyOnWriteArraySet<>();

    private volatile boolean advertising = false;
    private volatile boolean starting = false;
    private volatile String statusMessage = "信标未开启";
    private boolean receiverRegistered = false;

    @Nullable
    private BluetoothLeAdvertiser activeAdvertiser;
    @Nullable
    private AdvertiseCallback activeCallback;

    private final BroadcastReceiver bluetoothStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction())) {
                return;
            }
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
            if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                resetState("系统蓝牙已关闭，信标广播已停止");
            } else if (state == BluetoothAdapter.STATE_ON && !advertising) {
                statusMessage = "蓝牙已就绪，信标未开启";
                notifyListeners();
            }
        }
    };

    private BleBeaconManager() {
    }

    @NonNull
    public static BleBeaconManager getInstance() {
        return Holder.INSTANCE;
    }

    public boolean isAdvertising() {
        return advertising;
    }

    @NonNull
    public String getStatusMessage() {
        return statusMessage;
    }

    public void addStateListener(@NonNull StateListener listener) {
        listeners.add(listener);
    }

    public void removeStateListener(@NonNull StateListener listener) {
        listeners.remove(listener);
    }

    /**
     * 每次进入页面时调用，主动校验系统蓝牙和广播器真实状态，并确保系统蓝牙状态监听器已注册。
     */
    public synchronized boolean refreshState(@NonNull Context context) {
        ensureBluetoothStateMonitor(context);
        BluetoothAdapter adapter = getBluetoothAdapter(context);
        if (adapter == null) {
            resetState("当前设备不支持蓝牙");
            return false;
        }
        if (!adapter.isEnabled()) {
            if (advertising || starting) {
                resetState("系统蓝牙未开启，信标已停止");
            } else {
                statusMessage = "系统蓝牙未开启，请先开启蓝牙";
                notifyListeners();
            }
            return false;
        }
        if (!adapter.isMultipleAdvertisementSupported()) {
            resetState("当前设备硬件不支持 BLE 外设广播");
            return false;
        }
        BluetoothLeAdvertiser advertiser = adapter.getBluetoothLeAdvertiser();
        if (advertiser == null) {
            resetState("BLE 广播器不可用");
            return false;
        }
        if (advertising && activeCallback == null) {
            resetState("信标未开启");
            return false;
        }
        if (!advertising && !starting) {
            statusMessage = "信标未开启";
            notifyListeners();
        } else if (advertising) {
            statusMessage = "信标已开启（正在广播 iBeacon 信号）";
            notifyListeners();
        }
        return advertising;
    }

    @SuppressLint("MissingPermission")
    public synchronized void startAdvertising(@NonNull Context context) {
        ensureBluetoothStateMonitor(context);
        if (advertising || starting) {
            notifyListeners();
            return;
        }
        if (!hasAdvertisePermission(context)) {
            statusMessage = "缺少蓝牙广播权限";
            notifyListeners();
            return;
        }
        BluetoothAdapter adapter = getBluetoothAdapter(context);
        if (adapter == null) {
            resetState("当前设备不支持蓝牙");
            return;
        }
        if (!adapter.isEnabled()) {
            resetState("系统蓝牙未开启，请先开启蓝牙");
            return;
        }
        if (!adapter.isMultipleAdvertisementSupported()) {
            resetState("当前设备不支持 BLE 信标广播");
            return;
        }
        BluetoothLeAdvertiser advertiser = adapter.getBluetoothLeAdvertiser();
        if (advertiser == null) {
            resetState("无法获取 BLE 广播器");
            return;
        }

        // 优先使用可发现/可扫描响应模式（附带 Flags 0x06 与 0xFEAB 兼容服务数据），若部分机型提示超长则自动降级为纯 iBeacon 不可连接广播
        startAdvertisingInternal(advertiser, true);
    }

    @SuppressLint("MissingPermission")
    private synchronized void startAdvertisingInternal(
            @NonNull BluetoothLeAdvertiser advertiser,
            boolean withCompatScanResponse) {
        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(withCompatScanResponse)
                .setTimeout(0)
                .build();

        byte[] payload = buildIBeaconPayload(DEFAULT_UUID, DEFAULT_MAJOR, DEFAULT_MINOR, DEFAULT_TX_POWER);
        AdvertiseData data = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addManufacturerData(APPLE_MANUFACTURER_ID, payload)
                .build();

        AdvertiseData scanResponse = null;
        if (withCompatScanResponse) {
            ParcelUuid compatUuid = ParcelUuid.fromString(COMPAT_SERVICE_UUID_STR);
            scanResponse = new AdvertiseData.Builder()
                    .setIncludeDeviceName(false)
                    .setIncludeTxPowerLevel(false)
                    .addServiceUuid(compatUuid)
                    .addServiceData(
                            compatUuid,
                            buildCompatServicePayload(DEFAULT_MAJOR, DEFAULT_MINOR, DEFAULT_TX_POWER)
                    )
                    .build();
        }

        AdvertiseCallback callback = new AdvertiseCallback() {
            @Override
            public void onStartSuccess(AdvertiseSettings settingsInEffect) {
                synchronized (BleBeaconManager.this) {
                    starting = false;
                    advertising = true;
                    statusMessage = withCompatScanResponse
                            ? "信标已开启（iBeacon + 兼容广播中）"
                            : "信标已开启（标准 iBeacon 广播中）";
                }
                notifyListeners();
            }

            @Override
            public void onStartFailure(int errorCode) {
                if (withCompatScanResponse && errorCode == AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE) {
                    // 部分机型可连接模式附加字段较长时，自动降级为精简纯 iBeacon 广播
                    startAdvertisingInternal(advertiser, false);
                    return;
                }
                synchronized (BleBeaconManager.this) {
                    starting = false;
                    advertising = false;
                    activeCallback = null;
                    activeAdvertiser = null;
                    statusMessage = "信标开启失败：" + describeAdvertiseError(errorCode);
                }
                notifyListeners();
            }
        };

        starting = true;
        activeAdvertiser = advertiser;
        activeCallback = callback;
        statusMessage = "正在开启蓝牙信标...";
        notifyListeners();

        try {
            if (scanResponse != null) {
                advertiser.startAdvertising(settings, data, scanResponse, callback);
            } else {
                advertiser.startAdvertising(settings, data, callback);
            }
        } catch (SecurityException | IllegalStateException e) {
            starting = false;
            advertising = false;
            activeCallback = null;
            activeAdvertiser = null;
            statusMessage = "信标开启异常：" + e.getMessage();
            notifyListeners();
        }
    }

    @SuppressLint("MissingPermission")
    public synchronized void stopAdvertising(@NonNull Context context) {
        BluetoothLeAdvertiser advertiser = activeAdvertiser;
        AdvertiseCallback callback = activeCallback;
        if (advertiser != null && callback != null && hasAdvertisePermission(context)) {
            try {
                advertiser.stopAdvertising(callback);
            } catch (SecurityException | IllegalStateException ignored) {
            }
        }
        resetState("信标已关闭");
    }

    /**
     * 按 Apple iBeacon 规范组装 23 字节厂商自定义广播载荷。
     */
    @NonNull
    public static byte[] buildIBeaconPayload(@NonNull UUID uuid, int major, int minor, int txPower) {
        ByteBuffer buffer = ByteBuffer.allocate(23);
        // iBeacon 固定头：类型 0x02，长度 0x15 (21 字节)
        buffer.put((byte) 0x02);
        buffer.put((byte) 0x15);
        buffer.putLong(uuid.getMostSignificantBits());
        buffer.putLong(uuid.getLeastSignificantBits());
        buffer.putShort((short) (major & 0xFFFF));
        buffer.putShort((short) (minor & 0xFFFF));
        buffer.put((byte) txPower);
        return buffer.array();
    }

    /**
     * 组装 7 字节兼容服务数据载荷：[0x02, 0x15, Major(2B), Minor(2B), TxPower(1B)]。
     */
    @NonNull
    public static byte[] buildCompatServicePayload(int major, int minor, int txPower) {
        ByteBuffer buffer = ByteBuffer.allocate(7);
        buffer.put((byte) 0x02);
        buffer.put((byte) 0x15);
        buffer.putShort((short) (major & 0xFFFF));
        buffer.putShort((short) (minor & 0xFFFF));
        buffer.put((byte) txPower);
        return buffer.array();
    }

    public static boolean hasAdvertisePermission(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    @Nullable
    public static BluetoothAdapter getBluetoothAdapter(@NonNull Context context) {
        BluetoothManager manager = (BluetoothManager) context.getApplicationContext()
                .getSystemService(Context.BLUETOOTH_SERVICE);
        return manager != null ? manager.getAdapter() : null;
    }

    private synchronized void ensureBluetoothStateMonitor(@NonNull Context context) {
        if (receiverRegistered) {
            return;
        }
        Context appContext = context.getApplicationContext();
        IntentFilter filter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(bluetoothStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            appContext.registerReceiver(bluetoothStateReceiver, filter);
        }
        receiverRegistered = true;
    }

    private synchronized void resetState(@NonNull String message) {
        starting = false;
        advertising = false;
        activeCallback = null;
        activeAdvertiser = null;
        statusMessage = message;
        notifyListeners();
    }

    private void notifyListeners() {
        final boolean currentAdvertising = advertising;
        final String currentMessage = statusMessage;
        mainHandler.post(() -> {
            for (StateListener listener : listeners) {
                listener.onBeaconStateChanged(currentAdvertising, currentMessage);
            }
        });
    }

    @NonNull
    private static String describeAdvertiseError(int errorCode) {
        switch (errorCode) {
            case AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE:
                return "广播数据超出 31 字节限制";
            case AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS:
                return "系统广播实例数量已达上限";
            case AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED:
                return "广播已处于开启状态";
            case AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED:
                return "设备不支持 BLE 广播特性";
            case AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR:
            default:
                return "蓝牙内部错误（错误码：" + errorCode + "）";
        }
    }
}
