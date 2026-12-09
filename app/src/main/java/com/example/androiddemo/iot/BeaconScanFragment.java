package com.example.androiddemo.iot;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androiddemo.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 蓝牙信标扫描页面：实时扫描周边 iBeacon / Eddystone / BLE 广播，并支持开启方案 1 后台通知唤醒。
 */
public final class BeaconScanFragment extends Fragment {

    private static final String ARG_WAKEUP_TEXT = "arg_wakeup_text";
    private static final long UI_REFRESH_INTERVAL_MS = 500L;

    private TextView tvWakeupBanner;
    private TextView tvScanStatus;
    private TextView tvWakeupStatus;
    private TextView tvEmptyHint;
    private MaterialSwitch switchBackgroundWakeup;
    private MaterialSwitch switchOnlyBeacons;
    private BeaconScanAdapter adapter;

    private final Map<String, BeaconItem> discoveredMap = new LinkedHashMap<>();
    private final AtomicInteger totalPacketsReceived = new AtomicInteger(0);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean refreshScheduled = false;
    private boolean scanning = false;
    private boolean foregroundPermissionPrompted = false;
    private boolean bluetoothPromptShown = false;
    private boolean receiverRegistered = false;
    private boolean pendingEnableBackgroundWakeup = false;
    private boolean updatingWakeupSwitchProgrammatically = false;

    @Nullable
    private BluetoothLeScanner activeScanner;

    @NonNull
    public static BeaconScanFragment newInstance(@Nullable String wakeupText) {
        BeaconScanFragment fragment = new BeaconScanFragment();
        if (!TextUtils.isEmpty(wakeupText)) {
            Bundle args = new Bundle();
            args.putString(ARG_WAKEUP_TEXT, wakeupText);
            fragment.setArguments(args);
        }
        return fragment;
    }

