# Password Manager cho Android

Đây là ứng dụng quản lý mật khẩu mình viết bằng Kotlin cho học phần **IT3931 – Đồ án 2**. Mình có thể lưu tài khoản trên máy, tạo mật khẩu ngẫu nhiên và dùng Android Autofill để đăng nhập ở ứng dụng khác. Khi người dùng chạm vào ô đăng nhập, Android sẽ hỏi Password Manager xem có tài khoản nào phù hợp để gợi ý hay không.

Mình viết thêm một màn hình đăng nhập nhỏ để bạn có thể thử trọn luồng này trên máy ảo mà không cần tài khoản của một dịch vụ bên ngoài.

**[Tải APK](https://github.com/hquan187-soict/Password_Manager_App/releases/latest)** · [Video demo (13 giây)](https://github.com/hquan187-soict/Password_Manager_App/releases/download/v1.0.0/Autofill.mp4) · [Thử Autofill](#thử-autofill) · [Chạy từ mã nguồn](#chạy-từ-mã-nguồn)

| Kho mật khẩu | Tạo mật khẩu | Kiểm tra độ mạnh và rò rỉ |
| :---: | :---: | :---: |
| <img src="docs/images/vault.png" width="245" alt="Danh sách tài khoản được gắn nhãn và ghim"> | <img src="docs/images/generator.png" width="245" alt="Tùy chỉnh chiều dài và nhóm ký tự của mật khẩu"> | <img src="docs/images/entry.png" width="245" alt="Kết quả kiểm tra mật khẩu mẫu khi chỉnh sửa tài khoản"> |

*Mình chụp các màn hình trên máy ảo Pixel 6 chạy Android 14 với dữ liệu mẫu.*

## Dùng thử lần đầu

1. Cài `PasswordManager-1.0.apk` trên điện thoại hoặc máy ảo chạy Android 8.0 trở lên. Nếu chỉ muốn xem kho mật khẩu, bạn chỉ cần APK này.
2. Chọn **Đăng ký**. Mật khẩu chính cần ít nhất 8 ký tự, có chữ hoa, chữ thường và số. Chọn câu hỏi và nhập câu trả lời để khôi phục tài khoản.
3. **Tài khoản đầu tiên là quản trị viên** nên bạn sẽ thấy màn hình Quản trị. Vào **Cài đặt → Đăng xuất**, rồi đăng ký thêm một tài khoản với tên khác. Tài khoản thứ hai có **Kho mật khẩu** và dùng được Autofill.
4. Trong kho, nhấn **+** để thêm tài khoản. Bạn có thể tự nhập hoặc chọn **Tạo mật khẩu**, điều chỉnh độ dài và các nhóm ký tự rồi lưu. Bạn có thể tìm lại mục đã lưu theo tên hoặc tên đăng nhập.

> Đây là bản đồ án để chạy thử. Mình khuyên bạn dùng dữ liệu giả, nhất là khi bật dịch vụ tự động điền trên thiết bị.

## Thử Autofill

1. Cài thêm `TestLoginApp-1.0.apk` từ cùng bản phát hành.
2. Mở cài đặt Android, tìm **Dịch vụ tự động điền** (Autofill service) và chọn **Password Manager**. Tên mục có thể khác giữa các dòng máy.
3. Trong kho mật khẩu, tạo một mục với tên `TestLoginApp`, tên đăng nhập `demo@example.com` và một mật khẩu thử. Mở **Cấu hình Autofill**, chọn **TestLoginApp** trong danh sách ứng dụng hoặc nhập `com.example.testloginapp` vào ô package name. Lưu lại.
4. Mở **TestLoginApp**, chạm vào ô **Username** và chọn tài khoản được gợi ý. Nếu kho đang khóa, hãy xác thực khi được hỏi. Cả hai ô sẽ được điền. Nút **LOGIN** chỉ kiểm tra hai ô có dữ liệu, không gửi thông tin đến máy chủ.

| Android gợi ý tài khoản | Sau khi chọn và nhấn LOGIN |
| :---: | :---: |
| <img src="docs/images/suggestion.png" width="230" alt="Gợi ý từ Password Manager bên dưới ô Username"> | <img src="docs/images/filled.png" width="230" alt="TestLoginApp nhận đủ tên đăng nhập và mật khẩu"> |

Sau khi thử xong, bạn có thể chọn lại dịch vụ tự động điền ban đầu trong cài đặt Android.

## Chạy từ mã nguồn

```bash
git clone https://github.com/hquan187-soict/Password_Manager_App.git
cd Password_Manager_App
```

Mở thư mục vừa clone trong Android Studio, cài **Android SDK Platform 36** và đợi Gradle Sync hoàn tất. Dự án dùng Gradle Wrapper, JDK 21 cho Gradle và Java toolchain 17 để biên dịch. Chọn module `app` rồi nhấn **Run**. Chạy thêm `testloginapp` trên cùng thiết bị nếu muốn thử Autofill.

Bạn cũng có thể chạy unit test và tạo hai APK debug từ terminal. Cần đặt `ANDROID_HOME` hoặc cấu hình `sdk.dir` trong `local.properties`.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :testloginapp:assembleDebug
```

Trên Windows, thay `./gradlew` bằng `gradlew.bat`. APK nằm trong `build/outputs/apk/debug/` của từng module. Bản debug và bản phát hành dùng khóa ký khác nhau, nên hãy dùng máy ảo riêng nếu muốn thử cả hai.

## Cấu trúc dự án

Mình dùng Kotlin, giao diện XML với View Binding và Room để lưu dữ liệu trên máy. Phần danh sách mật khẩu dùng ViewModel và Repository để tách thao tác với cơ sở dữ liệu khỏi giao diện.

| Thư mục | Nội dung |
| --- | --- |
| [app](app/src/main/java/com/example/password_manager_app) | `PasswordManagerApp` khởi tạo ứng dụng, `MainActivity` quản lý các tab |
| [ui](app/src/main/java/com/example/password_manager_app/ui) | Đăng nhập, thêm và sửa tài khoản, báo cáo, cài đặt và quản trị |
| [data](app/src/main/java/com/example/password_manager_app/data) | Cơ sở dữ liệu Room, các DAO, Repository và phần gọi API |
| [security](app/src/main/java/com/example/password_manager_app/security) | Mã hóa, khóa phiên, xác thực vân tay và sao lưu |
| [autofill](app/src/main/java/com/example/password_manager_app/autofill) | Nhận diện ô đăng nhập, tìm tài khoản và trả gợi ý cho Android |
| [utils](app/src/main/java/com/example/password_manager_app/utils) | Sinh mật khẩu và đánh giá độ mạnh |
| [testloginapp](testloginapp/src/main) | Ứng dụng đăng nhập mẫu, cài độc lập với app chính |

Nếu muốn đọc phần Autofill, bạn có thể bắt đầu từ [PasswordAutofillService.onFillRequest](app/src/main/java/com/example/password_manager_app/autofill/PasswordAutofillService.kt). Service nhờ [AutofillHelper](app/src/main/java/com/example/password_manager_app/autofill/AutofillHelper.kt) tìm các ô cần điền, sau đó tra trong kho của người dùng hiện tại theo tên gói ứng dụng hoặc tên miền. Gợi ý có thể hiện trên bàn phím hoặc ngay dưới ô nhập, tùy thiết bị và biểu mẫu.

## Dữ liệu được lưu ở đâu?

- Mỗi người dùng thường có một kho trên thiết bị. Ứng dụng mã hóa trường mật khẩu bằng AES-GCM trước khi lưu vào Room. Tên mục, tên đăng nhập, tên miền và ghi chú vẫn được lưu dưới dạng văn bản.
- Khi bạn nhập mật khẩu cho một mục và dừng khoảng nửa giây, ứng dụng gửi 5 ký tự đầu của mã băm SHA-1 đến Pwned Passwords để kiểm tra rò rỉ. Phần còn lại được đối chiếu trên máy. Tính năng này cần Internet.
- Trong **Cài đặt**, bạn có thể đặt thời gian tự khóa, bật mở khóa bằng vân tay trên thiết bị hỗ trợ. Để xuất bản sao lưu có mã hóa, vào **Bảo mật → Sao lưu / Phục hồi**. Ứng dụng không tự đồng bộ kho giữa các thiết bị.

---

**Trương Hoàng Quân** · IT3931 – Project 2 · Học kỳ 2025.2<br>
Giảng viên hướng dẫn · PGS.TS. Ngô Quỳnh Thu
