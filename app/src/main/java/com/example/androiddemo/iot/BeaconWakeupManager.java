package com.example.androiddemo.iot;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.ParcelUuid;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.example.androiddemo.R;

import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 蓝牙信标后台唤醒管理器（双引擎：前台常驻监听服务 + 系统 PendingIntent 托管扫描，命中后弹出高优先级通知）。
 */
public final class BeaconWakeupManager {

    public static final String ACTION_BEACON_WAKEUP_SCAN =
            "com.example.androiddemo.iot.ACTION_BEACON_WAKEUP_SCAN";
    public static final String EXTRA_WAKEUP_BEACON_TEXT = "extra_wakeup_beacon_text";
    public static final int MONITOR_NOTIFICATION_ID = 41000;

    private static final String PREFS_NAME = "iot_beacon_wakeup_prefs";
    private static final String KEY_BG_SCAN_ENABLED = "bg_scan_enabled";
    private static final String KEY_LAST_NOTIFY_MS = "last_notify_ms";
    private static final String KEY_LAST_WAKEUP_LOG = "last_wakeup_log";

    private static final String WAKEUP_CHANNEL_ID = "iot_beacon_wakeup_channel_v2";
    private static final String MONITOR_CHANNEL_ID = "iot_beacon_monitor_service_channel";
    private static final int SCAN_REQUEST_CODE = 41001;
    private static final int WAKEUP_NOTIFICATION_ID = 41002;
    private static final long NOTIFY_COOLDOWN_MS = 15_000L;
    private static final long FOREGROUND_LOG_THROTTLE_MS = 5_000L;

    private static volatile boolean scanPageInForeground = false;
    private static volatile long lastForegroundHitLogMs = 0L;

    public static final class OperationResult {
        public final boolean success;
        @NonNull
        public final String message;

        public OperationResult(boolean success, @NonNull String message) {
            this.success = success;
            this.message = message;
        }
    }

    private BeaconWakeupManager() {
    }

    public static void setScanPageInForeground(boolean inForeground) {
        scanPageInForeground = inForeground;
    }

    public static boolean isScanPageInForeground() {
        return scanPageInForeground;
    }

