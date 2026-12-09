package com.example.androiddemo.iot;

import android.net.Uri;
import android.nfc.FormatException;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.Tag;
import android.nfc.tech.IsoDep;
import android.nfc.tech.Ndef;
import android.nfc.tech.NfcA;
import android.nfc.tech.NfcB;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * 解析 NFC 标签与卡片信息，格式化为可读文本。
 */
public final class NfcTagParser {

    private NfcTagParser() {
    }

    @NonNull
    public static String parse(@NonNull Tag tag) {
        StringBuilder sb = new StringBuilder();
        String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        sb.append("扫描时间：").append(time).append("\n");
        sb.append("标签 ID：").append(formatHexWithColon(tag.getId())).append("\n");

        // 展示卡片支持的技术协议简称
        String[] techList = tag.getTechList();
        sb.append("支持协议：");
        if (techList == null || techList.length == 0) {
            sb.append("未知");
        } else {
            for (int i = 0; i < techList.length; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                String tech = techList[i];
                int lastDot = tech.lastIndexOf('.');
                sb.append(lastDot >= 0 ? tech.substring(lastDot + 1) : tech);
            }
        }
        sb.append("\n");

        // 补充基础卡片协议参数（如 NfcA 的 ATQA/SAK）
        appendTechDetails(tag, sb);

        // 读取并解析 NDEF 内容
        Ndef ndef = Ndef.get(tag);
        if (ndef != null) {
            sb.append("\n--- NDEF 信息 ---\n");
            sb.append("类型：").append(ndef.getType()).append("\n");
            sb.append("最大容量：").append(ndef.getMaxSize()).append(" 字节\n");
            sb.append("是否可写：").append(ndef.isWritable() ? "是" : "否").append("\n");

            NdefMessage message = readNdefMessage(ndef);
            if (message == null || message.getRecords().length == 0) {
                sb.append("NDEF 内容：空\n");
            } else {
                NdefRecord[] records = message.getRecords();
                sb.append("记录数量：").append(records.length).append("\n");
                for (int i = 0; i < records.length; i++) {
                    sb.append("\n[记录 ").append(i + 1).append("]\n");
                    sb.append(describeRecord(records[i])).append("\n");
                }
            }
        } else {
            sb.append("\n--- NDEF 信息 ---\n");
            sb.append("该卡片/标签不包含 NDEF 数据（如普通门禁卡、工牌或空白标签）\n");
        }

        return sb.toString().trim();
    }

    private static void appendTechDetails(@NonNull Tag tag, @NonNull StringBuilder sb) {
        NfcA nfcA = NfcA.get(tag);
        if (nfcA != null) {
            sb.append("NfcA ATQA：").append(formatHexWithColon(nfcA.getAtqa())).append("\n");
            sb.append("NfcA SAK：").append(String.format(Locale.US, "0x%02X", nfcA.getSak())).append("\n");
        }
        NfcB nfcB = NfcB.get(tag);
        if (nfcB != null && nfcB.getApplicationData() != null) {
            sb.append("NfcB 应用数据：").append(formatHexWithColon(nfcB.getApplicationData())).append("\n");
        }
        IsoDep isoDep = IsoDep.get(tag);
        if (isoDep != null && isoDep.getHistoricalBytes() != null && isoDep.getHistoricalBytes().length > 0) {
            sb.append("IsoDep HistoricalBytes：").append(formatHexWithColon(isoDep.getHistoricalBytes())).append("\n");
        }
    }

    @Nullable
    private static NdefMessage readNdefMessage(@NonNull Ndef ndef) {
        // 优先尝试主动连接读取最新数据，若卡片快速移开则回退到系统缓存的 NDEF 消息
        try {
            ndef.connect();
            NdefMessage message = ndef.getNdefMessage();
            if (message != null) {
                return message;
            }
        } catch (IOException | FormatException | SecurityException ignored) {
        } finally {
            try {
                ndef.close();
            } catch (IOException ignored) {
            }
        }
        return ndef.getCachedNdefMessage();
    }

    @NonNull
    public static String describeRecord(@NonNull NdefRecord record) {
        short tnf = record.getTnf();
        byte[] type = record.getType();
        byte[] payload = record.getPayload();

        if (tnf == NdefRecord.TNF_WELL_KNOWN && Arrays.equals(type, NdefRecord.RTD_TEXT)) {
            return "类型：文本 (RTD_TEXT)\n内容：" + parseTextPayload(payload);
        }
        if (tnf == NdefRecord.TNF_WELL_KNOWN && Arrays.equals(type, NdefRecord.RTD_URI)) {
            Uri uri = record.toUri();
            return "类型：链接 (RTD_URI)\n内容：" + (uri != null ? uri.toString() : formatHexWithColon(payload));
        }
        if (tnf == NdefRecord.TNF_ABSOLUTE_URI) {
            return "类型：绝对 URI\n内容：" + new String(payload, StandardCharsets.UTF_8);
        }
        if (tnf == NdefRecord.TNF_MIME_MEDIA) {
            String mimeType = new String(type, StandardCharsets.US_ASCII);
            return "类型：MIME (" + mimeType + ")\n内容：" + new String(payload, StandardCharsets.UTF_8);
        }
        if (tnf == NdefRecord.TNF_EXTERNAL_TYPE) {
            String externalType = new String(type, StandardCharsets.US_ASCII);
            return "类型：外部类型 (" + externalType + ")\n内容：" + new String(payload, StandardCharsets.UTF_8);
        }
        return "类型：TNF=" + tnf + "\n原始数据：" + formatHexWithColon(payload);
    }

    @NonNull
    static String parseTextPayload(@Nullable byte[] payload) {
        if (payload == null || payload.length == 0) {
            return "";
        }
        boolean isUtf16 = (payload[0] & 0x80) != 0;
        int languageLength = payload[0] & 0x3F;
        if (1 + languageLength > payload.length) {
            return new String(payload, StandardCharsets.UTF_8);
        }
        Charset charset = isUtf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8;
        return new String(payload, 1 + languageLength, payload.length - 1 - languageLength, charset);
    }

    @NonNull
    public static String formatHexWithColon(@Nullable byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "无";
        }
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (int i = 0; i < bytes.length; i++) {
            if (i > 0) {
                sb.append(':');
            }
            sb.append(String.format(Locale.US, "%02X", bytes[i]));
        }
        return sb.toString();
    }
}
