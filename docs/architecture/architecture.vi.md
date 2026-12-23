# Từ phiên SMTP đến hộp thư POP3

[English](architecture.md) · **Tiếng Việt** · [Lộ trình phát triển máy chủ (tiếng Anh)](../roadmap/server.md)

Hãy theo dõi một thư từ An gửi cho Bình. SMTP nhận thư, `Mailboxes` chọn nơi lưu, POP3 liệt kê thư để Bình tải về. JavaFX hiển thị các sự kiện phát sinh. PR #6 thay đổi cách bốn thành phần phối hợp và thời điểm thư xuất hiện.

## Đọc lần đầu · Theo chân một email

1. An nhấn Gửi. `SMTPHandler` đọc từng lệnh và nội dung thư từ ứng dụng của An.
2. `Mailboxes` lưu thư thành một file `.msg` trong thư mục của Bình. Lúc này Bình có thể đang tắt máy.
3. Khi Bình kiểm tra thư, `POP3Handler` đọc file và trả nội dung cho ứng dụng của Bình.

Cửa sổ JavaFX giúp bạn quan sát ba bước trên. Khi chạy ở chế độ console, server vẫn thực hiện đủ ba bước dù không mở cửa sổ.

### Vì sao SMTPHandler nhận ba tham số?

Đọc `new SMTPHandler(mailboxes, events, this::isRedirectToSender)` theo ba câu hỏi sau.

| Tham số | Câu hỏi | Ví dụ |
| --- | --- | --- |
| `mailboxes` | Lưu thư ở đâu? | Dùng chung kho với POP3 để Bình đọc được thư. |
| `events` | Báo tin bằng cách nào? | Yêu cầu giao diện cập nhật danh sách thư. |
| `this::isRedirectToSender` | Lần này có chuyển thư về An không? | Hỏi lại đúng server mỗi lần lưu. Nếu bật, chỉ An nhận thư. |

Cách truyền những thứ handler cần qua hàm khởi tạo (constructor) gọi là **dependency injection**. Khi viết test, bạn có thể truyền `queue::add` để gom sự kiện vào hàng đợi mà không cần mở giao diện. Nếu muốn biết chuyện gì xảy ra khi hàm này lỗi, hãy đọc mục 3. Mục 4 và 5 dành cho trường hợp nhiều người gửi thư cùng lúc.

## Kiến trúc trước và sau PR #6

Đọc các mũi tên theo chiều gọi hoặc truyền dữ liệu. Trước đây, `MailServer` tạo handler nhưng handler lại hỏi server toàn cục để tìm kho. Kho cũng phải hỏi lại server để chọn người nhận. Vì vậy, chỉ thay một instance trong test có thể thay đổi cách một kết nối đang hoạt động xử lý thư.

```mermaid
flowchart LR
    S[MailServer.INSTANCE] --> SMTP[SMTPHandler]
    S --> POP[POP3Handler]
    SMTP -->|getInstance| S
    POP -->|getInstance| S
    S --> M[Mailboxes]
    M -->|isRedirectToSender| S
    SMTP --> U[UIEventBus]
    POP --> U
    M --> U
    U --> FX[JavaFX]
```

Sau PR, hãy lần theo hai đường riêng. Đường dữ liệu dẫn tới kho thư. Đường thông báo dẫn tới một hàm do nơi khởi tạo chọn. Ba đích ở bên phải là các lựa chọn theo môi trường.

```mermaid
flowchart LR
    B[MailServer.main / test] --> S[MailServer]
    S --> A[SMTPHandler]
    S --> P[POP3Handler]
    A -->|addMessage| M[Mailboxes]
    P -->|getMessages / getMessage| M
    M -->|read / write| F[(.msg files)]
    A -.-> L[EventListeners.isolate]
    P -.-> L
    M -.-> L
    L --> E[Consumer of ServerEvent]
    E -->|Desktop| U[UIEventBus] -->|Platform.runLater| FX[JavaFX thread]
    E -->|Console| N[No-op]
    E -->|Test| Q[ConcurrentLinkedQueue]
```

