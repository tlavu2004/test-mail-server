# From an SMTP session to a POP3 mailbox

**English** · [Tiếng Việt](architecture.vi.md) · [Possible future improvements](../roadmap/server.md)

Follow a message from An to Bình. SMTP accepts it, `Mailboxes` selects a destination, POP3 lists it for retrieval and JavaFX displays events. PR #6 changes how these components cooperate and when a reader can see a message.

## First read · Follow one email

1. An clicks Send. `SMTPHandler` reads the commands and message from An’s client.
2. `Mailboxes` writes a `.msg` file in Bình’s folder. Bình can be offline.
3. When Bình checks mail, `POP3Handler` reads the file and returns the message to Bình’s client.

The desktop window shows what happened. In console mode the server performs all three steps without a window.

### Why pass three arguments to SMTPHandler?

`new SMTPHandler(mailboxes, events, this::isRedirectToSender)` answers three questions.

| Argument | Question | Example |
| --- | --- | --- |
| `mailboxes` | Where do I save the message? | Use the same folder that POP3 reads. |
| `events` | How do I report what happened? | Tell the window to refresh. |
| `this::isRedirectToSender` | Should this delivery go back to An? | Ask this server each time. If true, only An gets the message. |

Passing these choices into the constructor is **dependency injection**. You can pass `queue::add` in a test and collect events without opening a window. Read section 3 for what happens if that function fails. Sections 4 and 5 cover simultaneous deliveries.

## Architecture before and after PR #6

Follow the arrows as calls or data transfers. Previously, `MailServer` created handlers that looked up the global server to find storage. Storage called back into the server to choose recipients. Replacing one instance in a test could therefore affect an active connection.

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

After the change, trace two paths. Message data goes to storage. Notifications go to a function selected at startup. The three destinations on the right are alternatives for different environments.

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

Dotted arrows show notifications. This example uses one shared listener. Each component wraps its own callback with `EventListeners.isolate`. Only the JavaFX branch queues work on the UI thread.

The excerpts below omit unrelated code. Lines marked `-` show the base revision and `+` shows the current implementation. The last section links to the full sources.

## 1. Who selects the store?

**Before.** SMTP and POP3 handlers looked up `MailServer.getInstance()`. Their constructors gave no hint about which directory they would use. Tests had to change a JVM-wide variable.

**After.** At startup `MailServer` passes the same `Mailboxes` and event listener to both handlers. This is constructor injection. Java callers constructing handlers directly must supply both arguments too.

Suppose server A uses `a/` and server B uses `b/`. Even if both have a user named Bình, B's POP3 handler only looks in `b/`. Servers configured with the same directory will still share files.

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

The `final` references stay fixed for the handler’s lifetime. The store itself still changes as mail arrives. The constructor documents the dependencies without a DI framework. Changing console startup can leave SMTP and POP3 command processing untouched.

### Server lifetime in a test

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

Port `0` lets the OS choose an available port. Pass the actual ports to the client under test, such as PostalWire. The `finally` block releases resources even on assertion failure. `MailServerTest` retains a static field scoped to its test class without mutating application-wide state. The console waits on `closeFuture()` and registers `server::shutdown` for its own instance. Only desktop startup assigns `INSTANCE`.

## 2. Who chooses the recipient?

**Before.** Storage called back into the global server to read `redirectToSender`. A change in one test could affect another.

**After.** Each `MailServer` owns a flag. Putting it on the store would couple two servers using the same `Mailboxes` instance. A `volatile` write makes an update visible across threads but cannot isolate two configurations that share one variable.

```java
// MailServer
private volatile boolean redirectToSender;

// startSMTP
new SMTPHandler(mailboxes, events, this::isRedirectToSender);

// SMTPHandler
mailboxes.addMessage(state.from, state.to, state.file, redirectToSender.getAsBoolean());
```

The `BooleanSupplier` reads the server setting at the end of `DATA`. Passing a boolean at startup would freeze the initial checkbox value. Each delivery reads the flag once, so later changes cannot affect copies in progress. The two-argument SMTP constructor and three-argument `addMessage` default to the addressed recipients.

Let A and B share one store. With redirect enabled on A, a message from An through A returns to An while a message through B reaches Bình. Swap the flags and send again to reverse the results. Both servers still share files and the store’s creation listener.

## 3. Why can the console ignore JavaFX?

**Before.** Handlers and storage called `UIEventBus.post` directly. Changing the presentation or recording notifications in a test required knowledge of UI internals.

**After.** `ServerEvent` is the common type for mailbox, session and session log events. A `Consumer<ServerEvent>` is a function that receives one event. The compiler checks the type of each notification. Storage only needs to emit `MailboxEvent`.

