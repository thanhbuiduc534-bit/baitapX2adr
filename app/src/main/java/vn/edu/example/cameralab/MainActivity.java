package vn.edu.example.cameralab;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.core.TorchState;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.common.util.concurrent.ListenableFuture;

import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import vn.edu.example.cameralab.databinding.ActivityMainBinding;

/**
 * Màn hình chính: CameraX (preview, chụp, đổi camera, đèn flash, phân tích độ sáng)
 * + "Lắc để chụp" bằng gia tốc kế (debounce + rung phản hồi).
 */
public class MainActivity extends AppCompatActivity implements SensorEventListener {

    private static final String TAG = "CameraLab";
    private static final float SHAKE_THRESHOLD_G = 2.5f;   // ngưỡng lắc (đơn vị g)
    private static final long SHAKE_GAP_MS = 1000;         // debounce 1 giây

    private ActivityMainBinding binding;

    // --- Camera ---
    private ExecutorService cameraExecutor;
    private ImageCapture imageCapture;
    private Camera camera;
    private CameraSelector selector = CameraSelector.DEFAULT_BACK_CAMERA;
    private boolean cameraStarted = false;

    // --- Sensor ---
    private SensorManager sm;
    private Sensor accel;
    private long lastShake = 0;

    // ------------------------------------------------------------------
    // Quyền: đăng ký launcher ở mức thuộc tính (trước khi Activity STARTED)
    // ------------------------------------------------------------------
    private final ActivityResultLauncher<String> requestCamera =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) startCamera();
                        else showPermissionDenied();
                    });

    // Android 7–9 (API 24–28) cần thêm quyền ghi bộ nhớ để lưu ảnh vào Pictures/
    private final ActivityResultLauncher<String> requestStorage =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) takePhoto();
                        else Toast.makeText(this, "Cần quyền ghi bộ nhớ để lưu ảnh",
                                Toast.LENGTH_SHORT).show();
                    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        cameraExecutor = Executors.newSingleThreadExecutor();

        sm = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);          // có thể null
        if (accel == null) {
            Toast.makeText(this, "Máy không có gia tốc kế: tính năng lắc bị tắt",
                    Toast.LENGTH_LONG).show();
        }

        setupListeners();
        setCameraControlsEnabled(false);
        checkAndStart();
    }

    private void setupListeners() {
        binding.btnCapture.setOnClickListener(v -> takePhoto());

        // Đổi camera trước / sau
        binding.btnSwitch.setOnClickListener(v -> {
            selector = (selector == CameraSelector.DEFAULT_BACK_CAMERA)
                    ? CameraSelector.DEFAULT_FRONT_CAMERA
                    : CameraSelector.DEFAULT_BACK_CAMERA;
            startCamera();                       // bind lại với camera mới
        });

        // Bật / tắt đèn flash (torch)
        binding.btnTorch.setOnClickListener(v -> {
            if (camera == null || !camera.getCameraInfo().hasFlashUnit()) return;
            Integer state = camera.getCameraInfo().getTorchState().getValue();
            camera.getCameraControl().enableTorch(state == null || state != TorchState.ON);
        });

        binding.btnSensor.setOnClickListener(v ->
                startActivity(new Intent(this, SensorActivity.class)));
        binding.btnCompass.setOnClickListener(v ->
                startActivity(new Intent(this, CompassActivity.class)));
    }

    // ------------------------------------------------------------------
    // Luồng xin quyền chuẩn: khai báo -> kiểm tra -> giải thích -> xin -> xử lý kết quả
    // ------------------------------------------------------------------
    private void checkAndStart() {
        String p = Manifest.permission.CAMERA;
        if (ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED) {
            startCamera();                                        // đã có quyền
        } else if (shouldShowRequestPermissionRationale(p)) {
            new AlertDialog.Builder(this)                         // giải thích trước khi hỏi lại
                    .setTitle("Cần quyền Camera")
                    .setMessage("Ứng dụng cần camera để chụp ảnh.")
                    .setPositiveButton("Đồng ý", (d, w) -> requestCamera.launch(p))
                    .setNegativeButton("Huỷ", (d, w) -> showPermissionDenied())
                    .show();
        } else {
            requestCamera.launch(p);                              // hỏi lần đầu
        }
    }

    private void showPermissionDenied() {
        Snackbar.make(binding.getRoot(), "Chưa có quyền Camera", Snackbar.LENGTH_LONG)
                .setAction("Mở Cài đặt", v -> {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", getPackageName(), null));
                    startActivity(i);
                })
                .show();
        setCameraControlsEnabled(false);   // vô hiệu hoá chức năng, KHÔNG thoát app
    }

    private void setCameraControlsEnabled(boolean enabled) {
        binding.btnCapture.setEnabled(enabled);
        binding.btnSwitch.setEnabled(enabled);
        binding.btnTorch.setEnabled(enabled);
    }

    // ------------------------------------------------------------------
    // CameraX
    // ------------------------------------------------------------------
    private void startCamera() {
        cameraStarted = true;
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());

                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build();

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(cameraExecutor, image -> {
                    ByteBuffer buffer = image.getPlanes()[0].getBuffer();   // kênh Y = độ sáng
                    byte[] data = new byte[buffer.remaining()];
                    buffer.get(data);
                    long sum = 0;
                    for (byte b : data) sum += (b & 0xFF);                  // byte Java có dấu
                    double luma = (double) sum / data.length;
                    runOnUiThread(() -> binding.tvLuma.setText(
                            String.format(Locale.US, "Độ sáng: %.0f", luma)));
                    image.close();                                          // BẮT BUỘC đóng frame
                });

                provider.unbindAll();
                camera = provider.bindToLifecycle(this, selector, preview, imageCapture, analysis);
                onCameraBound();
            } catch (ExecutionException | InterruptedException | IllegalArgumentException e) {
                Log.e(TAG, "Không mở được camera", e);
                cameraStarted = false;
                if (selector != CameraSelector.DEFAULT_BACK_CAMERA) {
                    // máy không có camera trước -> quay lại camera sau
                    Toast.makeText(this, "Không mở được camera này, quay lại camera sau",
                            Toast.LENGTH_SHORT).show();
                    selector = CameraSelector.DEFAULT_BACK_CAMERA;
                    startCamera();
                } else {
                    Toast.makeText(this, "Không mở được camera", Toast.LENGTH_SHORT).show();
                }
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void onCameraBound() {
        setCameraControlsEnabled(true);
        boolean hasFlash = camera.getCameraInfo().hasFlashUnit();
        binding.btnTorch.setVisibility(hasFlash ? View.VISIBLE : View.GONE);
        if (hasFlash) {
            camera.getCameraInfo().getTorchState().observe(this, state ->
                    binding.btnTorch.setText(state != null && state == TorchState.ON
                            ? "Tắt đèn" : "Bật đèn"));
        }
    }

    // ------------------------------------------------------------------
    // Chụp ảnh + lưu MediaStore (Pictures/CameraLab)
    // ------------------------------------------------------------------
    private ImageCapture.OutputFileOptions buildOutputOptions() {
        String name = "IMG_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {          // Android 10+
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/CameraLab");
        }
        return new ImageCapture.OutputFileOptions.Builder(
                getContentResolver(),
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values).build();
    }

    private void takePhoto() {
        // Kiểm tra lại quyền mỗi lần dùng: quyền có thể bị thu hồi / "Chỉ lần này"
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            showPermissionDenied();
            return;
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && ContextCompat.checkSelfPermission(this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        if (imageCapture == null) return;

        imageCapture.takePicture(buildOutputOptions(), ContextCompat.getMainExecutor(this),
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(@NonNull ImageCapture.OutputFileResults r) {
                        String msg = "Đã lưu: " + r.getSavedUri();
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException e) {
                        Log.e(TAG, "Lỗi chụp ảnh: " + e.getImageCaptureError(), e);
                        Toast.makeText(MainActivity.this, "Lỗi chụp ảnh",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    // ------------------------------------------------------------------
    // Sensor: đăng ký theo vòng đời, lắc để chụp
    // ------------------------------------------------------------------
    @Override
    protected void onResume() {
        super.onResume();
        if (accel != null) sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI);
        // Quay lại từ Cài đặt sau khi cấp quyền -> tự bật camera
        if (!cameraStarted && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        sm.unregisterListener(this);                       // tiết kiệm pin
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;
        float x = event.values[0], y = event.values[1], z = event.values[2];
        binding.tvXyz.setText(String.format(Locale.US, "x=%.1f y=%.1f z=%.1f", x, y, z));
        detectShake(x, y, z);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private void detectShake(float x, float y, float z) {
        float gX = x / SensorManager.GRAVITY_EARTH;
        float gY = y / SensorManager.GRAVITY_EARTH;
        float gZ = z / SensorManager.GRAVITY_EARTH;
        double gForce = Math.sqrt(gX * gX + gY * gY + gZ * gZ);   // ≈ 1 g khi đứng yên
        long now = SystemClock.elapsedRealtime();
        if (gForce > SHAKE_THRESHOLD_G && now - lastShake > SHAKE_GAP_MS) {
            lastShake = now;
            onShake();
        }
    }

    @SuppressWarnings("deprecation")
    private void onShake() {
        Vibrator vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vib != null && vib.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vib.vibrate(80);                            // minSdk 24 -> API 24..25
            }
        }
        takePhoto();                                        // dùng lại hàm chụp
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();                          // giải phóng luồng phân tích
    }
}
