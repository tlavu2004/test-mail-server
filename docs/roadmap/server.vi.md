# Các hướng cải tiến server

[English](server.md) · **Tiếng Việt** · [Kiến trúc hiện tại](../architecture/architecture.vi.md)

Đây là các đề xuất cho server kiểm thử cục bộ, chưa có lịch triển khai. Mỗi mục nêu khi nào cần làm, cách làm và cách kiểm tra. Nếu thường gửi cho nhiều người, hãy ưu tiên mục 1.

## 1. Chỉ một số người nhận được thư · Ưu tiên trung bình

**Khi nào cần làm?** An gửi cho Bình và Chi. Nếu lần ghi thứ hai bị lỗi, Bình có thể đã thấy thư. Việc đổi tên file nguyên tử chỉ đảm bảo từng bản sao được ghi trọn vẹn. Nếu An gửi lại, Bình có thể nhận hai lần.

**Cách làm.** Ghi xong tất cả bản tạm rồi mới công bố từng file. Nếu ghi tạm lỗi, dọn các bản tạm. Nếu công bố lỗi giữa chừng, ghi nhận file nào đã xuất hiện. Quy định trước phản hồi SMTP và cách gửi lại. Chỉ phát CREATED cho file đã công bố. Đổi tên từng file riêng lẻ không thể đảm bảo mọi thư mục cùng cập nhật một lúc.

**Kiểm tra.** Tạo hai test riêng, một lần làm lỗi bước ghi thứ hai, một lần làm lỗi bước đổi tên thứ hai. Đối chiếu thư qua POP3, sự kiện và phản hồi SMTP. Gửi lại để kiểm tra trường hợp trùng thư theo quy ước đã chọn.

## 2. Đọc ghi file làm chậm luồng Netty · Ưu tiên trung bình

**Khi nào cần làm?** Một luồng Netty có thể phục vụ nhiều kết nối. Hãy đo xem việc lưu file đính kèm lớn có làm client khác trên cùng luồng phải chờ không.

**Cách làm.** Chuyển thao tác lưu trữ chậm sang nhóm luồng riêng có giới hạn. Giữ thứ tự lệnh trong từng phiên, trả phản hồi trên luồng xử lý kết nối và chỉ gửi SMTP 250 khi lưu thành công. Giới hạn hàng đợi và dọn tài nguyên khi mất kết nối.

**Kiểm tra.** Tạm dừng một lần ghi. Client thứ hai vẫn phải nhận được lời chào. Cho ghi tiếp và kiểm tra thứ tự phản hồi. Thử thêm lúc hàng đợi đầy và lúc tắt server.

## 3. Tách interface cho kho thư · Ưu tiên thấp

**Khi nào cần làm?** Khi cần thêm cách lưu thư khác hoặc phải chuẩn bị quá nhiều file để test giao thức.

**Cách làm.** Tạo interface nhỏ cho thao tác lưu, liệt kê, đọc và xóa thư. Quy định mã thư ổn định, kích thước theo byte và bên chịu trách nhiệm đóng luồng dữ liệu. Để lớp lưu file quản lý đường dẫn. Truyền kho thư vào cả hai handler.

**Kiểm tra.** Chạy cùng bộ test gửi, lấy mã UIDL, đọc và xóa thư trên kho file và kho giả lập trong RAM. Đảm bảo vẫn đọc được file .msg cũ.

## 4. Bỏ tham chiếu server toàn cục trong JavaFX · Ưu tiên thấp

**Khi nào cần làm?** Khi muốn test từng phần giao diện độc lập hoặc mở hai cửa sổ quản lý hai server. Các handler đã nhận trực tiếp những thành phần cần dùng.

**Cách làm.** Truyền server hoặc lớp điều khiển nhỏ cho từng phần giao diện lúc khởi động. Thay các lời gọi MailServer.getInstance(), giới hạn sự kiện theo cửa sổ và hủy đăng ký khi đóng.

**Kiểm tra.** Đổi cấu hình chuyển hướng và dừng SMTP ở cửa sổ A. Kiểm tra cấu hình, kết nối và danh sách sự kiện của B vẫn độc lập.

## 5. Giới hạn số cập nhật JavaFX đang chờ · Ưu tiên thấp khi ít tải

**Khi nào cần làm?** Platform.runLater cho phép Netty tiếp tục chạy, nhưng nếu nhật ký phiên đến quá nhanh thì giao diện có thể hiển thị chậm hơn thực tế.

**Cách làm.** Gom sự kiện ở lớp giao tiếp với JavaFX. Mỗi lần chỉ lên lịch một đợt cập nhật, gộp yêu cầu làm mới hộp thư và giới hạn số dòng nhật ký. Đếm số dòng bị bỏ qua. Khi quá tải, đọc lại kho thư để hiển thị đúng danh sách.

**Kiểm tra.** Làm chậm giao diện rồi phát nhiều sự kiện liên tiếp. Kiểm tra số việc chờ không vượt giới hạn, kết nối mail vẫn phản hồi và danh sách thư cuối cùng khớp với kho.

## 6. Xác thực và TLS · Bắt buộc trước khi cân nhắc mở ra Internet

**Khi nào cần làm?** Server đang lắng nghe trên mọi giao diện mạng. Sau khi chọn hộp thư, POP3 chấp nhận PASS mà chưa kiểm tra mật khẩu. Hiện chỉ nên dùng mạng kiểm thử riêng với thư giả lập.

**Cách làm.** Mặc định chỉ nhận kết nối từ cùng máy, yêu cầu cấu hình rõ khi mở ra mạng. Dùng thư viện TLS và xác thực có sẵn, giới hạn tài khoản trong hộp thư được phép và tránh ghi thông tin đăng nhập vào log. Cập nhật client tương ứng. Đánh giá riêng quyền truy cập và rủi ro vận hành trước khi triển khai công khai.

**Kiểm tra.** Thử phiên mã hóa hợp lệ. Xác nhận server từ chối sai mật khẩu, đọc hộp thư trái quyền và đăng nhập qua kết nối chưa mã hóa. Kiểm tra client xác minh chứng chỉ và nhật ký không chứa dữ liệu nhạy cảm.
