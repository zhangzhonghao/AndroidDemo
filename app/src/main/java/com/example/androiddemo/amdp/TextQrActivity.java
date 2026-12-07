package com.example.androiddemo.amdp;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.example.androiddemo.R;
import com.google.android.material.appbar.MaterialToolbar;

public final class TextQrActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_text_qr);
        MaterialToolbar toolbar = findViewById(R.id.qr_toolbar);
        toolbar.setNavigationOnClickListener(view -> finish());
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.qr_fragment_container, new TextQrFragment())
                    .commit();
        }
    }
}
