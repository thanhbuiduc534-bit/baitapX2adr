package vn.edu.example.cameralab;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.SystemClock;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

import vn.edu.example.cameralab.databinding.ActivitySensorBinding;

/** Màn hình Sensor: x, y, z của gia tốc kế (có lọc trọng lực), g-force, số lần lắc, độ sáng (LIGHT). */
public class SensorActivity extends AppCompatActivity implements SensorEventListener {

    private static final float ALPHA = 0.8f;
    private static final float SHAKE_THRESHOLD_G = 2.5f;
    private static final long SHAKE_GAP_MS = 1000;

    private ActivitySensorBinding binding;
    private SensorManager sm;
    private Sensor accel, light;

    private final float[] gravity = new float[3];
    private final float[] linear = new float[3];
    private long lastShake = 0;
    private int shakeCount = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySensorBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sm = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);   // có thể null
        light = sm.getDefaultSensor(Sensor.TYPE_LIGHT);           // có thể null

        if (accel == null) binding.tvXyz.setText("Máy không có gia tốc kế");
        if (light == null) binding.tvLight.setText("Máy không có cảm biến ánh sáng");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (accel != null) sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI);
        if (light != null) sm.registerListener(this, light, SensorManager.SENSOR_DELAY_UI);
    }

    @Override
    protected void onPause() {
        super.onPause();
        sm.unregisterListener(this);                              // tiết kiệm pin
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        int type = event.sensor.getType();
        if (type == Sensor.TYPE_ACCELEROMETER) {
            float x = event.values[0], y = event.values[1], z = event.values[2];
            binding.tvXyz.setText(String.format(Locale.US, "x=%.2f  y=%.2f  z=%.2f", x, y, z));

            for (int i = 0; i < 3; i++) {
                gravity[i] = ALPHA * gravity[i] + (1 - ALPHA) * event.values[i];  // thông thấp
                linear[i] = event.values[i] - gravity[i];                         // thông cao
            }
            binding.tvLinear.setText(String.format(Locale.US,
                    "Sau lọc (bỏ trọng lực): %.2f, %.2f, %.2f", linear[0], linear[1], linear[2]));

            float gX = x / SensorManager.GRAVITY_EARTH;
            float gY = y / SensorManager.GRAVITY_EARTH;
            float gZ = z / SensorManager.GRAVITY_EARTH;
            double gForce = Math.sqrt(gX * gX + gY * gY + gZ * gZ);
            binding.tvGForce.setText(String.format(Locale.US, "g-force: %.2f g", gForce));

            long now = SystemClock.elapsedRealtime();
            if (gForce > SHAKE_THRESHOLD_G && now - lastShake > SHAKE_GAP_MS) {
                lastShake = now;
                shakeCount++;
                binding.tvShake.setText("Số lần lắc: " + shakeCount);
            }
        } else if (type == Sensor.TYPE_LIGHT) {
            binding.tvLight.setText(String.format(Locale.US, "Ánh sáng: %.0f lx", event.values[0]));
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