Mũi tên nét đứt biểu diễn thông báo. Sơ đồ minh họa trường hợp dùng chung hàm nhận sự kiện. Mỗi thành phần tự bọc hàm của mình bằng `EventListeners.isolate`. Chỉ nhánh JavaFX đưa việc cập nhật lên hàng đợi của giao diện.

Các đoạn mã dưới đây rút gọn phần liên quan. Dòng `-` thuộc phiên bản trước PR, dòng `+` thuộc phiên bản hiện tại. Mục cuối liên kết đến mã nguồn đầy đủ.

## 1. Ai chọn kho thư?

**Trước.** Handler SMTP và POP3 tự tìm server qua `MailServer.getInstance()`. Khi đọc constructor, ta khó biết handler sẽ dùng thư mục nào. Test phải thay biến dùng chung của cả JVM.

**Sau.** `MailServer` truyền cùng một `Mailboxes` và hàm nhận sự kiện cho hai handler khi khởi động. Đây là cách truyền phụ thuộc qua constructor. Nếu tạo handler trực tiếp trong mã Java, bạn cũng cần truyền hai đối số này.

Ví dụ, server A dùng thư mục `a/` và server B dùng `b/`. Dù cả hai cùng có người dùng Bình, POP3 của B chỉ tra cứu `b/`. Hai server vẫn sẽ thấy cùng dữ liệu nếu được cấu hình trỏ vào cùng thư mục.

```diff
- new SMTPHandler();
- new POP3Handler();
+ new SMTPHandler(mailboxes, events, this::isRedirectToSender);
+ new POP3Handler(mailboxes, events);

- MailServer.getInstance().getMailboxes().addMessage(state.from, state.to, state.file);
+ mailboxes.addMessage(state.from, state.to, state.file, redirectToSender.getAsBoolean());
```



```java
private final Mailboxes mailboxes;
private final Consumer<ServerEvent> events;
private final BooleanSupplier redirectToSender;

public SMTPHandler(Mailboxes mailboxes, Consumer<ServerEvent> events, BooleanSupplier redirectToSender) {
    this.redirectToSender = redirectToSender;
    this.mailboxes = mailboxes;
    this.events = events;
}
```

`final` giữ nguyên tham chiếu suốt đời handler. Nội dung kho vẫn thay đổi khi nhận thư. Constructor cho biết ngay các phụ thuộc cần truyền, không cần framework DI. Khi sửa cách khởi động console, ta có thể giữ nguyên mã xử lý lệnh SMTP và POP3.

### Vòng đời của server trong test

```diff
- MailServer.INSTANCE = new MailServer(mailboxes);
- MailServer.getInstance().startSMTP(0);
+ server = new MailServer(mailboxes);
+ server.startSMTP(0);
```



```java
var events = new ConcurrentLinkedQueue<ServerEvent>();
var server = new MailServer(new File("data/server-a"), events::add);
try {
    server.startSMTP(0);
    server.startPOP3(0);
    int smtpPort = server.getSmtpPort();
    int pop3Port = server.getPop3Port();
} finally {
    server.shutdown();
}
```

Cổng `0` để hệ điều hành chọn cổng trống. Truyền hai cổng thực vào client cần kiểm thử, chẳng hạn PostalWire. `finally` giải phóng tài nguyên kể cả khi assertion lỗi. `MailServerTest` vẫn dùng trường static trong lớp test nhưng không sửa trạng thái chung của ứng dụng. Console chờ `closeFuture()` và đăng ký `server::shutdown` trên đúng instance. Chỉ nhánh desktop gán `INSTANCE`.

## 2. Ai quyết định người nhận?

**Trước.** Kho thư phải gọi ngược về server toàn cục để đọc `redirectToSender`. Một test đổi cấu hình có thể ảnh hưởng test tiếp theo.

**Sau.** Mỗi `MailServer` giữ một cờ riêng. Nếu đặt cờ trong kho, hai server dùng chung một đối tượng `Mailboxes` sẽ thay đổi cấu hình của nhau. `volatile` giúp các luồng thấy giá trị cập nhật, nhưng không thể tách hai cấu hình dùng chung một biến.