    private final Runnable refreshUiRunnable = new Runnable() {
        @Override
        public void run() {
            refreshScheduled = false;
            renderBeaconList();
        }
    };

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            handleScanResult(result);
        }

        @Override
        public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult result : results) {
                handleScanResult(result);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            scanning = false;
            if (!isAdded()) {
                return;
            }
            mainHandler.post(() -> {
                if (tvScanStatus != null) {
                    tvScanStatus.setText("信标扫描失败（错误码：" + errorCode + "）");
                }
            });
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
                stopScan();
                if (tvScanStatus != null) {
                    tvScanStatus.setText("系统蓝牙已关闭，扫描已停止");
                }
            } else if (state == BluetoothAdapter.STATE_ON && isResumed()) {
                startScanIfReady();
                if (BeaconWakeupManager.isBackgroundScanEnabled(requireContext())) {
                    BeaconWakeupManager.startBackgroundScan(requireContext());
                }
            }
        }
    };

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), results -> {
                if (!isAdded()) {
                    return;
                }
                if (hasForegroundScanPermissions()) {
                    startScanIfReady();
                    if (pendingEnableBackgroundWakeup) {
                        continueEnableBackgroundWakeup();
                    }
                } else {
                    pendingEnableBackgroundWakeup = false;
                    syncWakeupSwitchUi();
                    if (tvScanStatus != null) {
                        tvScanStatus.setText("缺少蓝牙扫描或精确定位权限，请先在应用权限中授予后重试");
                    }
                    Toast.makeText(requireContext(), "请授予蓝牙扫描与精确定位权限", Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> backgroundLocationLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!isAdded()) {
                    return;
                }
                if (granted || BeaconWakeupManager.hasBackgroundLocationPermission(requireContext())) {
                    if (pendingEnableBackgroundWakeup) {
                        finalizeEnableBackgroundWakeup();
                    }
                } else {
                    pendingEnableBackgroundWakeup = false;
                    syncWakeupSwitchUi();
                    Toast.makeText(requireContext(), "未授予“始终允许定位”，杀进程后可能无法触发信标唤醒", Toast.LENGTH_LONG).show();
                    if (tvWakeupStatus != null) {
                        tvWakeupStatus.setText("未开启：Android 后台扫描需要位置权限设为“始终允许”");
                    }
                }
            });

    private final ActivityResultLauncher<Intent> enableBluetoothLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (!isAdded()) {
                    return;
                }
                BluetoothAdapter bluetoothAdapter = BleBeaconManager.getBluetoothAdapter(requireContext());
                if (bluetoothAdapter != null && bluetoothAdapter.isEnabled()) {
                    startScanIfReady();
                    if (pendingEnableBackgroundWakeup) {
                        continueEnableBackgroundWakeup();
                    }
                } else {
                    pendingEnableBackgroundWakeup = false;
                    syncWakeupSwitchUi();
                    if (tvScanStatus != null) {
                        tvScanStatus.setText("系统蓝牙未开启，无法扫描信标");
                    }
                }
            });

    public BeaconScanFragment() {
        super(R.layout.fragment_iot_beacon_scan);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        tvWakeupBanner = view.findViewById(R.id.tv_wakeup_banner);
        tvScanStatus = view.findViewById(R.id.tv_scan_status);
        tvWakeupStatus = view.findViewById(R.id.tv_wakeup_status);
        tvEmptyHint = view.findViewById(R.id.tv_empty_hint);
        switchBackgroundWakeup = view.findViewById(R.id.switch_background_wakeup);
        switchOnlyBeacons = view.findViewById(R.id.switch_only_beacons);
        MaterialButton btnTestNotify = view.findViewById(R.id.btn_test_notify);
        MaterialButton btnClear = view.findViewById(R.id.btn_clear_beacons);
        RecyclerView recyclerView = view.findViewById(R.id.rv_beacons);

        adapter = new BeaconScanAdapter();
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerView.setAdapter(adapter);

        Bundle args = getArguments();
        if (args != null) {
            showWakeupBanner(args.getString(ARG_WAKEUP_TEXT));
        }

        switchOnlyBeacons.setOnCheckedChangeListener((buttonView, isChecked) -> renderBeaconList());
        switchBackgroundWakeup.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingWakeupSwitchProgrammatically) {
                return;
            }
            if (isChecked) {
                requestEnableBackgroundWakeup();
            } else {
                pendingEnableBackgroundWakeup = false;
                BeaconWakeupManager.stopBackgroundScan(requireContext());
                updateWakeupStatusText("已关闭后台/杀进程信标唤醒");
            }
        });

        btnTestNotify.setOnClickListener(v -> {
            if (!BeaconWakeupManager.hasNotificationPermission(requireContext())
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionLauncher.launch(new String[]{Manifest.permission.POST_NOTIFICATIONS});
                Toast.makeText(requireContext(), "请先授予通知权限后再次点击测试", Toast.LENGTH_SHORT).show();
                return;
            }
            boolean sent = BeaconWakeupManager.sendTestNotification(requireContext());
            syncWakeupSwitchUi();
            Toast.makeText(
                    requireContext(),
                    sent ? "已发送测试通知，请查看顶部横幅或下拉通知栏" : "发送通知失败，请检查系统通知权限",
                    Toast.LENGTH_SHORT
            ).show();
        });

        btnClear.setOnClickListener(v -> {
            synchronized (discoveredMap) {
                discoveredMap.clear();
            }
            totalPacketsReceived.set(0);
            renderBeaconList();
        });

        syncWakeupSwitchUi();
        renderBeaconList();
    }

    @Override
    public void onResume() {
        super.onResume();
        BeaconWakeupManager.setScanPageInForeground(true);
        registerBluetoothReceiver();
        syncWakeupSwitchUi();
        startScanIfReady();
    }

    @Override
    public void onPause() {
        super.onPause();
        BeaconWakeupManager.setScanPageInForeground(false);
        stopScan();
        unregisterBluetoothReceiver();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mainHandler.removeCallbacks(refreshUiRunnable);
        refreshScheduled = false;
    }

    public void showWakeupBanner(@Nullable String wakeupText) {
        if (tvWakeupBanner == null || TextUtils.isEmpty(wakeupText)) {
            return;
        }
        tvWakeupBanner.setText(wakeupText);
        tvWakeupBanner.setVisibility(View.VISIBLE);
    }

    private void requestEnableBackgroundWakeup() {
        if (!BeaconWakeupManager.isBackgroundScanSupported()) {
            syncWakeupSwitchUi();
            Toast.makeText(requireContext(), "需要 Android 8.0 及以上系统", Toast.LENGTH_SHORT).show();
            return;
        }
        pendingEnableBackgroundWakeup = true;
        String[] missingForeground = collectMissingForegroundPermissions(true);
        if (missingForeground.length > 0) {
            permissionLauncher.launch(missingForeground);
            return;
        }
        continueEnableBackgroundWakeup();
    }

    private void continueEnableBackgroundWakeup() {
        BluetoothAdapter bluetoothAdapter = BleBeaconManager.getBluetoothAdapter(requireContext());
        if (bluetoothAdapter == null) {
            pendingEnableBackgroundWakeup = false;
            syncWakeupSwitchUi();
            updateWakeupStatusText("当前设备不支持蓝牙");
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            try {
                enableBluetoothLauncher.launch(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            } catch (SecurityException e) {
                pendingEnableBackgroundWakeup = false;
                syncWakeupSwitchUi();
            }
            return;
        }
        // Android 10+ 必须在前台定位已授予后，单独申请 ACCESS_BACKGROUND_LOCATION（始终允许）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && !BeaconWakeupManager.hasBackgroundLocationPermission(requireContext())) {
            Toast.makeText(requireContext(), "请在下一步将位置权限设为“始终允许”，以支持杀进程唤醒", Toast.LENGTH_LONG).show();
            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
            return;
        }
        finalizeEnableBackgroundWakeup();
    }

    private void finalizeEnableBackgroundWakeup() {
        pendingEnableBackgroundWakeup = false;
        BeaconWakeupManager.OperationResult result =
                BeaconWakeupManager.startBackgroundScan(requireContext());
        syncWakeupSwitchUi();
        updateWakeupStatusText(result.message);
        Toast.makeText(requireContext(), result.message, Toast.LENGTH_SHORT).show();
    }

    private void syncWakeupSwitchUi() {
        if (switchBackgroundWakeup == null || !isAdded()) {
            return;
        }
        boolean enabled = BeaconWakeupManager.isBackgroundScanEnabled(requireContext());
        updatingWakeupSwitchProgrammatically = true;
        switchBackgroundWakeup.setChecked(enabled);
        updatingWakeupSwitchProgrammatically = false;
        if (enabled) {
            String serviceState = BeaconMonitorService.isRunning() ? "运行中" : "未运行";
            String bgTip = BeaconWakeupManager.hasBackgroundLocationPermission(requireContext())
                    ? "后台监听已开启（前台服务：" + serviceState + "）· 退到主页/桌面或锁屏时扫到本应用信标即发通知"
                    : "后台监听已开启（前台服务：" + serviceState + "，建议将位置设为“始终允许”）";
            updateWakeupStatusText(bgTip + "\n最近记录：" + BeaconWakeupManager.getLastWakeupLog(requireContext()));
        } else {
            updateWakeupStatusText("未开启：打开后将启动前台监听服务 + PendingIntent 双引擎\n最近记录："
                    + BeaconWakeupManager.getLastWakeupLog(requireContext()));
        }
    }

    private void updateWakeupStatusText(@NonNull String text) {
        if (tvWakeupStatus != null) {
            tvWakeupStatus.setText(text);
        }
    }

    private void startScanIfReady() {
        if (!isAdded()) {
            return;
        }
        String[] missingPermissions = collectMissingForegroundPermissions(false);
        if (missingPermissions.length > 0) {
            if (!foregroundPermissionPrompted) {
                foregroundPermissionPrompted = true;
                tvScanStatus.setText("正在申请蓝牙扫描与定位权限...");
                permissionLauncher.launch(missingPermissions);
            } else {
                tvScanStatus.setText("缺少蓝牙扫描或精确定位权限，请在系统设置中开启后返回");
            }
            return;
        }
        BluetoothAdapter bluetoothAdapter = BleBeaconManager.getBluetoothAdapter(requireContext());
        if (bluetoothAdapter == null) {
            tvScanStatus.setText("当前设备不支持蓝牙");
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            tvScanStatus.setText("系统蓝牙未开启，请先开启蓝牙");
            if (!bluetoothPromptShown) {
                bluetoothPromptShown = true;
                try {
                    enableBluetoothLauncher.launch(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
                } catch (SecurityException ignored) {
                }
            }
            return;
        }
        startScan(bluetoothAdapter);
    }

    @SuppressLint("MissingPermission")
    private void startScan(@NonNull BluetoothAdapter bluetoothAdapter) {
        if (scanning) {
            return;
        }
        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner == null) {
            tvScanStatus.setText("无法获取 BLE 扫描器");
            return;
        }
        ScanSettings.Builder settingsBuilder = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                .setReportDelay(0L);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // 同时接收传统 BLE 4.x 与 BLE 5.0 扩展广播包
            settingsBuilder.setLegacy(false);
        }
        try {
            scanner.startScan(null, settingsBuilder.build(), scanCallback);
            activeScanner = scanner;
            scanning = true;
            renderBeaconList();
        } catch (SecurityException | IllegalStateException e) {
            scanning = false;
            tvScanStatus.setText("启动扫描异常：" + e.getMessage());
        }
    }

    @SuppressLint("MissingPermission")
    private void stopScan() {
        if (scanning && activeScanner != null && hasForegroundScanPermissions()) {
            try {
                activeScanner.stopScan(scanCallback);
            } catch (SecurityException | IllegalStateException ignored) {
            }
        }
        scanning = false;
        activeScanner = null;
    }

    @SuppressLint("MissingPermission")
    private void handleScanResult(@Nullable ScanResult result) {
        if (result == null || !isAdded()) {
            return;
        }
        totalPacketsReceived.incrementAndGet();
        String deviceName = null;
        if (result.getDevice() != null && hasConnectPermission()) {
            try {
                deviceName = result.getDevice().getName();
            } catch (SecurityException ignored) {
            }
        }
        BeaconItem item = BeaconParser.parse(result, deviceName, System.currentTimeMillis());
        synchronized (discoveredMap) {
            discoveredMap.put(item.key, item);
        }
        scheduleUiRefresh();
    }

    private void scheduleUiRefresh() {
        if (refreshScheduled) {
            return;
        }
        refreshScheduled = true;
        mainHandler.postDelayed(refreshUiRunnable, UI_REFRESH_INTERVAL_MS);
    }

    private void renderBeaconList() {
        if (!isAdded() || adapter == null || tvEmptyHint == null) {
            return;
        }
        boolean onlyBeacons = switchOnlyBeacons != null && switchOnlyBeacons.isChecked();
        List<BeaconItem> visible = new ArrayList<>();
        int totalDevices;
        int beaconCount = 0;
        synchronized (discoveredMap) {
            totalDevices = discoveredMap.size();
            for (BeaconItem item : discoveredMap.values()) {
                if (item.isBeacon) {
                    beaconCount++;
                }
                if (!onlyBeacons || item.isBeacon) {
                    visible.add(item);
                }
            }
        }
        // 排序规则：本应用信标置顶 -> 标准信标优先 -> 信号强度 RSSI 从强到弱
        visible.sort(Comparator
                .comparing((BeaconItem item) -> !item.isOwnBeacon)
                .thenComparing(item -> !item.isBeacon)
                .thenComparingInt(item -> -item.rssi));

        adapter.submitList(visible);
        tvEmptyHint.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
        if (scanning) {
            updateScanHeader(totalPacketsReceived.get(), totalDevices, beaconCount);
        }
    }

    private void updateScanHeader(int packetCount, int totalDevices, int beaconCount) {
        if (tvScanStatus == null) {
            return;
        }
        String stats = String.format(
                Locale.US,
                "正在扫描...（收包：%d，BLE设备：%d，信标：%d）",
                packetCount, totalDevices, beaconCount
        );
        if (!isLocationEnabled(requireContext())) {
            tvScanStatus.setText(stats + "\n提示：系统定位开关未开启，部分机型将无法扫描到信标");
        } else {
            tvScanStatus.setText(stats);
        }
    }

    @NonNull
    private String[] collectMissingForegroundPermissions(boolean includeNotification) {
        List<String> missing = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_SCAN)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_SCAN);
            }
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
        }
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
            // Android 12+ 申请精确定位时必须同时带上 ACCESS_COARSE_LOCATION
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            }
        }
        if (includeNotification
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        return missing.toArray(new String[0]);
    }

    private boolean hasForegroundScanPermissions() {
        return collectMissingForegroundPermissions(false).length == 0;
    }

    private boolean hasConnectPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private static boolean isLocationEnabled(@NonNull Context context) {
        LocationManager locationManager =
                (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (locationManager == null) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return locationManager.isLocationEnabled();
        }
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
    }

    private void registerBluetoothReceiver() {
        if (receiverRegistered || !isAdded()) {
            return;
        }
        IntentFilter filter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(bluetoothStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            requireContext().registerReceiver(bluetoothStateReceiver, filter);
        }
        receiverRegistered = true;
    }

    private void unregisterBluetoothReceiver() {
        if (!receiverRegistered || !isAdded()) {
            return;
        }
        try {
            requireContext().unregisterReceiver(bluetoothStateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        receiverRegistered = false;
    }
}
