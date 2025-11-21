package com.airtlab.screenshoot;

import androidx.appcompat.app.AppCompatActivity;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends AppCompatActivity {
    private static final int REQUEST_MEDIA_PROJECTION = 1000;
    private MediaProjectionManager mProjectionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        
        mProjectionManager = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        
        // 设置按钮点击监听器 - 点击时请求授权并启动服务
        Button btnHello = findViewById(R.id.btnHello);
        btnHello.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.d("MainActivity", "Button clicked");
                
                // 检查服务是否已经在运行
                if (isServiceRunning(ScreenshotService.class)) {
                    Toast.makeText(MainActivity.this, "截图服务已在运行中", Toast.LENGTH_SHORT).show();
                    Log.d("MainActivity", "Service is already running, skip permission request");
                } else {
                    // 服务未运行，请求屏幕录制权限
                    requestScreenCapturePermission();
                }
            }
        });
    }
    
    /**
     * 检查服务是否正在运行
     */
    private boolean isServiceRunning(Class<?> serviceClass) {
        ActivityManager manager = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningServiceInfo> runningServices = manager.getRunningServices(Integer.MAX_VALUE);
        
        for (ActivityManager.RunningServiceInfo service : runningServices) {
            if (serviceClass.getName().equals(service.service.getClassName())) {
                Log.d("MainActivity", "Service " + serviceClass.getSimpleName() + " is running");
                return true;
            }
        }
        Log.d("MainActivity", "Service " + serviceClass.getSimpleName() + " is not running");
        return false;
    }
    
    /**
     * 请求屏幕录制权限
     */
    private void requestScreenCapturePermission() {
        Intent captureIntent = mProjectionManager.createScreenCaptureIntent();
        startActivityForResult(captureIntent, REQUEST_MEDIA_PROJECTION);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        
        Log.d("MainActivity", "onActivityResult called: requestCode=" + requestCode + ", resultCode=" + resultCode);
        
        if (requestCode == REQUEST_MEDIA_PROJECTION) {
            Log.d("MainActivity", "MediaProjection result: resultCode=" + resultCode + ", data=" + data);
            if (resultCode == RESULT_OK) {
                // 启动截图服务
                Intent serviceIntent = new Intent(this, ScreenshotService.class);
                serviceIntent.putExtra("resultCode", resultCode);
                serviceIntent.putExtra("resultData", data);
                Log.d("MainActivity", "Starting ScreenshotService with resultCode=" + resultCode);
                startForegroundService(serviceIntent);
            } else {
                Log.w("MainActivity", "MediaProjection permission denied or cancelled, resultCode=" + resultCode);
            }
        }
    }
}