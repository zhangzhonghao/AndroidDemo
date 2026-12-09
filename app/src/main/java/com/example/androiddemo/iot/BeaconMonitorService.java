package com.example.androiddemo.iot;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.List;

/**
 * 后台蓝牙信标监听前台服务（引擎 A）。
 * 解决小米（HyperOS/MIUI）、一加（ColorOS）等机型对无前台服务应用的后台 BLE 扫描静默冻结问题。
 */
public final class BeaconMonitorService extends Service {

    private static volatile boolean running = false;

    @Nullable
    private BluetoothLeScanner activeScanner;
    private boolean scanning = false;
    private boolean receiverRegistered = false;

    public static boolean isRunning() {
        return running;
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            handleResult(result);
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult result : results) {
                handleResult(result);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            scanning = false;
            BeaconWakeupManager.recordWakeupLog(
                    BeaconMonitorService.this,
                    "前台服务 BLE 扫描失败（错误码：" + errorCode + "）"
            );
        }
    };

    private final BroadcastReceiver bluetoothStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction())) {
                return;
            }
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
            if (state == BluetoothAdapter.STATE_OFF || state == BluetoothAdapter.STATE_TURNING_OFF) {
                stopBleScan();
                BeaconWakeupManager.recordWakeupLog(BeaconMonitorService.this, "系统蓝牙已关闭，暂停后台信标监听");
            } else if (state == BluetoothAdapter.STATE_ON) {
                startBleScan();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        registerBluetoothReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification ongoingNotification = BeaconWakeupManager.buildMonitorServiceNotification(this);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                        BeaconWakeupManager.MONITOR_NOTIFICATION_ID,
                        ongoingNotification,
                        resolveForegroundServiceTypes()
                );
            } else {
                startForeground(
                        BeaconWakeupManager.MONITOR_NOTIFICATION_ID,
                        ongoingNotification
                );
            }
        } catch (RuntimeException e) {
            BeaconWakeupManager.recordWakeupLog(this, "启动前台监听服务失败：" + e.getMessage());
            stopSelf();
            return START_NOT_STICKY;
        }
        startBleScan();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopBleScan();
        unregisterBluetoothReceiver();
        running = false;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @SuppressLint("MissingPermission")
    private void startBleScan() {
        if (scanning) {
            return;
        }
        if (!hasRequiredScanPermission()) {
            BeaconWakeupManager.recordWakeupLog(this, "前台监听服务缺少蓝牙扫描或定位权限");
            return;
        }
        BluetoothAdapter adapter = BleBeaconManager.getBluetoothAdapter(this);
        if (adapter == null || !adapter.isEnabled()) {
            BeaconWakeupManager.recordWakeupLog(this, "系统蓝牙未开启，等待蓝牙开启后恢复监听");
            return;
        }
        BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            BeaconWakeupManager.recordWakeupLog(this, "无法获取 BLE 扫描器");
            return;
        }

        List<ScanFilter> filters = BeaconWakeupManager.buildWakeupScanFilters();
        ScanSettings.Builder settingsBuilder = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                .setReportDelay(0L);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settingsBuilder.setLegacy(false);
        }

        try {
            scanner.startScan(filters, settingsBuilder.build(), scanCallback);
            activeScanner = scanner;
            scanning = true;
            BeaconWakeupManager.recordWakeupLog(this, "前台监听服务已启动，正在后台持续扫描本应用信标");
        } catch (SecurityException | IllegalStateException e) {
            scanning = false;
            BeaconWakeupManager.recordWakeupLog(this, "前台监听服务启动扫描异常：" + e.getMessage());
        }
    }

    @SuppressLint("MissingPermission")
    private void stopBleScan() {
        if (scanning && activeScanner != null && hasRequiredScanPermission()) {
            try {
                activeScanner.stopScan(scanCallback);
            } catch (SecurityException | IllegalStateException ignored) {
            }
        }
        scanning = false;
        activeScanner = null;
    }

    private void handleResult(@Nullable ScanResult result) {
        if (result == null) {
            return;
        }
        BeaconItem item = BeaconParser.parse(result, null, System.currentTimeMillis());
        if (!item.isOwnBeacon) {
            return;
        }
        BeaconWakeupManager.onBackgroundBeaconDetected(this, item, "后台服务");
    }

    private int resolveForegroundServiceTypes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return 0;
        }
        int types = 0;
        boolean hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (hasLocation) {
            types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            boolean hasBtScan = ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED;
            if (hasBtScan) {
                types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
            }
        }
        return types != 0 ? types : ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
    }

    private boolean hasRequiredScanPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void registerBluetoothReceiver() {
        if (receiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(bluetoothStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(bluetoothStateReceiver, filter);
        }
        receiverRegistered = true;
    }

    private void unregisterBluetoothReceiver() {
        if (!receiverRegistered) {
            return;
        }
        try {
            unregisterReceiver(bluetoothStateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        receiverRegistered = false;
    }
}