```java
// MailServer
private volatile boolean redirectToSender;

// startSMTP
new SMTPHandler(mailboxes, events, this::isRedirectToSender);

// SMTPHandler
mailboxes.addMessage(state.from, state.to, state.file, redirectToSender.getAsBoolean());
```

`BooleanSupplier` cho phép hỏi server tại thời điểm kết thúc `DATA`. Nếu truyền giá trị boolean khi khởi động, handler sẽ giữ giá trị cũ sau khi người dùng đổi checkbox. Mỗi lần giao chỉ đọc một lần, nên thay đổi tiếp theo không ảnh hưởng các bản sao đang ghi. Constructor SMTP hai tham số và `addMessage` ba tham số mặc định gửi tới người nhận.

Thử cho A và B dùng chung kho. Bật chuyển hướng trên A, thư An gửi qua A quay về An, thư An gửi qua B đến Bình. Đảo hai cờ rồi gửi lại để thấy kết quả đảo chiều. Hai server vẫn dùng chung file và hàm nhận sự kiện tạo thư của kho.

## 3. Vì sao console không cần gọi JavaFX?

**Trước.** Handler và kho gọi trực tiếp `UIEventBus.post`. Thay cách hiển thị hoặc thu thập sự kiện để kiểm thử đòi hỏi biết chi tiết của UI.

**Sau.** `ServerEvent` là kiểu chung cho sự kiện hộp thư, phiên kết nối và nhật ký phiên. `Consumer<ServerEvent>` là hàm nhận một sự kiện. Trình biên dịch giúp phát hiện khi truyền sai kiểu. Kho chỉ cần phát `MailboxEvent`.

- `new MailServer(directory, events)` kết nối cả kho và handler với cùng hàm nhận. Test có thể đưa sự kiện vào hàng đợi an toàn cho nhiều luồng.
- `new MailServer(mailboxes, events)` chuyển sự kiện phiên, log và thông báo xóa qua POP3 đến `events`. Kho giữ hàm nhận `CREATED` riêng. Truyền cùng listener cho cả kho và server nếu muốn thu tất cả sự kiện.
- `new MailServer(mailboxes)` bỏ qua thông báo từ handler và giữ nguyên hàm nhận đã cấu hình cho kho.
- Console bỏ qua thông báo nhưng vẫn tạo đối tượng sự kiện. GUI dùng `UIEventBus::post` để chuyển việc cập nhật sang luồng JavaFX. Launcher và các pane desktop vẫn dùng chung một instance.

### Giao diện chậm thì thư có đến trễ không?

**Callback** là hàm bạn đưa cho server để gọi khi có sự kiện. Lệnh `events.accept(event)` gọi hàm đó ngay trên luồng hiện tại, thường là luồng Netty đang xử lý kết nối. `void` nghĩa là hàm không trả về giá trị. Luồng Netty vẫn phải chờ hàm chạy xong.

Khi bật giao diện, [UIEventBus.post](../../src/main/java/io/github/tlavu2004/testmailserver/ui/event/UIEventBus.java) gọi `Platform.runLater`. Netty chỉ chờ đến khi yêu cầu cập nhật được đưa vào hàng đợi. JavaFX tự chạy `BUS.post(event)` trên luồng riêng. Nếu cửa sổ cập nhật chậm, các yêu cầu có thể tích tụ trong hàng đợi.

### Nếu callback báo lỗi thì sao?

Hãy thử đọc ví dụ rút gọn từ `ServerIsolationTest.listenerFailuresDoNotInterruptDeliveryOrRetrieval`. Mỗi lần nhận thông báo, hàm này đều cố tình báo lỗi.

```java
var server = new MailServer(directory, event -> {
    throw new IllegalStateException("Simulated listener failure");
});
```

Test gửi thư qua SMTP rồi đọc lại đúng nội dung qua POP3. Test cũng kiểm tra cả ba thành phần đều đã gọi hàm báo tin.

**Khi viết callback, hãy nhớ ba điều sau.**

