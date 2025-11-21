package com.airtlab.screenshoot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ScreenshotService extends Service {
    private static final String TAG = "ScreenshotService";
    private static final int SCREENSHOT_INTERVAL = 5000; // 5秒
    private static final String CHANNEL_ID = "ScreenshotServiceChannel";
    private static final int NOTIFICATION_ID = 1;
    
    private MediaProjectionManager mProjectionManager;
    private MediaProjection mMediaProjection;
    private VirtualDisplay mVirtualDisplay;
    private ImageReader mImageReader;
    private Handler mHandler;
    private Runnable mScreenshotRunnable;
    private boolean mIsProcessingScreenshot = false;
    
    private int mScreenWidth;
    private int mScreenHeight;
    private int mScreenDensity;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "Service created");
        
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, createNotification());
        
        mHandler = new Handler(Looper.getMainLooper());
        
        WindowManager windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics metrics = new DisplayMetrics();
        windowManager.getDefaultDisplay().getMetrics(metrics);
        mScreenWidth = metrics.widthPixels;
        mScreenHeight = metrics.heightPixels;
        mScreenDensity = metrics.densityDpi;
        
        mProjectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
    }
    
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Screenshot Service Channel",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }
    
    private Notification createNotification() {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("截图服务")
                .setContentText("正在后台进行定时截图")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setOngoing(true)
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "Service started with intent=" + intent + ", flags=" + flags + ", startId=" + startId);
        
        if (intent != null) {
            int resultCode = intent.getIntExtra("resultCode", -1);
            Intent resultData = intent.getParcelableExtra("resultData");
            
            Log.d(TAG, "Received resultCode=" + resultCode + ", resultData=" + resultData);
            Log.d(TAG, "Intent extras keys: " + (intent.getExtras() != null ? intent.getExtras().keySet().toString() : "null"));

            Toast.makeText(this, "resultCode: " + resultCode + ", resultData: " + resultData, Toast.LENGTH_SHORT).show();
            
            if (resultCode == -1 && resultData != null) {
                Log.d(TAG, "Starting projection with valid resultCode and resultData");
                startProjection(resultCode, resultData);
            } else {
                Log.w(TAG, "Invalid resultCode or resultData: resultCode=" + resultCode + ", resultData=" + resultData);
            }
        } else {
            Log.w(TAG, "onStartCommand called with null intent - Service may have been restarted by system");
            Toast.makeText(this, "Service restarted with null intent", Toast.LENGTH_SHORT).show();
        }
        
        return START_STICKY;
    }

    private void startProjection(int resultCode, Intent resultData) {
        mMediaProjection = mProjectionManager.getMediaProjection(resultCode, resultData);
        
        mImageReader = ImageReader.newInstance(mScreenWidth, mScreenHeight, PixelFormat.RGBA_8888, 2);
        
        mVirtualDisplay = mMediaProjection.createVirtualDisplay(
                "ScreenshotDisplay",
                mScreenWidth,
                mScreenHeight,
                mScreenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mImageReader.getSurface(),
                null,
                null
        );
        
        // 开始定时截图
        startScreenshotTimer();
    }

    private void startScreenshotTimer() {
        mScreenshotRunnable = new Runnable() {
            @Override
            public void run() {
                if (mIsProcessingScreenshot) {
                    mHandler.postDelayed(this, SCREENSHOT_INTERVAL);
                    return;
                }
                
                if (mImageReader != null && mVirtualDisplay != null) {
                    mIsProcessingScreenshot = true;
                    Image image = null;
                    try {
                        // 从ImageReader获取最新图像
                        image = mImageReader.acquireLatestImage();
                        if (image != null) {
                            Bitmap bitmap = imageToBitmap(image);
                            saveScreenshot(bitmap);
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error processing image", e);
                    } finally {
                        if (image != null) {
                            image.close();
                        }
                        mIsProcessingScreenshot = false;
                    }
                }
                mHandler.postDelayed(this, SCREENSHOT_INTERVAL);
            }
        };
        
        // 延迟5秒后开始第一次截图，然后每5秒执行一次
        mHandler.postDelayed(mScreenshotRunnable, SCREENSHOT_INTERVAL);
    }

    private Bitmap imageToBitmap(Image image) {
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer buffer = planes[0].getBuffer();
        int pixelStride = planes[0].getPixelStride();
        int rowStride = planes[0].getRowStride();
        int rowPadding = rowStride - pixelStride * mScreenWidth;

        Bitmap bitmap = Bitmap.createBitmap(
                mScreenWidth + rowPadding / pixelStride,
                mScreenHeight,
                Bitmap.Config.ARGB_8888
        );
        bitmap.copyPixelsFromBuffer(buffer);
        
        if (rowPadding != 0) {
            // 裁剪掉padding部分
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, mScreenWidth, mScreenHeight);
        }
        
        return bitmap;
    }

    private void saveScreenshot(Bitmap bitmap) {
        try {
            File screenshotsDir = new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "screenshots");
            if (!screenshotsDir.exists()) {
                screenshotsDir.mkdirs();
            }
            
            String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
            String filename = "screenshot_" + timestamp + ".png";
            File file = new File(screenshotsDir, filename);
            
            FileOutputStream fos = new FileOutputStream(file);
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
            fos.close();
            
            String filePath = file.getAbsolutePath();
            Log.d(TAG, "Screenshot saved: " + filePath);
            System.out.println("Screenshot saved: " + filePath);

            Toast.makeText(this, "Screenshot saved: " + filePath, Toast.LENGTH_SHORT).show();
            
        } catch (IOException e) {
            Log.e(TAG, "Error saving screenshot", e);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "Service destroyed");
        
        if (mScreenshotRunnable != null) {
            mHandler.removeCallbacks(mScreenshotRunnable);
        }
        
        if (mVirtualDisplay != null) {
            mVirtualDisplay.release();
        }
        
        if (mMediaProjection != null) {
            mMediaProjection.stop();
        }
        
        if (mImageReader != null) {
            mImageReader.close();
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

