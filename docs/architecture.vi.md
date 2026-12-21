# Từ phiên SMTP đến hộp thư POP3

[English](architecture.md) · **Tiếng Việt**

Hãy theo dõi một thư từ An gửi cho Bình. SMTP nhận thư, `Mailboxes` chọn nơi lưu, POP3 liệt kê thư để Bình tải về. JavaFX hiển thị các sự kiện phát sinh. PR #6 thay đổi cách bốn thành phần phối hợp và thời điểm thư xuất hiện.

## 1. Ai chọn kho thư?

**Trước.** Handler SMTP và POP3 tự tìm server qua `MailServer.getInstance()`. Khi đọc constructor, ta khó biết handler sẽ dùng thư mục nào. Test phải thay biến dùng chung của cả JVM.

**Sau.** `MailServer` truyền cùng một `Mailboxes` và hàm nhận sự kiện cho hai handler khi khởi động. Đây là cách truyền phụ thuộc qua constructor. Nếu tạo handler trực tiếp trong mã Java, bạn cũng cần truyền hai đối số này.

Ví dụ, server A dùng thư mục `a/` và server B dùng `b/`. Dù cả hai cùng có người dùng Bình, POP3 của B chỉ tra cứu `b/`. Hai server vẫn sẽ thấy cùng dữ liệu nếu được cấu hình trỏ vào cùng thư mục.

## 2. Ai quyết định người nhận?

**Trước.** Kho thư phải gọi ngược về server toàn cục để đọc `redirectToSender`. Một test đổi cấu hình có thể ảnh hưởng test tiếp theo.

**Sau.** `Mailboxes` giữ cờ `volatile`. Getter và setter của `MailServer` chuyển yêu cầu đến kho của mình. Đổi cờ từ GUI sẽ được luồng xử lý SMTP nhìn thấy khi đọc cờ lần sau. Quyết định được lấy khi `addMessage` chọn đích. Đổi cờ sau bước đó không chuyển lại thư đã lưu.

Với hai kho độc lập, A bật chuyển hướng thì An nhận bản gửi của mình. B tắt chuyển hướng thì Bình nhận thư như bình thường.

## 3. Vì sao console không cần gọi JavaFX?

**Trước.** Handler và kho gọi trực tiếp `UIEventBus.post`. Thay cách hiển thị hoặc thu thập sự kiện để kiểm thử đòi hỏi biết chi tiết của UI.

**Sau.** `ServerEvent` là kiểu chung cho sự kiện hộp thư, phiên kết nối và nhật ký phiên. `Consumer<ServerEvent>` là hàm nhận một sự kiện. Trình biên dịch giúp phát hiện khi truyền sai kiểu. Kho chỉ cần phát `MailboxEvent`.

- `new MailServer(directory, events)` kết nối cả kho và handler với cùng hàm nhận. Test có thể đưa sự kiện vào hàng đợi an toàn cho nhiều luồng.
- `new MailServer(mailboxes)` bỏ qua sự kiện phiên và giữ nguyên hàm nhận đã cấu hình cho kho.
- Console bỏ qua thông báo nhưng vẫn tạo đối tượng sự kiện. GUI dùng `UIEventBus::post` để chuyển việc cập nhật sang luồng JavaFX. Launcher và các pane desktop vẫn dùng chung một instance.

Hàm nhận chạy đồng bộ trên luồng gọi, thường là worker của Netty. Tránh thao tác chậm trong hàm này vì sẽ làm chậm xử lý kết nối.

## 4. Hai thư đến cùng mili giây

**Trước.** `SimpleDateFormat` dùng chung không an toàn khi nhiều luồng gọi đồng thời. Nếu chỉ dùng thời gian làm tên, hai thư gửi cho Bình trong cùng mili giây có thể trùng đường dẫn.

**Sau.** `DateTimeFormatter` bất biến tạo phần thời gian. UUID phân biệt các lần gửi, theo mẫu `yyyyMMddHHmmssSSS-<uuid>.msg`. POP3 vẫn đọc file `.msg` cũ. Sắp theo tên giữ được nhóm thời gian nhưng không bảo đảm thứ tự đến trong cùng mili giây.

## 5. Khi nào POP3 nhìn thấy thư?

**Trước.** Sao chép trực tiếp vào `.msg` tạo tên cuối ngay khi bắt đầu ghi. Nếu Bình đăng nhập lúc mới có tiêu đề, `STAT` có thể báo sai kích thước và `RETR` có thể trả thiếu nội dung. UUID chỉ giải quyết trùng tên.

**Sau.** Mỗi bản sao trong hộp thư được công bố bằng một lần đổi tên nguyên tử.

| Thời điểm | Trên đĩa | Phiên POP3 mới với hộp thư ban đầu rỗng |
| --- | --- | --- |
| Đang ghi | `.delivery-….tmp` cùng thư mục đích | `STAT` trả `+OK 0 0`, `LIST` rỗng, `RETR 1` trả `-ERR` |
| Đã đóng luồng ghi | Vẫn là `.tmp` | Vẫn chưa có thư |
| `ATOMIC_MOVE` thành công | Tên cuối `.msg` | Đọc được cả tiêu đề và nội dung |

POP3 lấy danh sách tên khi nhận `USER` hoặc `APOP`. Phiên đã lấy danh sách trước khi đổi tên cần đăng nhập lại để thấy thư mới. GUI cũng chỉ liệt kê file `.msg`. Sự kiện `CREATED` được phát sau khi mọi bản sao đã lưu thành công.

Nếu ghi hoặc đổi tên thất bại, kho cố xóa file tạm và báo lỗi. Nếu hệ thống file không hỗ trợ `ATOMIC_MOVE`, kho không chuyển sang sao chép trực tiếp. Mỗi file có bảo đảm riêng. Nếu bản thứ hai lỗi, bản đầu vẫn có thể tồn tại dù chưa phát sự kiện. Đổi tên cũng không bảo đảm dữ liệu tồn tại sau mất điện. Tiến trình bị dừng đột ngột có thể để lại `.tmp` ẩn với POP3.

## 6. Cách tự kiểm chứng

**Trước.** Test gửi rồi đọc tuần tự bỏ qua khoảng thời gian file đang ghi. **Sau.** Chạy `./mvnw verify` hoặc `.\mvnw.cmd verify` trên Windows với JDK 25 và đọc ba test sau.

| Test | Điều cần quan sát |
| --- | --- |
| `ServerIsolationTest` | Hai server chọn đích khác nhau và chỉ nhận sự kiện của mình. |
| `ConcurrentDeliveryTest` | 16 kết nối SMTP chờ nhau trước dấu chấm kết thúc DATA. Kiểm tra tên riêng biệt, nội dung và số sự kiện. |
| `AtomicDeliveryTest` | Tạm dừng sau tiêu đề, hỏi POP3 thật, cho ghi tiếp rồi đăng nhập lại. Test thứ hai gây lỗi sao chép và kiểm tra không còn file hay sự kiện. |

Lợi ích chính là dễ bảo trì, kiểm thử độc lập và tránh đọc thư dở dang. Ghi đĩa vẫn đồng bộ và có thêm bước đổi tên. Các test kiểm tra tính đúng đắn, chưa đo thông lượng hay độ trễ.

[Read in English](architecture.md)