- Trả quyền xử lý cho Netty sớm. Nhiều kết nối có thể gọi hàm cùng lúc. Nếu cần gom sự kiện, hãy dùng hàng đợi an toàn cho nhiều luồng như `ConcurrentLinkedQueue`. Tránh truy vấn chậm ngay trong hàm.
- Cả hai handler và `Mailboxes` đều dùng [EventListeners.isolate](../../src/main/java/io/github/tlavu2004/testmailserver/event/core/EventListeners.java). Nếu callback ném `RuntimeException` ngay khi chạy, server ghi cảnh báo, bỏ qua lần thông báo lỗi và tiếp tục xử lý thư. Sự kiện tiếp theo vẫn được báo như thường.
- Chỉ lời gọi callback được bảo vệ. Cách xử lý lỗi ghi file vẫn giữ nguyên. Hàm này không bắt `Error` của Java hay lỗi phát sinh sau đó trên luồng JavaFX.

### Kiểm tra kiểu ngay khi biên dịch

```mermaid
classDiagram
    class ServerEvent {
        <<interface>>
    }
    ServerEvent <|.. MailboxEvent
    ServerEvent <|.. SessionEvent
    ServerEvent <|.. SessionLogEvent
    SessionEvent <|-- SMTPSessionEvent
    SessionEvent <|-- POP3SessionEvent
    SessionLogEvent <|-- SMTPSessionLogEvent
    SessionLogEvent <|-- POP3SessionLogEvent
```

Đường nét đứt biểu diễn `implements`, nét liền biểu diễn `extends`. `ServerEvent` là marker interface rỗng. Record `MailboxEvent` và hai lớp trừu tượng cùng triển khai interface này. Sự kiện phiên báo mở hoặc đóng kết nối. Nhật ký phiên lưu chiều và nội dung trao đổi.

```java
Consumer<ServerEvent> events = queue::add;
events.accept(new MailboxEvent("reader", "a.msg", MailboxEventType.CREATED));
// events.accept("Hello");  // String does not implement ServerEvent
```

Thử bỏ dấu chú thích ở dòng cuối để thấy lỗi biên dịch. `Consumer<? super MailboxEvent>` trong kho chấp nhận cả hàm nhận `MailboxEvent` lẫn hàm nhận `ServerEvent` vì cả hai đều xử lý được thư. Chiều ngược lại không an toàn vì hàm chỉ nhận sự kiện hộp thư không hiểu nhật ký SMTP.

## 4. Hai thư đến cùng mili giây

**Trước.** `SimpleDateFormat` dùng chung không an toàn khi nhiều luồng gọi đồng thời. Nếu chỉ dùng thời gian làm tên, hai thư gửi cho Bình trong cùng mili giây có thể trùng đường dẫn.

**Sau.** `DateTimeFormatter` bất biến tạo phần thời gian. UUID phân biệt các lần gửi, theo mẫu `yyyyMMddHHmmssSSS-<uuid>.msg`. POP3 vẫn đọc file `.msg` cũ. Sắp theo tên giữ được nhóm thời gian nhưng không bảo đảm thứ tự đến trong cùng mili giây.

```diff
- private static final SimpleDateFormat SDF = new SimpleDateFormat("yyyyMMddHHmmssSSS");
- final String fileName = SDF.format(new Date()) + ".msg";
+ private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
+ final String fileName = TIMESTAMP.format(LocalDateTime.now()) + "-" + UUID.randomUUID() + ".msg";
```

Có hai bài toán độc lập. `static final` chỉ giữ một tham chiếu cố định. `SimpleDateFormat` vẫn thay đổi trạng thái bên trong khi format. `DateTimeFormatter` có thể dùng chung giữa các worker mà không cần khóa. Ngay cả khi mọi lần format đều chính xác, đồng hồ vẫn có thể trả cùng mili giây. UUID xử lý trường hợp thứ hai.

```text
A  20261221170402123.msg  →  20261221170402123-550e8400-….msg
B  20261221170402123.msg  →  20261221170402123-83ac4412-….msg
```

Ví dụ rút gọn UUID. `addMessage` tạo tên một lần cho mỗi lần gửi. Các bản sao tới nhiều người nhận có thể dùng cùng tên vì nằm ở các thư mục khác nhau.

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

### Hai file tạm có nhiệm vụ gì?

