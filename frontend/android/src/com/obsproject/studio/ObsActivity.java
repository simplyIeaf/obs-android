package com.obsproject.studio;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.system.ErrnoException;
import android.system.Os;
import android.util.DisplayMetrics;
import android.util.Log;

import org.qtproject.qt.android.bindings.QtActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ObsActivity extends QtActivity {
    private static final String TAG = "obs";
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static final float DESKTOP_WIDTH = 1100.0f;
    private static final float DESKTOP_HEIGHT = 620.0f;
    private static final int REQUEST_STARTUP = 100;
    private static final int REQUEST_CAMERA = 101;
    private static final int REQUEST_MICROPHONE = 102;
    private static ObsActivity instance;
    private boolean storageRequested;

    static void runOnUi(Runnable task) {
        handler.post(task);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        instance = this;
        ObsCapture.init(getApplicationContext());
        prepareEnvironment();
        extractData();
        System.loadLibrary("android-capture");
        super.onCreate(savedInstanceState);
        requestRuntimePermissions();
    }

    private void prepareEnvironment() {
        File videos = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "OBS");
        if (!videos.isDirectory() && !videos.mkdirs()) {
            videos = getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        }

        DisplayMetrics metrics = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        float width = Math.max(metrics.widthPixels, metrics.heightPixels) / metrics.density;
        float height = Math.min(metrics.widthPixels, metrics.heightPixels) / metrics.density;
        float scale = Math.min(1.0f, Math.min(width / DESKTOP_WIDTH, height / DESKTOP_HEIGHT));

        try {
            Os.setenv("HOME", dataDirectory().getAbsolutePath(), true);
            if (videos != null) {
                Os.setenv("OBS_ANDROID_VIDEO_DIR", videos.getAbsolutePath(), true);
            }
            Os.setenv("QT_SCALE_FACTOR", String.format(Locale.US, "%.3f", scale), true);
        } catch (ErrnoException error) {
            Log.e(TAG, "Failed to set the environment", error);
        }
    }

    private File dataDirectory() {
        File shared = new File(Environment.getExternalStorageDirectory(), getPackageName());
        if (hasAllFilesAccess() && (shared.isDirectory() || shared.mkdirs()) && shared.canWrite()) {
            return shared;
        }

        if (!storageRequested && Build.VERSION.SDK_INT >= 30) {
            storageRequested = true;
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } catch (RuntimeException error) {
                Log.w(TAG, "Could not open the all files access settings", error);
            }
        }

        File external = getExternalFilesDir(null);
        if (external != null && (external.isDirectory() || external.mkdirs())) {
            return external;
        }
        return getFilesDir();
    }

    private static boolean hasAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return instance != null
                && instance.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void extractData() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            byte[] stamp = Long.toString(info.lastUpdateTime).getBytes(StandardCharsets.UTF_8);
            File target = new File(getFilesDir(), "obs");
            File marker = new File(getFilesDir(), "obs.stamp");

            if (marker.isFile() && java.util.Arrays.equals(Files.readAllBytes(marker.toPath()), stamp)) {
                return;
            }

            delete(target);
            copyAssets(getAssets(), "obs", target);
            Files.write(marker.toPath(), stamp);
        } catch (IOException | PackageManager.NameNotFoundException error) {
            Log.e(TAG, "Failed to extract the OBS data files", error);
        }
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                delete(child);
            }
        }
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Could not delete " + file);
        }
    }

    private static void copyAssets(AssetManager assets, String source, File target) throws IOException {
        String[] children = assets.list(source);

        if (children != null && children.length > 0) {
            if (!target.isDirectory() && !target.mkdirs()) {
                throw new IOException("Could not create " + target);
            }
            for (String child : children) {
                copyAssets(assets, source + "/" + child, new File(target, child));
            }
            return;
        }

        try (InputStream input = assets.open(source); OutputStream output = new FileOutputStream(target)) {
            byte[] buffer = new byte[65536];
            int length;
            while ((length = input.read(buffer)) > 0) {
                output.write(buffer, 0, length);
            }
        }
    }

    private void requestRuntimePermissions() {
        List<String> wanted = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            wanted.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT <= 29) {
            wanted.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }

        wanted.removeIf(name -> checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED);
        if (!wanted.isEmpty()) {
            requestPermissions(wanted.toArray(new String[0]), REQUEST_STARTUP);
        }
    }

    static ObsActivity current() {
        return instance;
    }

    static boolean hasPermission(String name) {
        return instance != null && instance.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED;
    }

    static void askPermission(final String name, final int code) {
        runOnUi(() -> {
            if (instance == null || instance.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED) {
                ObsCapture.refresh();
                return;
            }
            instance.requestPermissions(new String[] {name}, code);
        });
    }

    static void askCamera() {
        askPermission(Manifest.permission.CAMERA, REQUEST_CAMERA);
    }

    static void askMicrophone() {
        askPermission(Manifest.permission.RECORD_AUDIO, REQUEST_MICROPHONE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        ObsCapture.refresh();
        if (requestCode == REQUEST_CAMERA || requestCode == REQUEST_MICROPHONE) {
            ObsCapture.permissionResult(requestCode == REQUEST_CAMERA);
        }
    }

    @Override
    protected void onDestroy() {
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }
}