- `new MailServer(directory, events)` connects storage and handlers to one listener. A test can collect events in a thread-safe queue.
- `new MailServer(mailboxes, events)` forwards session, log and POP3 deletion events to `events`. The store keeps its own `CREATED` listener. Supply the same listener to both to collect every event.
- `new MailServer(mailboxes)` ignores protocol notifications and preserves the store's own listener.
- The console discards notifications but still creates event objects. The GUI uses `UIEventBus::post` to dispatch updates to the JavaFX thread. The desktop launcher and panes still share one instance.

### Does a slow window delay mail?

A **callback** is a function you supply for the server to call later. `events.accept(event)` calls it immediately on the current thread, usually a Netty worker handling client connections. `void` means the server expects no return value. The worker still waits for the function to finish.

On desktop, [UIEventBus.post](../../src/main/java/io/github/tlavu2004/testmailserver/ui/event/UIEventBus.java) calls `Platform.runLater` when the UI is enabled. The worker waits only for the update to be queued. JavaFX runs `BUS.post(event)` on its own thread. A slow window can accumulate pending updates.

### What if the callback fails?

Try imagining a callback that always fails. This is the idea behind `ServerIsolationTest.listenerFailuresDoNotInterruptDeliveryOrRetrieval`.

```java
var server = new MailServer(directory, event -> {
    throw new IllegalStateException("Simulated listener failure");
});
```

The test sends a message over SMTP and reads the same body over POP3. It checks that all three components tried to report events.

**Rules for writing a callback**

- Return quickly. Several connections may call the function at once. Use a thread-safe collection such as `ConcurrentLinkedQueue` and avoid slow queries.
- [EventListeners.isolate](../../src/main/java/io/github/tlavu2004/testmailserver/event/core/EventListeners.java) wraps the callback in both handlers and in `Mailboxes`. It logs a synchronous `RuntimeException` and lets mail processing continue. The failed notification is skipped. Later events still reach the callback.
- The wrapper covers only the callback. It leaves storage errors and Java `Error` handling unchanged. Exceptions raised later on the JavaFX thread occur outside the wrapper.

### Checking event types at compile time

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

Dashed arrows indicate `implements` and solid arrows indicate `extends`. `ServerEvent` is an empty marker interface implemented by the `MailboxEvent` record and two abstract classes. Session events report open and close transitions. Session log events carry the direction and text of an exchange.

```java
Consumer<ServerEvent> events = queue::add;
events.accept(new MailboxEvent("reader", "a.msg", MailboxEventType.CREATED));
// events.accept("Hello");  // String does not implement ServerEvent
```

Uncomment the last line to trigger a compiler error. Storage accepts `Consumer<? super MailboxEvent>` because both a mailbox listener and a general server listener can consume a mailbox event. The reverse is unsafe because a mailbox-only listener cannot handle SMTP logs.

## 4. Two deliveries in one millisecond

**Before.** A shared `SimpleDateFormat` was unsafe under concurrent use. Timestamp-only names could give two messages for Bình the same path.

**After.** An immutable `DateTimeFormatter` supplies the timestamp. A UUID distinguishes deliveries using `yyyyMMddHHmmssSSS-<uuid>.msg`. POP3 still reads older `.msg` files. Sorting by name groups messages by timestamp but cannot guarantee arrival order within a millisecond.

```diff
- private static final SimpleDateFormat SDF = new SimpleDateFormat("yyyyMMddHHmmssSSS");
- final String fileName = SDF.format(new Date()) + ".msg";
+ private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
+ final String fileName = TIMESTAMP.format(LocalDateTime.now()) + "-" + UUID.randomUUID() + ".msg";
```

There are two independent problems. `static final` fixes the reference. `SimpleDateFormat` still mutates its internal state while formatting. Workers can share `DateTimeFormatter` without locking. Even with perfect formatting the clock can return the same millisecond twice. The UUID addresses this second problem.

```text
A  20261221170402123.msg  →  20261221170402123-550e8400-….msg
B  20261221170402123.msg  →  20261221170402123-83ac4412-….msg
```

UUIDs are abbreviated here. `addMessage` generates one name per delivery. Copies for different recipients can share that name because they live in separate directories.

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

### Why are there two temporary files?

SMTP collects network data in `state.file` until a line containing only a dot arrives. `state.close()` closes the source. Copying a complete source into each mailbox still takes time, so each destination gets its own staging file.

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

The diagram shows one possible interleaving. POP3 may see the message after rename even before the SMTP `250` reply. `copyContents` closes its output via try-with-resources before rename. On failure, `deleteIfExists` attempts cleanup. If cleanup also throws an `IOException`, `addSuppressed` preserves it alongside the original failure.

**Overwrite protection.** The existence check and rename are separate operations. Another process could create the target in between. The outcome of `ATOMIC_MOVE` with an existing target depends on the filesystem. UUIDs make collisions highly unlikely. This code cannot guarantee exclusive creation if several programs write the same name.

