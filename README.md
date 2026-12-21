# CameraLab — Lập trình Android · Bài 1: Camera & Sensor

Ứng dụng Android (Java, ViewBinding, Gradle Groovy) tích hợp **CameraX** và **Sensor Framework**.



## Tính năng

### Bắt buộc
| Yêu cầu | Vị trí trong code |
| --- | --- |
| Xin quyền CAMERA đúng quy trình (khai báo → kiểm tra → giải thích → xin → xử lý từ chối, mở Cài đặt) | `MainActivity.checkAndStart()`, `showPermissionDenied()` |
| Preview, chụp ảnh, lưu vào `Pictures/CameraLab` (MediaStore) | `startCamera()`, `buildOutputOptions()`, `takePhoto()` |
| Đổi camera trước/sau, bật đèn flash | `btnSwitch`, `btnTorch` trong `setupListeners()` |
| Màn hình Sensor: x, y, z và độ sáng (`TYPE_LIGHT`) | `SensorActivity` |
| "Lắc để chụp" có debounce 1 giây + rung phản hồi | `detectShake()`, `onShake()` |

### Nâng cao
- La bàn bằng `TYPE_ROTATION_VECTOR`: `CompassActivity` + `HeadingTracker` (lọc mượt trên vòng tròn để kim không giật khi qua 359° → 0°).

## Xử lý vòng đời & quyền
- Camera gắn vào Lifecycle bằng `bindToLifecycle` (tự mở/đóng).
- Sensor: `registerListener` ở `onResume`, `unregisterListener` ở `onPause`.
- Luôn kiểm tra `getDefaultSensor()` có `null` hay không.
- `image.close()` sau mỗi frame; `cameraExecutor` được `shutdown()` ở `onDestroy`.
- Kiểm tra lại quyền CAMERA trước mỗi lần chụp; Android 7–9 xin thêm `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=28`).
- Bị từ chối: vô hiệu hoá nút camera, không thoát app, có nút "Mở Cài đặt".

## Chạy thử
1. Android Studio bản mới → **Open** thư mục dự án → chờ Gradle sync.
2. Cắm máy Android thật (bật USB debugging) → **Run**.
3. Emulator: Edit AVD → Camera Back = `VirtualScene`; dùng *Extended controls › Virtual sensors* để lắc/xoay máy.

Yêu cầu: minSdk 24, compileSdk 36, CameraX 1.7.0.

## Cấu trúc
```
app/src/main/java/vn/edu/example/cameralab/
├── MainActivity.java       # CameraX + lắc để chụp
├── SensorActivity.java     # x, y, z, lọc trọng lực, g-force, ánh sáng
├── CompassActivity.java    # la bàn ROTATION_VECTOR
└── HeadingTracker.java     # tính & làm mượt azimuth
```
