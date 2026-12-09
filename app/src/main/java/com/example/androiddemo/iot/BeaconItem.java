package com.example.androiddemo.iot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 蓝牙信标 / BLE 广播扫描结果数据模型。
 */
public final class BeaconItem {

    @NonNull
    public final String key;
    @NonNull
    public final String beaconType;
    public final boolean isBeacon;
    public final boolean isOwnBeacon;
    @NonNull
    public final String primaryInfo;
    @NonNull
    public final String secondaryInfo;
    @Nullable
    public final String deviceName;
    @NonNull
    public final String macAddress;
    public final int rssi;
    public final double estimatedDistanceMeters;
    public final long lastSeenMillis;

    public BeaconItem(
            @NonNull String key,
            @NonNull String beaconType,
            boolean isBeacon,
            boolean isOwnBeacon,
            @NonNull String primaryInfo,
            @NonNull String secondaryInfo,
            @Nullable String deviceName,
            @NonNull String macAddress,
            int rssi,
            double estimatedDistanceMeters,
            long lastSeenMillis) {
        this.key = key;
        this.beaconType = beaconType;
        this.isBeacon = isBeacon;
        this.isOwnBeacon = isOwnBeacon;
        this.primaryInfo = primaryInfo;
        this.secondaryInfo = secondaryInfo;
        this.deviceName = deviceName;
        this.macAddress = macAddress;
        this.rssi = rssi;
        this.estimatedDistanceMeters = estimatedDistanceMeters;
        this.lastSeenMillis = lastSeenMillis;
    }
}
