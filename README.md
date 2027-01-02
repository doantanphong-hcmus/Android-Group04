# Tàng Kinh Các (Android)

## Chạy ứng dụng

1. Chạy server theo hướng dẫn trong repo [Tang-Kinh-Cac-Server](https://github.com/doantanphong-hcmus/Tang-Kinh-Cac-Server).
2. Mở project bằng Android Studio và chạy trên máy ảo có **Google Play**.
   Mặc định ứng dụng gọi `http://10.0.2.2:8000/api/v1/`, tức server trên chính máy tính đang chạy máy ảo.
3. Nếu server ở nơi khác, build với địa chỉ HTTPS của nó:

   ```bash
   ./gradlew assembleDebug -PTANG_KINH_CAC_API_BASE_URL=https://dia-chi-server/api/v1/
   ```

Nếu Android Studio báo khác chữ ký với bản đã cài, hãy gỡ bản cũ rồi cài lại. Ghi chú và bài viết chỉ lưu trên máy sẽ mất.

## Đăng nhập bằng Google và Facebook

Phía Android không cần cấu hình thêm: các ID công khai nằm trong `gradle.properties`, và mọi máy dùng chung
khóa ký `app/debug.keystore` đã đăng ký với Google và Facebook. Không tạo lại khóa này.

Server cần ba biến trong `.env`. Không đưa `FACEBOOK_APP_SECRET` vào repo này.

| Biến | Giá trị |
|---|---|
| `GOOGLE_CLIENT_ID` | Giống `TANG_KINH_CAC_GOOGLE_WEB_CLIENT_ID` |
| `FACEBOOK_APP_ID` | Giống `TANG_KINH_CAC_FACEBOOK_APP_ID` |
| `FACEBOOK_APP_SECRET` | Nhận riêng từ nhóm |

- **Google:** máy ảo phải đăng nhập sẵn một tài khoản Google trong Cài đặt.
- **Facebook:** ứng dụng đang ở chế độ Development, nên chỉ tài khoản được mời làm Tester và đã chấp nhận mới đăng nhập được.
