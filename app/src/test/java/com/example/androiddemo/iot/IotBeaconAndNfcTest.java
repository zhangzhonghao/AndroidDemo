package com.example.androiddemo.iot;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class IotBeaconAndNfcTest {

    @Test
    public void iBeaconPayloadRoundTripMatches() {
        UUID uuid = BleBeaconManager.DEFAULT_UUID;
        int major = BleBeaconManager.DEFAULT_MAJOR;
        int minor = BleBeaconManager.DEFAULT_MINOR;
        int txPower = BleBeaconManager.DEFAULT_TX_POWER;

        byte[] payload = BleBeaconManager.buildIBeaconPayload(uuid, major, minor, txPower);
        assertEquals(23, payload.length);

        BeaconParser.IBeaconData parsed = BeaconParser.parseIBeaconManufacturerData(payload);
        assertNotNull(parsed);
        assertEquals(uuid, parsed.uuid);
        assertEquals(major, parsed.major);
        assertEquals(minor, parsed.minor);
        assertEquals(txPower, parsed.txPower);
    }

    @Test
    public void nonIBeaconManufacturerDataReturnsNull() {
        byte[] invalid = new byte[23];
        invalid[0] = 0x01;
        invalid[1] = 0x15;
        assertNull(BeaconParser.parseIBeaconManufacturerData(invalid));
        assertNull(BeaconParser.parseIBeaconManufacturerData(new byte[10]));
    }

    @Test
    public void eddystoneUrlParsesCorrectly() {
        // [0x10][TxPower=-40][0x03="https://"][google][0x07=".com"]
        byte[] prefix = new byte[]{0x10, (byte) -40, 0x03};
        byte[] domain = "google".getBytes(StandardCharsets.US_ASCII);
        byte[] data = new byte[prefix.length + domain.length + 1];
        System.arraycopy(prefix, 0, data, 0, prefix.length);
        System.arraycopy(domain, 0, data, prefix.length, domain.length);
        data[data.length - 1] = 0x07;

        BeaconParser.EddystoneData parsed = BeaconParser.parseEddystoneServiceData(data);
        assertNotNull(parsed);
        assertEquals("Eddystone-URL", parsed.frameType);
        assertEquals("URL：https://google.com", parsed.primaryInfo);
        assertEquals(-40, parsed.txPower);
    }

    @Test
    public void distanceEstimationProducesReasonableValues() {
        double atOneMeter = BeaconParser.estimateDistance(-59, -59);
        assertTrue(atOneMeter > 0.9 && atOneMeter < 1.1);
        double closer = BeaconParser.estimateDistance(-59, -45);
        assertTrue(closer > 0.0 && closer < 1.0);
        assertEquals(-1.0, BeaconParser.estimateDistance(0, -59), 0.001);
    }

    @Test
    public void nfcTextPayloadAndHexFormattingWork() {
        byte[] lang = "zh".getBytes(StandardCharsets.US_ASCII);
        byte[] text = "测试NFC内容".getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[1 + lang.length + text.length];
        payload[0] = (byte) lang.length;
        System.arraycopy(lang, 0, payload, 1, lang.length);
        System.arraycopy(text, 0, payload, 1 + lang.length, text.length);

        assertEquals("测试NFC内容", NfcTagParser.parseTextPayload(payload));
        assertEquals("04:A1:FF", NfcTagParser.formatHexWithColon(new byte[]{0x04, (byte) 0xA1, (byte) 0xFF}));
    }

    @Test
    public void rawScanRecordAndCompatServiceDataParseCorrectly() {
        byte[] ibeaconPayload = BleBeaconManager.buildIBeaconPayload(
                BleBeaconManager.DEFAULT_UUID,
                BleBeaconManager.DEFAULT_MAJOR,
                BleBeaconManager.DEFAULT_MINOR,
                BleBeaconManager.DEFAULT_TX_POWER
        );
        // 构造完整 BLE AD 帧：[02 01 06] + [1A FF 4C 00 <23B iBeacon>]
        byte[] rawRecord = new byte[3 + 4 + ibeaconPayload.length];
        rawRecord[0] = 0x02;
        rawRecord[1] = 0x01;
        rawRecord[2] = 0x06;
        rawRecord[3] = 0x1A;
        rawRecord[4] = (byte) 0xFF;
        rawRecord[5] = 0x4C;
        rawRecord[6] = 0x00;
        System.arraycopy(ibeaconPayload, 0, rawRecord, 7, ibeaconPayload.length);

        BeaconParser.IBeaconData parsedRaw = BeaconParser.parseIBeaconFromRawScanRecord(rawRecord);
        assertNotNull(parsedRaw);
        assertEquals(BleBeaconManager.DEFAULT_UUID, parsedRaw.uuid);
        assertEquals(BleBeaconManager.DEFAULT_MAJOR, parsedRaw.major);
        assertEquals(BleBeaconManager.DEFAULT_MINOR, parsedRaw.minor);
        assertEquals(BleBeaconManager.DEFAULT_TX_POWER, parsedRaw.txPower);

        // 校验兼容服务数据 (0xFEAB) 编解码一致
        byte[] compatPayload = BleBeaconManager.buildCompatServicePayload(1001, 1, -59);
        BeaconParser.IBeaconData parsedCompat = BeaconParser.parseCompatServiceData(compatPayload);
        assertNotNull(parsedCompat);
        assertEquals(BleBeaconManager.DEFAULT_UUID, parsedCompat.uuid);
        assertEquals(1001, parsedCompat.major);
        assertEquals(1, parsedCompat.minor);
        assertEquals(-59, parsedCompat.txPower);

        // 校验后台 ScanFilter 的 18 字节前缀与实际广播载荷前 18 字节完全一致
        byte[] filterPrefix = BeaconWakeupManager.buildIBeaconUuidFilterData(BleBeaconManager.DEFAULT_UUID);
        assertEquals(18, filterPrefix.length);
        for (int i = 0; i < filterPrefix.length; i++) {
            assertEquals(ibeaconPayload[i], filterPrefix[i]);
        }
    }
}
