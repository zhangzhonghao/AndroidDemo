package com.example.androiddemo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.IdRes;
import androidx.appcompat.app.AppCompatActivity;

import com.example.androiddemo.amdp.TextQrActivity;
import com.example.androiddemo.iot.BeaconCreateActivity;
import com.example.androiddemo.iot.BeaconScanActivity;
import com.example.androiddemo.iot.NfcScanActivity;

import com.example.androiddemo.location.LocationGpsActivity;
import com.example.androiddemo.location.LocationGeofenceActivity;
import com.example.androiddemo.location.LocationDistanceActivity;
import com.example.androiddemo.location.LocationMapActivity;
import com.example.androiddemo.location.LocationNavigationActivity;
import com.example.androiddemo.ai.AiChatActivity;
import com.example.androiddemo.ai.AiChatApiActivity;
import com.example.androiddemo.ai.PetActivity;
import com.example.androiddemo.ai.AilImageGenActivity;
import com.example.androiddemo.ai.AiCodeActivity;
import com.example.androiddemo.ai.AiTtsActivity;
import com.example.androiddemo.ai.AiVisionActivity;
import com.example.androiddemo.ai.SmartQaActivity;
import com.example.androiddemo.ui.bottomnav.BottomNavFoldableActivity;
import com.example.androiddemo.life.LifeServiceHomeActivity;
import com.example.androiddemo.health.HealthHomeActivity;
import com.example.androiddemo.game.GameHomeActivity;
import com.example.androiddemo.sensor.SensorHomeActivity;
import com.example.androiddemo.efficiency.EfficiencyHomeActivity;
import com.example.androiddemo.finance.FinanceHomeActivity;
import com.example.androiddemo.tools.ToolsHomeActivity;
import com.example.androiddemo.tools.SecurityHomeActivity;
import com.example.androiddemo.basic.BasicToolsHomeActivity;
import com.example.androiddemo.trace.CustomTraceActivity;
import com.example.androiddemo.trace.CrashTraceActivity;
import com.example.androiddemo.trace.WhiteScreenTraceActivity;
import com.example.androiddemo.trace.LagTraceActivity;
import com.example.androiddemo.trace.PerformanceTraceActivity;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        bindFeatureEntries();
    }

    private void bindFeatureEntries() {
        bindFeature(R.id.btn_amdp_qr, TextQrActivity.class);
        bindFeature(R.id.btn_iot_nfc_scan, NfcScanActivity.class);
        bindFeature(R.id.btn_iot_beacon_create, BeaconCreateActivity.class);
        bindFeature(R.id.btn_iot_beacon_scan, BeaconScanActivity.class);
        bindFeature(R.id.btn_location_gps, LocationGpsActivity.class);
        bindFeature(R.id.btn_location_geofence, LocationGeofenceActivity.class);
        bindFeature(R.id.btn_location_distance, LocationDistanceActivity.class);
        bindFeature(R.id.btn_location_map, LocationMapActivity.class);
        bindFeature(R.id.btn_location_navigation, LocationNavigationActivity.class);
        bindFeature(R.id.btn_ai_voice, AiChatApiActivity.class);
        bindFeature(R.id.btn_ai_voice_sdk, AiChatActivity.class);
        bindFeature(R.id.btn_ai_pet, PetActivity.class);
        bindFeature(R.id.btn_ai_image_gen, AilImageGenActivity.class);
        bindFeature(R.id.btn_ai_tts, AiTtsActivity.class);
        bindFeature(R.id.btn_ai_vision, AiVisionActivity.class);
        bindFeature(R.id.btn_ai_code, AiCodeActivity.class);
        bindFeature(R.id.btn_ai_smart_qa, SmartQaActivity.class);
        bindFeature(R.id.btn_ui_bottom_nav_foldable, BottomNavFoldableActivity.class);
        bindFeature(R.id.btn_life_service, LifeServiceHomeActivity.class);
        bindFeature(R.id.btn_health, HealthHomeActivity.class);
        bindFeature(R.id.btn_game, GameHomeActivity.class);
        bindFeature(R.id.btn_sensor, SensorHomeActivity.class);
        bindFeature(R.id.btn_efficiency, EfficiencyHomeActivity.class);
        bindFeature(R.id.btn_finance, FinanceHomeActivity.class);
        bindFeature(R.id.btn_tools, ToolsHomeActivity.class);
        bindFeature(R.id.btn_basic_tools, BasicToolsHomeActivity.class);
        bindFeature(R.id.btn_trace_custom, CustomTraceActivity.class);
        bindFeature(R.id.btn_trace_crash, CrashTraceActivity.class);
        bindFeature(R.id.btn_trace_white_screen, WhiteScreenTraceActivity.class);
        bindFeature(R.id.btn_trace_lag, LagTraceActivity.class);
        bindFeature(R.id.btn_trace_performance, PerformanceTraceActivity.class);
        bindFeature(R.id.btn_security_center, SecurityHomeActivity.class);
    }

    private void bindFeature(@IdRes int buttonId, Class<? extends Activity> destination) {
        findViewById(buttonId).setOnClickListener(
                view -> startActivity(new Intent(this, destination)));
    }
}
