package com.example.androiddemo.iot;

import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.os.ParcelUuid;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/**
 * 解析 BLE 扫描帧中的 iBeacon、Eddystone 以及普通 BLE 广播数据。
 */
public final class BeaconParser {

    public static final String EDDYSTONE_SERVICE_UUID_STR =
            "0000FEAA-0000-1000-8000-00805F9B34FB";

    private static final String[] EDDYSTONE_URL_SCHEMES = {
            "http://www.", "https://www.", "http://", "https://"
    };

    private static final String[] EDDYSTONE_URL_EXPANSIONS = {
            ".com/", ".org/", ".edu/", ".net/", ".info/", ".biz/", ".gov/",
            ".com", ".org", ".edu", ".net", ".info", ".biz", ".gov"
    };

    private BeaconParser() {
    }

    public static final class IBeaconData {
        @NonNull
        public final UUID uuid;
        public final int major;
        public final int minor;
        public final int txPower;

        public IBeaconData(@NonNull UUID uuid, int major, int minor, int txPower) {
            this.uuid = uuid;
            this.major = major;
            this.minor = minor;
            this.txPower = txPower;
        }
    }

    public static final class EddystoneData {
        @NonNull
        public final String frameType;
        @NonNull
        public final String primaryInfo;
        @NonNull
        public final String secondaryInfo;
        public final int txPower;

        public EddystoneData(
                @NonNull String frameType,
                @NonNull String primaryInfo,
                @NonNull String secondaryInfo,
                int txPower) {
            this.frameType = frameType;
            this.primaryInfo = primaryInfo;
            this.secondaryInfo = secondaryInfo;
            this.txPower = txPower;
        }
    }

    @NonNull
    public static BeaconItem parse(
            @NonNull ScanResult result,
            @Nullable String safeDeviceName,
            long nowMillis) {
        String macAddress = result.getDevice() != null && result.getDevice().getAddress() != null
                ? result.getDevice().getAddress()
                : "未知地址";
        int rssi = result.getRssi();
        ScanRecord record = result.getScanRecord();
        String displayName = !TextUtils.isEmpty(safeDeviceName)
                ? safeDeviceName
                : (record != null ? record.getDeviceName() : null);

        if (record != null) {
            // 1. 优先尝试解析 Apple iBeacon (Manufacturer ID: 0x004C)，支持从原始广播字节兜底解析
            byte[] appleData = record.getManufacturerSpecificData(BleBeaconManager.APPLE_MANUFACTURER_ID);
            IBeaconData iBeacon = parseIBeaconManufacturerData(appleData);
            if (iBeacon == null) {
                iBeacon = parseIBeaconFromRawScanRecord(record.getBytes());
            }
            if (iBeacon != null) {
                String uuidStr = iBeacon.uuid.toString().toUpperCase(Locale.US);
                boolean isOwn = BleBeaconManager.DEFAULT_UUID.equals(iBeacon.uuid);
                String key = "IBEACON:" + uuidStr + ":" + iBeacon.major + ":" + iBeacon.minor;
                String secondary = String.format(
                        Locale.US,
                        "Major：%d   Minor：%d   TxPower：%d dBm",
                        iBeacon.major, iBeacon.minor, iBeacon.txPower
                );
                double distance = estimateDistance(iBeacon.txPower, rssi);
                return new BeaconItem(
                        key,
                        "iBeacon",
                        true,
                        isOwn,
                        "UUID：" + uuidStr,
                        secondary,
                        displayName,
                        macAddress,
                        rssi,
                        distance,
                        nowMillis
                );
            }

            // 1.5 兼容兜底：解析本应用 0xFEAB 服务数据（防止个别机型过滤 0x004C）
            byte[] compatData = record.getServiceData(ParcelUuid.fromString(BleBeaconManager.COMPAT_SERVICE_UUID_STR));
            IBeaconData compatBeacon = parseCompatServiceData(compatData);
            if (compatBeacon != null) {
                String uuidStr = compatBeacon.uuid.toString().toUpperCase(Locale.US);
                String key = "IBEACON:" + uuidStr + ":" + compatBeacon.major + ":" + compatBeacon.minor;
                String secondary = String.format(
                        Locale.US,
                        "Major：%d   Minor：%d   TxPower：%d dBm（兼容服务帧）",
                        compatBeacon.major, compatBeacon.minor, compatBeacon.txPower
                );
                double distance = estimateDistance(compatBeacon.txPower, rssi);
                return new BeaconItem(
                        key,
                        "iBeacon",
                        true,
                        true,
                        "UUID：" + uuidStr,
                        secondary,
                        displayName,
                        macAddress,
                        rssi,
                        distance,
                        nowMillis
                );
            }

            // 2. 尝试解析 Eddystone (Service UUID: 0xFEAA)
            byte[] eddystoneBytes = record.getServiceData(ParcelUuid.fromString(EDDYSTONE_SERVICE_UUID_STR));
            EddystoneData eddystone = parseEddystoneServiceData(eddystoneBytes);
            if (eddystone != null) {
                String key = "EDDYSTONE:" + macAddress + ":" + eddystone.frameType;
                double distance = estimateDistance(eddystone.txPower, rssi);
                return new BeaconItem(
                        key,
                        eddystone.frameType,
                        true,
                        false,
                        eddystone.primaryInfo,
                        eddystone.secondaryInfo,
                        displayName,
                        macAddress,
                        rssi,
                        distance,
                        nowMillis
                );
            }
        }

        // 3. 普通 BLE 广播设备兜底
        String nameText = TextUtils.isEmpty(displayName) ? "未命名 BLE 设备" : displayName;
        int txPower = record != null ? record.getTxPowerLevel() : Integer.MIN_VALUE;
        String secondary = txPower != Integer.MIN_VALUE
                ? String.format(Locale.US, "广播发射功率：%d dBm", txPower)
                : "普通 BLE 广播（非标准 iBeacon / Eddystone 帧）";
        return new BeaconItem(
                "BLE:" + macAddress,
                "BLE 设备",
                false,
                false,
                "名称：" + nameText,
                secondary,
                displayName,
                macAddress,
                rssi,
                -1.0,
                nowMillis
        );
    }

