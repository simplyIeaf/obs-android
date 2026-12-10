package org.obsproject.studio;

import android.Manifest;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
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

    static void runOnUi(Runnable task) {
        handler.post(task);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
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
            Os.setenv("HOME", getFilesDir().getAbsolutePath(), true);
            if (videos != null) {
                Os.setenv("OBS_ANDROID_VIDEO_DIR", videos.getAbsolutePath(), true);
            }
            Os.setenv("QT_SCALE_FACTOR", String.format(Locale.US, "%.3f", scale), true);
        } catch (ErrnoException error) {
            Log.e(TAG, "Failed to set the environment", error);
        }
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
        wanted.add(Manifest.permission.CAMERA);
        wanted.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33) {
            wanted.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT <= 29) {
            wanted.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }

        wanted.removeIf(name -> checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED);
        if (!wanted.isEmpty()) {
            requestPermissions(wanted.toArray(new String[0]), 100);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        ObsCapture.refresh();
    }
}
