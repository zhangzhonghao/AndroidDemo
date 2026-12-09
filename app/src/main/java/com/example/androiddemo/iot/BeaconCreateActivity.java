package com.example.androiddemo.iot;

import android.os.Bundle;
import android.view.WindowManager;

import androidx.appcompat.app.AppCompatActivity;

import com.example.androiddemo.R;
import com.google.android.material.appbar.MaterialToolbar;

public final class BeaconCreateActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 保持信标创建页常亮，避免国产机型息屏后系统立即冻结 BLE 外设广播
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_iot_container);
        MaterialToolbar toolbar = findViewById(R.id.iot_toolbar);
        toolbar.setTitle(R.string.iot_beacon_create_title);
        toolbar.setNavigationOnClickListener(view -> finish());
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.iot_fragment_container, new BeaconCreateFragment())
                    .commit();
        }
    }
}
