package com.example.androiddemo.iot;

import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.androiddemo.R;

/**
 * NFC 扫描页面内容：仅保留文本区域用于展示 NFC 扫描结果。
 */
public final class NfcScanFragment extends Fragment {

    private static final int READER_FLAGS =
            NfcAdapter.FLAG_READER_NFC_A
                    | NfcAdapter.FLAG_READER_NFC_B
                    | NfcAdapter.FLAG_READER_NFC_F
                    | NfcAdapter.FLAG_READER_NFC_V
                    | NfcAdapter.FLAG_READER_NFC_BARCODE;

    private NfcAdapter nfcAdapter;
    private TextView tvNfcResult;
    private boolean hasScannedResult = false;

    public NfcScanFragment() {
        super(R.layout.fragment_iot_nfc_scan);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        tvNfcResult = view.findViewById(R.id.tv_nfc_result);
        nfcAdapter = NfcAdapter.getDefaultAdapter(requireContext());
        updateIdleStatus();
    }

    @Override
    public void onResume() {
        super.onResume();
        updateIdleStatus();
        enableReaderMode();
    }

    @Override
    public void onPause() {
        super.onPause();
        disableReaderMode();
    }

    private void updateIdleStatus() {
        if (tvNfcResult == null) {
            return;
        }
        if (nfcAdapter == null) {
            tvNfcResult.setText("当前设备不支持 NFC。");
        } else if (!nfcAdapter.isEnabled()) {
            tvNfcResult.setText("NFC 未开启，请先在系统设置中打开 NFC，返回页面后将卡片或标签贴近手机背面感应区。");
        } else if (!hasScannedResult) {
            tvNfcResult.setText("NFC 已就绪，请将 NFC 卡片或标签贴近手机背面感应区...");
        }
    }

    private void enableReaderMode() {
        if (nfcAdapter == null || !nfcAdapter.isEnabled() || !isAdded()) {
            return;
        }
        // 使用 ReaderMode 在前台直接拦截所有 NFC 标签类型，避免系统弹窗干扰
        nfcAdapter.enableReaderMode(requireActivity(), this::onTagDiscovered, READER_FLAGS, null);
    }

    private void disableReaderMode() {
        if (nfcAdapter != null && isAdded()) {
            nfcAdapter.disableReaderMode(requireActivity());
        }
    }

    private void onTagDiscovered(@NonNull Tag tag) {
        String parsed = NfcTagParser.parse(tag);
        if (!isAdded()) {
            return;
        }
        requireActivity().runOnUiThread(() -> {
            if (!isAdded() || tvNfcResult == null) {
                return;
            }
            hasScannedResult = true;
            tvNfcResult.setText(parsed);
        });
    }
}
