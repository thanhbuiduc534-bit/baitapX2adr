package vn.edu.example.cameralab;

import android.hardware.SensorManager;

/**
 * Tính hướng (azimuth, độ, 0° = Bắc) từ TYPE_ROTATION_VECTOR và làm mượt bằng
 * bộ lọc thông thấp trên vòng tròn (lọc sin/cos để không bị "nhảy" ở 359° -> 0°).
 * Dùng khi máy đặt nằm phẳng (la bàn).
 */
public class HeadingTracker {
    private final float[] rot = new float[9];
    private final float[] orientation = new float[3];
    private final float[] rv = new float[4];

    private final double alpha;      // gần 1 -> mượt hơn nhưng phản ứng chậm hơn
    private double sinAvg, cosAvg;
    private boolean hasValue = false;

    public HeadingTracker(double alpha) {
        this.alpha = alpha;
    }

    public float update(float[] rotationVector) {
        float[] v = rotationVector;
        if (v.length > 4) {                 // một số máy trả 5 phần tử -> cắt còn 4
            System.arraycopy(rotationVector, 0, rv, 0, 4);
            v = rv;
        }
        SensorManager.getRotationMatrixFromVector(rot, v);
        SensorManager.getOrientation(rot, orientation);
        double r = orientation[0];          // radian, -π..π

        if (!hasValue) {
            sinAvg = Math.sin(r);
            cosAvg = Math.cos(r);
            hasValue = true;
        } else {
            sinAvg = alpha * sinAvg + (1 - alpha) * Math.sin(r);
            cosAvg = alpha * cosAvg + (1 - alpha) * Math.cos(r);
        }
        double deg = Math.toDegrees(Math.atan2(sinAvg, cosAvg));
        return (float) ((deg + 360.0) % 360.0);
    }

    public void reset() {
        hasValue = false;
    }

    /** 8 hướng chính: N, NE, E, SE, S, SW, W, NW */
    public static String toCompassPoint(float deg) {
        String[] pts = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return pts[Math.round(deg / 45f) % 8];
    }
}
