# malian launcher

Launcher Minecraft cho Android, viết từ đầu bằng Kotlin và Jetpack Compose.

## Đang có (v0.1.0)

- **Phiên bản:** tải danh sách từ máy chủ chính thức (có lọc bản thử nghiệm). Cài tải client, thư viện, tài nguyên và giải nén natives, kiểm tra SHA-1, tải song song, thử lại khi lỗi mạng. Gỡ được phiên bản không còn instance hay loader đang dùng.
- **Mod loader:** cài Fabric và Quilt từ profile chính thức, gộp với phiên bản gốc, bản stable mới nhất. Gỡ được.
- **Instance:** tạo, đổi tên, xóa. Dữ liệu lưu bền sau khi tắt app. Xem lệnh khởi chạy (tham số JVM và game đã dựng, không chạy).
- **Tài khoản offline:** tên người chơi và UUID theo cách Minecraft tính.
- **Tài khoản Microsoft:** đăng nhập bằng device code (Xbox Live, XSTS, Minecraft Services), tự làm mới phiên, đăng xuất. Cần Azure Client ID của chính bạn, nhập ở tab Tài khoản. Launcher không có Client ID chung.
- **Cài đặt:** bật/tắt hiện bản thử nghiệm.

## Chưa có

- **Chạy game.** Cần một JVM chạy được trên Android và cầu nối đồ họa (GLFW/OpenGL). Đây là phần khó nhất. Hiện app dựng được lệnh, nhưng chưa có thứ để chạy nó.
- **Ghi chú Microsoft.** Mojang có thể yêu cầu duyệt ứng dụng Azure mới trước khi đăng nhập Minecraft hoạt động. Điều này nằm ngoài tầm kiểm soát của dự án. Chưa kiểm trên tài khoản thật.
- **Forge và NeoForge.** Trình cài của hai loader này phải chạy bằng Java, nên cần JVM trước.

## Cấu trúc

- `core/`: thuần Kotlin/JVM, không phụ thuộc Android. Chứa API phiên bản, bộ cài, gộp metadata, luật tải thư viện, dựng tham số khởi chạy, kho dữ liệu. Có unit test.
- `app/`: giao diện Compose và ViewModel.

## Build

CI (GitHub Actions) chạy unit test của `core` rồi build APK debug. Artifact `malian-launcher-debug` là file APK.

```
gradle :core:test
gradle :app:assembleDebug
```

Cần JDK 17 và Android SDK (API 35).