    public static boolean isBackgroundScanSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O;
    }

    public static boolean isBackgroundScanEnabled(@NonNull Context context) {
        return getPrefs(context).getBoolean(KEY_BG_SCAN_ENABLED, false);
    }

    public static boolean hasBackgroundLocationPermission(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public static boolean hasNotificationPermission(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    @SuppressLint("MissingPermission")
    @NonNull
    public static OperationResult startBackgroundScan(@NonNull Context context) {
        BluetoothAdapter adapter = BleBeaconManager.getBluetoothAdapter(context);
        if (adapter == null) {
            return new OperationResult(false, "当前设备不支持蓝牙");
        }
        if (!adapter.isEnabled()) {
            return new OperationResult(false, "请先开启系统蓝牙后再启用后台监听");
        }

        // 引擎 A：启动前台监听服务（在小米 HyperOS / 一加 ColorOS 上可确保退后台及息屏稳定扫描）
        Context appContext = context.getApplicationContext();
        try {
            ContextCompat.startForegroundService(appContext, new Intent(appContext, BeaconMonitorService.class));
        } catch (RuntimeException e) {
            recordWakeupLog(appContext, "启动后台监听服务失败：" + e.getMessage());
            return new OperationResult(false, "启动后台监听服务失败：" + e.getMessage());
        }

        // 引擎 B：同步注册系统 PendingIntent 托管扫描作为进程被回收时的兜底
        boolean pendingRegistered = false;
        if (isBackgroundScanSupported()) {
            BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
            if (scanner != null) {
                List<ScanFilter> filters = buildWakeupScanFilters();
                ScanSettings settings = new ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                        .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                        .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                        .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                        .setReportDelay(0L)
                        .setLegacy(true)
                        .build();
                PendingIntent pendingIntent = createScanPendingIntent(appContext);
                try {
                    try {
                        scanner.stopScan(pendingIntent);
                    } catch (SecurityException | IllegalStateException ignored) {
                    }
                    pendingRegistered = scanner.startScan(filters, settings, pendingIntent) == 0;
                } catch (SecurityException | IllegalStateException ignored) {
                }
            }
        }

        getPrefs(appContext).edit()
                .putBoolean(KEY_BG_SCAN_ENABLED, true)
                .putLong(KEY_LAST_NOTIFY_MS, 0L)
                .apply();
        String msg = pendingRegistered
                ? "已开启双引擎后台信标监听（前台服务 + PendingIntent）"
                : "已开启后台信标监听服务";
        recordWakeupLog(appContext, msg);
        return new OperationResult(true, msg);
    }

    @SuppressLint("MissingPermission")
    public static void stopBackgroundScan(@NonNull Context context) {
        Context appContext = context.getApplicationContext();
        appContext.stopService(new Intent(appContext, BeaconMonitorService.class));
        if (isBackgroundScanSupported()) {
            BluetoothAdapter adapter = BleBeaconManager.getBluetoothAdapter(appContext);
            BluetoothLeScanner scanner = adapter != null && adapter.isEnabled()
                    ? adapter.getBluetoothLeScanner()
                    : null;
            if (scanner != null) {
                try {
                    scanner.stopScan(createScanPendingIntent(appContext));
                } catch (SecurityException | IllegalStateException ignored) {
                }
            }
        }
        getPrefs(appContext).edit().putBoolean(KEY_BG_SCAN_ENABLED, false).apply();
        recordWakeupLog(appContext, "已关闭后台信标监听");
    }

    /**
     * 双引擎统一命中回调入口。
     */
    public static void onBackgroundBeaconDetected(
            @NonNull Context context,
            @NonNull BeaconItem beacon,
            @NonNull String source) {
        long now = System.currentTimeMillis();
        if (isScanPageInForeground()) {
            if (now - lastForegroundHitLogMs >= FOREGROUND_LOG_THROTTLE_MS) {
                lastForegroundHitLogMs = now;
                recordWakeupLog(context, "[" + source + "] 已命中本应用信标（当前在扫描页前台，跳过弹窗）");
            }
            return;
        }
        if (!shouldNotifyNow(context, now)) {
            return;
        }
        showWakeupNotification(context, beacon, source);
    }

    /**
     * 构造三重硬件卸载过滤条件，兼顾标准 iBeacon 与本应用 0xFEAB 兼容服务帧。
     */
    @NonNull
    public static List<ScanFilter> buildWakeupScanFilters() {
        List<ScanFilter> filters = new ArrayList<>(3);

        byte[] iBeaconPrefix = new byte[]{0x02, 0x15};
        byte[] iBeaconMask = new byte[]{(byte) 0xFF, (byte) 0xFF};
        filters.add(new ScanFilter.Builder()
                .setManufacturerData(BleBeaconManager.APPLE_MANUFACTURER_ID, iBeaconPrefix, iBeaconMask)
                .build());

        ParcelUuid compatUuid = ParcelUuid.fromString(BleBeaconManager.COMPAT_SERVICE_UUID_STR);
        filters.add(new ScanFilter.Builder()
                .setServiceUuid(compatUuid)
                .build());

        filters.add(new ScanFilter.Builder()
                .setServiceData(compatUuid, iBeaconPrefix, iBeaconMask)
                .build());
        return filters;
    }

    /**
     * 构造 18 字节 iBeacon UUID 前缀载荷：[0x02, 0x15, 16B UUID]。
     */
    @NonNull
    public static byte[] buildIBeaconUuidFilterData(@NonNull UUID uuid) {
        ByteBuffer buffer = ByteBuffer.allocate(18);
        buffer.put((byte) 0x02);
        buffer.put((byte) 0x15);
        buffer.putLong(uuid.getMostSignificantBits());
        buffer.putLong(uuid.getLeastSignificantBits());
        return buffer.array();
    }

    @NonNull
    private static PendingIntent createScanPendingIntent(@NonNull Context context) {
        Intent intent = new Intent(context.getApplicationContext(), BeaconWakeupReceiver.class);
        intent.setAction(ACTION_BEACON_WAKEUP_SCAN);
        intent.setPackage(context.getPackageName());
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        return PendingIntent.getBroadcast(context.getApplicationContext(), SCAN_REQUEST_CODE, intent, flags);
    }

    public static boolean shouldNotifyNow(@NonNull Context context, long nowMillis) {
        SharedPreferences prefs = getPrefs(context);
        long lastNotify = prefs.getLong(KEY_LAST_NOTIFY_MS, 0L);
        if (nowMillis - lastNotify < NOTIFY_COOLDOWN_MS) {
            return false;
        }
        prefs.edit().putLong(KEY_LAST_NOTIFY_MS, nowMillis).apply();
        return true;
    }

    public static void recordWakeupLog(@NonNull Context context, @NonNull String message) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        getPrefs(context).edit().putString(KEY_LAST_WAKEUP_LOG, "[" + time + "] " + message).apply();
    }

    @NonNull
    public static String getLastWakeupLog(@NonNull Context context) {
        return getPrefs(context).getString(KEY_LAST_WAKEUP_LOG, "尚无后台回调记录");
    }

    @NonNull
    public static Notification buildMonitorServiceNotification(@NonNull Context context) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            ensureMonitorChannel(manager);
        }
        Intent openIntent = new Intent(context.getApplicationContext(), BeaconScanActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                context.getApplicationContext(),
                MONITOR_NOTIFICATION_ID,
                openIntent,
                flags
        );
        return new NotificationCompat.Builder(context, MONITOR_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_wave)
                .setContentTitle("蓝牙信标后台监听中")
                .setContentText("检测到本应用信标时将发送唤醒通知")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .setContentIntent(contentIntent)
                .build();
    }

    public static boolean sendTestNotification(@NonNull Context context) {
        BeaconItem mock = new BeaconItem(
                "TEST",
                "iBeacon（测试通知）",
                true,
                true,
                "UUID：" + BleBeaconManager.DEFAULT_UUID.toString().toUpperCase(Locale.US),
                "Major：" + BleBeaconManager.DEFAULT_MAJOR + "   Minor：" + BleBeaconManager.DEFAULT_MINOR,
                null,
                "00:00:00:00:00:00",
                -55,
                0.8,
                System.currentTimeMillis()
        );
        return showWakeupNotification(context, mock, "手动测试");
    }

    public static boolean showWakeupNotification(
            @NonNull Context context,
            @NonNull BeaconItem beacon,
            @NonNull String source) {
        if (!hasNotificationPermission(context)) {
            recordWakeupLog(context, "收到信标但缺少 POST_NOTIFICATIONS 权限");
            return false;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            recordWakeupLog(context, "收到信标但 NotificationManager 不可用");
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !manager.areNotificationsEnabled()) {
            recordWakeupLog(context, "收到信标但系统通知总开关已关闭");
            return false;
        }
        ensureWakeupChannel(manager);

        String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(beacon.lastSeenMillis));
        String distancePart = beacon.estimatedDistanceMeters >= 0
                ? String.format(Locale.US, " · 约 %.2f m", beacon.estimatedDistanceMeters)
                : "";
        String contentText = String.format(
                Locale.US,
                "%s (%d dBm%s) · 点击进入扫描页",
                beacon.beaconType,
                beacon.rssi,
                distancePart
        );
        String summaryText = String.format(
                Locale.US,
                "【%s唤醒 %s】%s | %s | %s | %d dBm%s",
                source,
                time,
                beacon.beaconType,
                beacon.primaryInfo,
                beacon.secondaryInfo,
                beacon.rssi,
                distancePart
        );

        Intent openScanIntent = new Intent(context.getApplicationContext(), BeaconScanActivity.class);
        openScanIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openScanIntent.putExtra(EXTRA_WAKEUP_BEACON_TEXT, summaryText);

        int openFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            openFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentPendingIntent = PendingIntent.getActivity(
                context.getApplicationContext(),
                WAKEUP_NOTIFICATION_ID,
                openScanIntent,
                openFlags
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, WAKEUP_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_wave)
                .setContentTitle("检测到附近蓝牙信标")
                .setContentText(contentText)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(
                        contentText + "\n" + beacon.primaryInfo + "\n" + beacon.secondaryInfo))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(contentPendingIntent);

        manager.notify(WAKEUP_NOTIFICATION_ID, builder.build());
        recordWakeupLog(context, "[" + source + "] 已发唤醒通知：" + beacon.beaconType + " (" + beacon.rssi + " dBm)");
        return true;
    }

    private static void ensureWakeupChannel(@NonNull NotificationManager manager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        if (manager.getNotificationChannel(WAKEUP_CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                WAKEUP_CHANNEL_ID,
                "蓝牙信标唤醒通知",
                NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("检测到本应用蓝牙信标时弹出高优先级通知，点击直达扫描页");
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);
    }

    private static void ensureMonitorChannel(@NonNull NotificationManager manager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        if (manager.getNotificationChannel(MONITOR_CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                MONITOR_CHANNEL_ID,
                "蓝牙信标监听服务",
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription("维持蓝牙信标在后台持续扫描的状态栏常驻通知");
        manager.createNotificationChannel(channel);
    }

    @NonNull
    private static SharedPreferences getPrefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
