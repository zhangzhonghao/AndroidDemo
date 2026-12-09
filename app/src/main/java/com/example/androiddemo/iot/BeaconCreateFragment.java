package com.example.androiddemo.iot;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.androiddemo.R;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 蓝牙信标创建页面：点击按钮切换开启/关闭信标并改变按钮颜色，每次进入页面同步真实开启状态。
 */
public final class BeaconCreateFragment extends Fragment implements BleBeaconManager.StateListener {

    private TextView tvStatus;
    private TextView tvParams;
    private MaterialButton btnToggleBeacon;
    private boolean pendingStartAfterAction = false;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), results -> {
                if (!isAdded()) {
                    return;
                }
                if (BleBeaconManager.hasAdvertisePermission(requireContext())) {
                    if (pendingStartAfterAction) {
                        pendingStartAfterAction = false;
                        ensureBluetoothEnabledAndStart();
                    }
                } else {
                    pendingStartAfterAction = false;
                    Toast.makeText(requireContext(), "未授予蓝牙广播权限，无法创建信标", Toast.LENGTH_SHORT).show();
                    updateUi(BleBeaconManager.getInstance().isAdvertising(), "未授予蓝牙广播权限");
                }
            });

    private final ActivityResultLauncher<Intent> enableBluetoothLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (!isAdded()) {
                    return;
                }
                BluetoothAdapter adapter = BleBeaconManager.getBluetoothAdapter(requireContext());
                if (adapter != null && adapter.isEnabled()) {
                    if (pendingStartAfterAction) {
                        pendingStartAfterAction = false;
                        BleBeaconManager.getInstance().startAdvertising(requireContext());
                    }
                } else {
                    pendingStartAfterAction = false;
                    Toast.makeText(requireContext(), "蓝牙未开启，无法创建信标", Toast.LENGTH_SHORT).show();
                    BleBeaconManager.getInstance().refreshState(requireContext());
                }
            });

    public BeaconCreateFragment() {
        super(R.layout.fragment_iot_beacon_create);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        tvStatus = view.findViewById(R.id.tv_beacon_status);
        tvParams = view.findViewById(R.id.tv_beacon_params);
        btnToggleBeacon = view.findViewById(R.id.btn_toggle_beacon);

        tvParams.setText(String.format(
                Locale.US,
                "协议：iBeacon (0x004C)\nUUID：%s\nMajor：%d\nMinor：%d\nTxPower：%d dBm",
                BleBeaconManager.DEFAULT_UUID.toString().toUpperCase(Locale.US),
                BleBeaconManager.DEFAULT_MAJOR,
                BleBeaconManager.DEFAULT_MINOR,
                BleBeaconManager.DEFAULT_TX_POWER
        ));

        btnToggleBeacon.setOnClickListener(v -> onToggleClicked());
        updateUi(BleBeaconManager.getInstance().isAdvertising(),
                BleBeaconManager.getInstance().getStatusMessage());
    }

    @Override
    public void onStart() {
        super.onStart();
        BleBeaconManager.getInstance().addStateListener(this);
    }

    @Override
    public void onResume() {
        super.onResume();
        // 每次进入页面时主动检测当前信标和系统蓝牙真实状态并刷新按钮颜色
        boolean active = BleBeaconManager.getInstance().refreshState(requireContext());
        updateUi(active, BleBeaconManager.getInstance().getStatusMessage());
    }

    @Override
    public void onStop() {
        super.onStop();
        BleBeaconManager.getInstance().removeStateListener(this);
    }

    private void onToggleClicked() {
        BleBeaconManager manager = BleBeaconManager.getInstance();
        if (manager.isAdvertising()) {
            manager.stopAdvertising(requireContext());
            return;
        }
        String[] missingPermissions = collectMissingPermissions();
        if (missingPermissions.length > 0) {
            pendingStartAfterAction = true;
            permissionLauncher.launch(missingPermissions);
            return;
        }
        ensureBluetoothEnabledAndStart();
    }

    private void ensureBluetoothEnabledAndStart() {
        BluetoothAdapter adapter = BleBeaconManager.getBluetoothAdapter(requireContext());
        if (adapter == null) {
            updateUi(false, "当前设备不支持蓝牙");
            return;
        }
        if (!adapter.isEnabled()) {
            pendingStartAfterAction = true;
            try {
                enableBluetoothLauncher.launch(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            } catch (SecurityException e) {
                pendingStartAfterAction = false;
                Toast.makeText(requireContext(), "请先在系统设置中开启蓝牙", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        BleBeaconManager.getInstance().startAdvertising(requireContext());
    }

    @NonNull
    private String[] collectMissingPermissions() {
        List<String> missing = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_ADVERTISE)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            }
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
        }
        return missing.toArray(new String[0]);
    }

    @Override
    public void onBeaconStateChanged(boolean advertising, @NonNull String statusMessage) {
        if (!isAdded()) {
            return;
        }
        updateUi(advertising, statusMessage);
    }

    private void updateUi(boolean advertising, @NonNull String statusMessage) {
        if (tvStatus == null || btnToggleBeacon == null || !isAdded()) {
            return;
        }
        tvStatus.setText("当前状态：" + statusMessage);
        if (advertising) {
            btnToggleBeacon.setText(R.string.iot_beacon_stop);
            int activeColor = ContextCompat.getColor(requireContext(), R.color.green);
            btnToggleBeacon.setBackgroundTintList(ColorStateList.valueOf(activeColor));
        } else {
            btnToggleBeacon.setText(R.string.iot_beacon_start);
            int idleColor = ContextCompat.getColor(requireContext(), R.color.primary);
            btnToggleBeacon.setBackgroundTintList(ColorStateList.valueOf(idleColor));
        }
    }
}