SMTP ghi dữ liệu từ mạng vào `state.file` đến khi gặp dòng chỉ chứa dấu chấm. `state.close()` đóng file nguồn. Dù nguồn đã hoàn chỉnh, việc sao chép tới từng hộp thư vẫn cần thời gian. Vì thế mỗi đích có thêm một file tạm riêng.

```diff
- FileUtils.copyFile(source, dest);
+ Path pending = Files.createTempFile(directory, ".delivery-", ".tmp");
+ copyContents(source.toPath(), pending);
+ if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
+     throw new FileAlreadyExistsException(target.toString());
+ }
+ Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE);
```

```mermaid
sequenceDiagram
    participant S as SMTPHandler
    participant M as Mailboxes
    participant D as Disk
    participant P as POP3Handler
    S->>S: state.close()
    S->>M: addMessage
    M->>D: .tmp
    P->>M: USER / getMessages
    M-->>P: []
    M->>D: close + ATOMIC_MOVE
    P->>M: USER / getMessages
    M-->>P: [message.msg]
    M-->>S: paths
    S->>S: 250
```

Sơ đồ minh họa một thứ tự có thể xảy ra. POP3 có thể thấy thư sau rename, ngay cả trước phản hồi SMTP `250`. `copyContents` dùng try-with-resources để đóng luồng trước rename. Khi gặp lỗi, `deleteIfExists` dọn file tạm. Nếu việc dọn cũng gây `IOException`, `addSuppressed` giữ lỗi phụ cùng lỗi ban đầu.

**Giới hạn chống ghi đè.** Kiểm tra `exists` và đổi tên là hai thao tác. Một tiến trình khác vẫn có thể tạo đích giữa hai bước. Khi đích đã tồn tại, kết quả của `ATOMIC_MOVE` tùy hệ thống file. UUID giảm mạnh xác suất trùng tên. Không nên dựa vào đoạn mã này để bảo đảm tuyệt đối không ghi đè khi có nhiều chương trình cùng ghi một tên.

**Chiều xóa thư.** `DELE` đánh dấu trong phiên. `QUIT` mới thử xóa file và handler chỉ phát `DELETED` khi xóa thành công. PR thay đường phát sự kiện, giữ nguyên thời điểm xóa.

## 6. Cách tự kiểm chứng

**Trước.** Test gửi rồi đọc tuần tự bỏ qua khoảng thời gian file đang ghi. **Sau.** Chạy `./mvnw verify` hoặc `.\mvnw.cmd verify` trên Windows với JDK 25 và đọc ba test sau.

| Test | Điều cần quan sát |
| --- | --- |
| `ServerIsolationTest` | Kiểm tra listener riêng và đảo cấu hình giữa hai server SMTP đang chạy trên cùng kho. |
| `ConcurrentDeliveryTest` | 16 kết nối SMTP chờ nhau trước dấu chấm kết thúc DATA. Kiểm tra tên riêng biệt, nội dung và số sự kiện. |
| `AtomicDeliveryTest` | Tạm dừng sau tiêu đề, hỏi POP3 thật, cho ghi tiếp rồi đăng nhập lại. Test thứ hai gây lỗi sao chép và kiểm tra không còn file hay sự kiện. |

Lợi ích chính là dễ bảo trì, kiểm thử độc lập và tránh đọc thư dở dang. Ghi đĩa vẫn đồng bộ và có thêm bước đổi tên. Các test kiểm tra tính đúng đắn, chưa đo thông lượng hay độ trễ.

### Đọc kết quả kiểm thử

```mermaid
flowchart LR
    A[16 SMTP clients] --> B[DATA]
    B --> C[CyclicBarrier]
    C --> D[16 final dots]
    D --> E[1 mailbox]
    E --> F[16 filenames]
    E --> G[16 CREATED events]
    E --> H[16 bodies]
```

Các virtual thread nằm ở phía client của test. `CyclicBarrier` chờ đủ 16 client rồi mới cho gửi dấu chấm. Điều này tăng khả năng các lần lưu chồng lấn nhưng không ép đồng hồ trả cùng timestamp. Test so sánh tập tên trong sự kiện với tập tên trên đĩa và so khớp nội dung. Chỉ đếm file sẽ bỏ sót trường hợp hai file chứa cùng một thư.

