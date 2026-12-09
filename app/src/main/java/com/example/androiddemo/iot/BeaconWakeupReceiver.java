package com.example.androiddemo.iot;

import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanResult;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/**
 * 接收系统蓝牙服务托管的 PendingIntent 后台信标扫描回调（引擎 B）。
 */
public final class BeaconWakeupReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        if (!BeaconWakeupManager.ACTION_BEACON_WAKEUP_SCAN.equals(intent.getAction())) {
            return;
        }
        int errorCode = intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, -1);
        if (errorCode != -1) {
            BeaconWakeupManager.recordWakeupLog(context, "PendingIntent 扫描错误码：" + errorCode);
            return;
        }

        List<ScanResult> results = extractScanResults(intent);
        if (results == null || results.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        BeaconItem bestOwnBeacon = null;
        for (ScanResult result : results) {
            if (result == null) {
                continue;
            }
            BeaconItem item = BeaconParser.parse(result, null, now);
            if (!item.isOwnBeacon) {
                continue;
            }
            if (bestOwnBeacon == null || item.rssi > bestOwnBeacon.rssi) {
                bestOwnBeacon = item;
            }
        }

        if (bestOwnBeacon != null) {
            BeaconWakeupManager.onBackgroundBeaconDetected(context, bestOwnBeacon, "系统PendingIntent");
        }
    }

    @SuppressWarnings("deprecation")
    private static List<ScanResult> extractScanResults(Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return intent.getParcelableArrayListExtra(
                    BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT,
                    ScanResult.class
            );
        }
        return intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT);
    }
}