**Deletion path.** `DELE` marks a message within the session. `QUIT` attempts deletion and the handler emits `DELETED` only on success. The PR changes notification routing while preserving deletion timing.

## 6. How to verify the behavior

**Before.** Sequential send-and-read tests missed the window while a copy was in progress. **After.** Run `./mvnw verify` or `.\mvnw.cmd verify` on Windows with JDK 25 and follow these tests.

| Test | What to look for |
| --- | --- |
| `ServerIsolationTest` | Verify listener routing and swap redirect settings across two running SMTP servers sharing a store. |
| `ConcurrentDeliveryTest` | 16 SMTP connections wait at a barrier before the final DATA dot. Assertions check distinct filenames, contents and event counts. |
| `AtomicDeliveryTest` | Pause after the headers, query a real POP3 server, resume and sign in again. A second test forces a copy failure and checks for leftover files and notifications. |

The main benefits are maintainability, test isolation and complete reads. Disk I/O remains synchronous and each copy adds a rename. These tests check correctness and provide no throughput or latency measurements.

### Interpreting the tests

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

Virtual threads run the test clients. The `CyclicBarrier` waits for all 16 clients before releasing their final dots. This encourages overlapping writes without forcing identical timestamps. The test compares filenames from events against files on disk and checks message contents. Counting files alone could miss a duplicated body.

`AtomicDeliveryTest` overrides only `copyContents` to control progress. Two `CountDownLatch` instances signal that the headers are on disk and permit writing to resume. This avoids guessing timing with `sleep`. POP3 uses a real socket while the sender calls storage directly. The failure test simulates a write error and leaves unsupported atomic moves untested.

Recorded PR #6 results on Windows with JDK 25 and JavaFX 25.

| Check | Result |
| --- | --- |
| Maven `test` | 11/11 JUnit tests passed, including the failing callback scenario |
| Maven `verify` | Also runs Java `PackagedProtocolIT` against the console JAR. Checks mixed-case SMTP and POP3 commands and preserves case in the mailbox name, subject and body. |
| Local JavaFX smoke test | Delivery, retrieval, session logs, mailbox refresh and stopping both services passed |
| Separate 32-client run | One mailbox, 11 timestamps, 32 distinct UIDLs and 32/32 correct bodies |

The last two checks ran separately from Maven. Just 11 timestamps for 32 messages illustrate why time alone is insufficient as an identifier. A single run cannot predict capacity, CPU use, memory or latency. CLI options remain unchanged. Java clients constructing handlers directly or passing `Object` to `UIEventBus.post` need to adapt.

## 7. Source reading order and study questions

1. [ServerEvent.java](../../src/main/java/io/github/tlavu2004/testmailserver/event/core/ServerEvent.java), [SessionEvent.java](../../src/main/java/io/github/tlavu2004/testmailserver/event/session/SessionEvent.java), [SessionLogEvent.java](../../src/main/java/io/github/tlavu2004/testmailserver/event/session/SessionLogEvent.java), [MailboxEvent.java](../../src/main/java/io/github/tlavu2004/testmailserver/event/mailbox/MailboxEvent.java) — Which types can the listener receive?
2. [Mailboxes.java](../../src/main/java/io/github/tlavu2004/testmailserver/storage/Mailboxes.java) — Locate routing, naming, renaming and notification. What happens if the second copy fails?
3. [MailServer.java](../../src/main/java/io/github/tlavu2004/testmailserver/MailServer.java) — Compare the public constructors. Which forwards events from both handlers and storage?
4. [SMTPHandler.java](../../src/main/java/io/github/tlavu2004/testmailserver/protocol/smtp/SMTPHandler.java), [POP3Handler.java](../../src/main/java/io/github/tlavu2004/testmailserver/protocol/pop3/POP3Handler.java) — Trace the final DATA dot, then USER, RETR, DELE and QUIT.
5. [UIEventBus.java](../../src/main/java/io/github/tlavu2004/testmailserver/ui/event/UIEventBus.java) — Locate the thread handoff before GUI updates.
6. [MailServerTest.java](../../src/test/java/io/github/tlavu2004/testmailserver/server/MailServerTest.java), [ServerIsolationTest.java](../../src/test/java/io/github/tlavu2004/testmailserver/server/ServerIsolationTest.java) — Distinguish connection lifetime from per-server configuration.
7. [ConcurrentDeliveryTest.java](../../src/test/java/io/github/tlavu2004/testmailserver/server/ConcurrentDeliveryTest.java), [AtomicDeliveryTest.java](../../src/test/java/io/github/tlavu2004/testmailserver/storage/AtomicDeliveryTest.java) — Which test covers competing writers and which covers a reader during a write?

[Đọc bằng tiếng Việt](architecture.vi.md)