    @Nullable
    public static IBeaconData parseIBeaconManufacturerData(@Nullable byte[] data) {
        if (data == null || data.length < 23) {
            return null;
        }
        // 标准 iBeacon 前缀：0x02 0x15
        if (data[0] != 0x02 || data[1] != 0x15) {
            return null;
        }
        ByteBuffer buffer = ByteBuffer.wrap(data, 2, 21);
        long msb = buffer.getLong();
        long lsb = buffer.getLong();
        int major = buffer.getShort() & 0xFFFF;
        int minor = buffer.getShort() & 0xFFFF;
        int txPower = buffer.get();
        return new IBeaconData(new UUID(msb, lsb), major, minor, txPower);
    }

    /**
     * 直接遍历原始 BLE AD 结构字节流解析 iBeacon，兼容存在多个 0x004C 厂商段或 ROM 解析异常场景。
     */
    @Nullable
    public static IBeaconData parseIBeaconFromRawScanRecord(@Nullable byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length < 27) {
            return null;
        }
        int index = 0;
        while (index < rawBytes.length) {
            int length = rawBytes[index] & 0xFF;
            if (length == 0) {
                break;
            }
            int nextIndex = index + 1 + length;
            if (nextIndex > rawBytes.length) {
                break;
            }
            int adType = rawBytes[index + 1] & 0xFF;
            // AD Type 0xFF = Manufacturer Specific Data，总数据长度至少 1(type)+2(companyId)+23(iBeacon)=26
            if (adType == 0xFF && length >= 26) {
                int companyId = (rawBytes[index + 2] & 0xFF) | ((rawBytes[index + 3] & 0xFF) << 8);
                if (companyId == BleBeaconManager.APPLE_MANUFACTURER_ID) {
                    byte[] manufacturerPayload = new byte[length - 3];
                    System.arraycopy(rawBytes, index + 4, manufacturerPayload, 0, manufacturerPayload.length);
                    IBeaconData parsed = parseIBeaconManufacturerData(manufacturerPayload);
                    if (parsed != null) {
                        return parsed;
                    }
                }
            }
            index = nextIndex;
        }
        return null;
    }

    @Nullable
    public static IBeaconData parseCompatServiceData(@Nullable byte[] data) {
        if (data == null || data.length < 7) {
            return null;
        }
        if (data[0] != 0x02 || data[1] != 0x15) {
            return null;
        }
        ByteBuffer buffer = ByteBuffer.wrap(data, 2, 5);
        int major = buffer.getShort() & 0xFFFF;
        int minor = buffer.getShort() & 0xFFFF;
        int txPower = buffer.get();
        return new IBeaconData(BleBeaconManager.DEFAULT_UUID, major, minor, txPower);
    }

    @Nullable
    public static EddystoneData parseEddystoneServiceData(@Nullable byte[] data) {
        if (data == null || data.length < 2) {
            return null;
        }
        int frameType = data[0] & 0xFF;
        if (frameType == 0x00 && data.length >= 18) {
            // Eddystone-UID: [0x00][TxPower][10B Namespace][6B Instance]
            int txPower = data[1];
            String namespace = toHex(data, 2, 10);
            String instance = toHex(data, 12, 6);
            return new EddystoneData(
                    "Eddystone-UID",
                    "Namespace：" + namespace,
                    String.format(Locale.US, "Instance：%s   TxPower：%d dBm", instance, txPower),
                    txPower
            );
        }
        if (frameType == 0x10 && data.length >= 3) {
            // Eddystone-URL: [0x10][TxPower][URL Scheme][Encoded URL...]
            int txPower = data[1];
            String url = decodeEddystoneUrl(data);
            return new EddystoneData(
                    "Eddystone-URL",
                    "URL：" + url,
                    String.format(Locale.US, "TxPower：%d dBm", txPower),
                    txPower
            );
        }
        if (frameType == 0x20 && data.length >= 14) {
            // Eddystone-TLM: [0x20][Version][2B Battery mV][2B Temp 8.8][4B AdvCnt][4B SecCnt]
            int batteryMv = ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
            double tempC = data[4] + ((data[5] & 0xFF) / 256.0);
            return new EddystoneData(
                    "Eddystone-TLM",
                    String.format(Locale.US, "电量：%d mV   温度：%.1f °C", batteryMv, tempC),
                    "遥测帧（Telemetry）",
                    0
            );
        }
        return null;
    }

    /**
     * 基于发射参考功率与接收 RSSI 的经典路径损耗距离估算（单位：米）。
     */
    public static double estimateDistance(int txPower, int rssi) {
        if (rssi == 0 || txPower >= 0) {
            return -1.0;
        }
        double ratio = rssi * 1.0 / txPower;
        if (ratio < 1.0) {
            return Math.pow(ratio, 10.0);
        }
        return 0.89976 * Math.pow(ratio, 7.7095) + 0.111;
    }

    @NonNull
    private static String decodeEddystoneUrl(@NonNull byte[] data) {
        StringBuilder sb = new StringBuilder();
        int schemeIndex = data[2] & 0xFF;
        if (schemeIndex < EDDYSTONE_URL_SCHEMES.length) {
            sb.append(EDDYSTONE_URL_SCHEMES[schemeIndex]);
        }
        for (int i = 3; i < data.length; i++) {
            int b = data[i] & 0xFF;
            if (b < EDDYSTONE_URL_EXPANSIONS.length) {
                sb.append(EDDYSTONE_URL_EXPANSIONS[b]);
            } else if (b >= 0x20 && b <= 0x7E) {
                sb.append(new String(new byte[]{(byte) b}, StandardCharsets.US_ASCII));
            }
        }
        return sb.toString();
    }

    @NonNull
    private static String toHex(@NonNull byte[] data, int offset, int length) {
        StringBuilder sb = new StringBuilder(length * 2);
        for (int i = offset; i < offset + length && i < data.length; i++) {
            sb.append(String.format(Locale.US, "%02X", data[i]));
        }
        return sb.toString();
    }
}