`AtomicDeliveryTest` thay riêng `copyContents` để điều khiển tiến độ ghi. Hai `CountDownLatch` báo đã ghi xong tiêu đề và cho phép ghi tiếp. Nhờ vậy test không phải đoán thời điểm bằng `sleep`. POP3 dùng socket thật, phía gửi gọi trực tiếp kho. Test lỗi mô phỏng ghi thất bại, chưa mô phỏng hệ thống file từ chối rename.

Kết quả đã ghi nhận trên Windows với JDK 25 và JavaFX 25 cho PR #6.

| Kiểm tra | Kết quả |
| --- | --- |
| Maven `test` | Đạt 11/11 test JUnit, gồm cả trường hợp callback liên tục báo lỗi |
| Maven `verify` | Chạy thêm `PackagedProtocolIT` bằng Java trên JAR console. Kiểm tra lệnh SMTP và POP3 viết hoa thường xen kẽ, tên hộp thư, tiêu đề và nội dung thư. |
| JavaFX chạy cục bộ | Gửi nhận, log phiên, cập nhật hộp thư và dừng cả hai dịch vụ đều đạt |
| Lần thử riêng với 32 client | Một hộp thư, 11 timestamp, 32 UIDL khác nhau, 32/32 nội dung đúng |

Hai lần thử cuối chạy riêng ngoài Maven. 32 thư chỉ có 11 timestamp cho thấy vì sao thời gian không đủ làm định danh. Kết quả một lần chạy không dự báo tải tối đa, CPU, bộ nhớ hoặc độ trễ. CLI giữ nguyên tham số. Mã Java trực tiếp tạo handler hoặc truyền `Object` vào `UIEventBus.post` cần cập nhật.

## 7. Thứ tự đọc mã và câu hỏi tự kiểm tra

1. [ServerEvent.java](../../src/main/java/io/github/tlavu2004/testmailserver/event/core/ServerEvent.java), [SessionEvent.java](../../src/main/java/io/github/tlavu2004/testmailserver/event/session/SessionEvent.java), [SessionLogEvent.java](../../src/main/java/io/github/tlavu2004/testmailserver/event/session/SessionLogEvent.java), [MailboxEvent.java](../../src/main/java/io/github/tlavu2004/testmailserver/event/mailbox/MailboxEvent.java) — Kiểu nào được phép gửi vào listener?
2. [Mailboxes.java](../../src/main/java/io/github/tlavu2004/testmailserver/storage/Mailboxes.java) — Tìm thời điểm chọn đích, tạo tên, đổi tên và phát sự kiện. Điều gì xảy ra nếu bản sao thứ hai lỗi?
3. [MailServer.java](../../src/main/java/io/github/tlavu2004/testmailserver/MailServer.java) — So sánh ba constructor công khai. Constructor nào chuyển sự kiện từ cả handler và kho?
4. [SMTPHandler.java](../../src/main/java/io/github/tlavu2004/testmailserver/protocol/smtp/SMTPHandler.java), [POP3Handler.java](../../src/main/java/io/github/tlavu2004/testmailserver/protocol/pop3/POP3Handler.java) — Lần theo dấu chấm cuối DATA, rồi USER, RETR, DELE và QUIT.
5. [UIEventBus.java](../../src/main/java/io/github/tlavu2004/testmailserver/ui/event/UIEventBus.java) — Tìm chỗ chuyển luồng trước khi cập nhật GUI.
6. [MailServerTest.java](../../src/test/java/io/github/tlavu2004/testmailserver/server/MailServerTest.java), [ServerIsolationTest.java](../../src/test/java/io/github/tlavu2004/testmailserver/server/ServerIsolationTest.java) — Phân biệt vòng đời kết nối và cấu hình riêng của từng server.
7. [ConcurrentDeliveryTest.java](../../src/test/java/io/github/tlavu2004/testmailserver/server/ConcurrentDeliveryTest.java), [AtomicDeliveryTest.java](../../src/test/java/io/github/tlavu2004/testmailserver/storage/AtomicDeliveryTest.java) — Test nào kiểm tra nhiều người ghi và test nào kiểm tra người đọc trong lúc ghi?

[Read in English](architecture.md)
