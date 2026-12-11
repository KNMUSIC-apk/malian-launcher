# malian launcher

Launcher Minecraft cho Android, viết từ đầu bằng Kotlin và Jetpack Compose.

## Đang có (v0.1.0)

- Tải danh sách phiên bản Minecraft từ máy chủ chính thức (có lọc bản thử nghiệm).
- Cài phiên bản: tải client, thư viện và tài nguyên, kiểm tra SHA-1, tải song song, hiện tiến trình. Thử lại khi lỗi mạng.
- Gỡ phiên bản đã cài (không gỡ khi còn instance đang dùng).
- Tạo, đổi tên, xóa instance. Dữ liệu lưu bền sau khi tắt app.
- Cài đặt: bật/tắt hiện bản thử nghiệm.

## Chưa có

- **Chơi (khởi chạy game).** Cần một JVM nhúng và cầu nối đồ họa. Đây là phần lớn nhất và chưa làm, nên app không có nút chơi.
- Đăng nhập tài khoản và mod loader (Fabric, Forge, NeoForge, Quilt).

## Cấu trúc

- `core/`: thuần Kotlin/JVM, không phụ thuộc Android. Chứa API phiên bản, bộ cài, quy tắc tải thư viện, kho dữ liệu. Có unit test.
- `app/`: giao diện Compose và ViewModel.

## Build

CI (GitHub Actions) chạy unit test của `core` rồi build APK debug. Artifact `malian-launcher-debug` là file APK.

```
gradle :core:test
gradle :app:assembleDebug
```

Cần JDK 17 và Android SDK (API 35).
