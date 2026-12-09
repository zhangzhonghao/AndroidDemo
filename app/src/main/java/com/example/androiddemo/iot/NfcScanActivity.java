package com.example.androiddemo.iot;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.example.androiddemo.R;
import com.google.android.material.appbar.MaterialToolbar;

public final class NfcScanActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_iot_container);
        MaterialToolbar toolbar = findViewById(R.id.iot_toolbar);
        toolbar.setTitle(R.string.iot_nfc_scan_title);
        toolbar.setNavigationOnClickListener(view -> finish());
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.iot_fragment_container, new NfcScanFragment())
                    .commit();
        }
    }
}
