# From an SMTP session to a POP3 mailbox

**English** · [Tiếng Việt](architecture.vi.md)

Follow a message from An to Bình. SMTP accepts it, `Mailboxes` selects a destination, POP3 lists it for retrieval and JavaFX displays events. PR #6 changes how these components cooperate and when a reader can see a message.

## 1. Who selects the store?

**Before.** SMTP and POP3 handlers looked up `MailServer.getInstance()`. Their constructors gave no hint about which directory they would use. Tests had to change a JVM-wide variable.

**After.** At startup `MailServer` passes the same `Mailboxes` and event listener to both handlers. This is constructor injection. Java callers constructing handlers directly must supply both arguments too.

Suppose server A uses `a/` and server B uses `b/`. Even if both have a user named Bình, B's POP3 handler only looks in `b/`. Servers configured with the same directory will still share files.

## 2. Who chooses the recipient?

**Before.** Storage called back into the global server to read `redirectToSender`. A change in one test could affect another.

**After.** `Mailboxes` owns a `volatile` flag. The getter and setter on `MailServer` delegate to its store. A change from the GUI becomes visible to the SMTP worker on its next read. `addMessage` makes the routing decision when selecting destinations. Later changes do not move stored mail.

With independent stores, A can redirect the message back to An while B delivers it to Bình as addressed.

## 3. Why can the console ignore JavaFX?

**Before.** Handlers and storage called `UIEventBus.post` directly. Changing the presentation or recording notifications in a test required knowledge of UI internals.

**After.** `ServerEvent` is the common type for mailbox, session and session log events. A `Consumer<ServerEvent>` is a function that receives one event. The compiler checks the type of each notification. Storage only needs to emit `MailboxEvent`.

- `new MailServer(directory, events)` connects storage and handlers to one listener. A test can collect events in a thread-safe queue.
- `new MailServer(mailboxes)` ignores session notifications and preserves the store's own listener.
- The console discards notifications but still creates event objects. The GUI uses `UIEventBus::post` to dispatch updates to the JavaFX thread. The desktop launcher and panes still share one instance.

Listeners run synchronously on the calling thread, typically a Netty worker. Slow listener operations can delay network processing.

## 4. Two deliveries in one millisecond

**Before.** A shared `SimpleDateFormat` was unsafe under concurrent use. Timestamp-only names could give two messages for Bình the same path.

**After.** An immutable `DateTimeFormatter` supplies the timestamp. A UUID distinguishes deliveries using `yyyyMMddHHmmssSSS-<uuid>.msg`. POP3 still reads older `.msg` files. Sorting by name groups messages by timestamp but cannot guarantee arrival order within a millisecond.

## 5. When can POP3 see a message?

**Before.** Copying directly to `.msg` exposed the final name as soon as writing began. If Bình signed in after only the headers had been written, `STAT` could report a partial size and `RETR` could return incomplete content. A UUID alone only addresses naming collisions.

**After.** Each mailbox copy becomes visible through one atomic rename.

| Point in time | On disk | New POP3 session in an initially empty mailbox |
| --- | --- | --- |
| Writing | `.delivery-….tmp` in the destination directory | `STAT` returns `+OK 0 0`, `LIST` is empty, `RETR 1` returns `-ERR` |
| Output closed | Still `.tmp` | No visible mail yet |
| Successful `ATOMIC_MOVE` | Final `.msg` name | Both headers and body are readable |

POP3 takes a snapshot of filenames on `USER` or `APOP`. A session that took its snapshot before publication needs a new login to see the delivery. The GUI also lists only `.msg` files. Storage sends `CREATED` events after all copies succeed.

If writing or renaming fails, the store attempts to delete the temporary file and reports the failure. Filesystems without `ATOMIC_MOVE` support get no direct-copy fallback. Atomicity applies to each file separately. If the second copy fails, the first may remain visible without a notification. An atomic rename does not guarantee durability after power loss. An abrupt process exit may leave a `.tmp` file invisible to POP3.

## 6. How to verify the behavior

**Before.** Sequential send-and-read tests missed the window while a copy was in progress. **After.** Run `./mvnw verify` or `.\mvnw.cmd verify` on Windows with JDK 25 and follow these tests.

| Test | What to look for |
| --- | --- |
| `ServerIsolationTest` | Two servers route independently and receive only their own events. |
| `ConcurrentDeliveryTest` | 16 SMTP connections wait at a barrier before the final DATA dot. Assertions check distinct filenames, contents and event counts. |
| `AtomicDeliveryTest` | Pause after the headers, query a real POP3 server, resume and sign in again. A second test forces a copy failure and checks for leftover files and notifications. |

The main benefits are maintainability, test isolation and complete reads. Disk I/O remains synchronous and each copy adds a rename. These tests check correctness and provide no throughput or latency measurements.

[Đọc bằng tiếng Việt](architecture.vi.md)
