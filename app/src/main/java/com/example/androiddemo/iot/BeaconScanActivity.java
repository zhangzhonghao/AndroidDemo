package com.example.androiddemo.iot;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.example.androiddemo.R;
import com.google.android.material.appbar.MaterialToolbar;

public final class BeaconScanActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_iot_container);
        MaterialToolbar toolbar = findViewById(R.id.iot_toolbar);
        toolbar.setTitle(R.string.iot_beacon_scan_title);
        toolbar.setNavigationOnClickListener(view -> finish());
        if (savedInstanceState == null) {
            String wakeupText = getIntent() != null
                    ? getIntent().getStringExtra(BeaconWakeupManager.EXTRA_WAKEUP_BEACON_TEXT)
                    : null;
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.iot_fragment_container, BeaconScanFragment.newInstance(wakeupText))
                    .commit();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null) {
            return;
        }
        String wakeupText = intent.getStringExtra(BeaconWakeupManager.EXTRA_WAKEUP_BEACON_TEXT);
        if (TextUtils.isEmpty(wakeupText)) {
            return;
        }
        Fragment fragment = getSupportFragmentManager().findFragmentById(R.id.iot_fragment_container);
        if (fragment instanceof BeaconScanFragment) {
            ((BeaconScanFragment) fragment).showWakeupBanner(wakeupText);
        }
    }
}
