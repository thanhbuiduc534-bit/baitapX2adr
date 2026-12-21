package vn.edu.example.cameralab;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

import vn.edu.example.cameralab.databinding.ActivityCompassBinding;

/** La bàn dùng TYPE_ROTATION_VECTOR + getRotationMatrixFromVector (cảm biến "ảo" đã hợp nhất). */
public class CompassActivity extends AppCompatActivity implements SensorEventListener {

    private ActivityCompassBinding binding;
    private SensorManager sm;
    private Sensor rotation;
    private final HeadingTracker tracker = new HeadingTracker(0.85);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCompassBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sm = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        rotation = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);   // có thể null
        if (rotation == null) {
            binding.tvAzimuth.setText("N/A");
            binding.tvCompassHint.setText("Máy không có cảm biến hướng (ROTATION_VECTOR).");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (rotation != null) {
            tracker.reset();
            sm.registerListener(this, rotation, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        sm.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ROTATION_VECTOR) return;
        float azimuth = tracker.update(event.values);          // 0° = hướng Bắc
        binding.imgCompass.setRotation(-azimuth);                     // xoay kim ngược chiều máy
        binding.tvAzimuth.setText(String.format(Locale.US, "%.0f° %s",
                azimuth, HeadingTracker.toCompassPoint(azimuth)));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) {
            binding.tvCompassHint.setText("Độ chính xác thấp: hãy xoay máy theo hình số 8 để hiệu chỉnh.");
        }
    }
}
