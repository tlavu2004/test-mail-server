# Possible server improvements

**English** · [Tiếng Việt](server.vi.md) · [Current architecture](../architecture/architecture.md)

These are options for a local test server. No work is scheduled. Each section explains when to consider a change, what to try and how to check it. Start with delivery correctness if testing multiple recipients.

## 1. Partial delivery to several recipients · Medium

**When.** An sends to Bình and Chi. If the second copy fails, Bình may already see the first file. Publishing each file atomically protects one copy at a time. Retrying the whole message can give Bình two copies.

**Plan.** Stage all copies before publishing any. Clean up on staging failure. Track which files became visible if publication fails halfway. Define the SMTP failure reply and retry policy before changing the code. Emit CREATED only for published files. Independent renames cannot guarantee all-or-nothing delivery across folders.

**Check.** Fail the second write, then the second rename in separate tests. Compare POP3 results, events and the SMTP reply. Retry and check the documented duplicate behavior.

## 2. Slow disk operations on Netty workers · Medium

**When.** A Netty worker serves several connections. Measure whether a large attachment delays another client on the same worker.

**Plan.** Move slow storage work to a bounded pool. Preserve command order within each session, resume replies on the connection’s event loop and wait for storage success before SMTP 250. Limit pending work and clean up on disconnect.

**Check.** Pause a write. A second client should still get a greeting. Resume the write and verify response order, queue saturation and shutdown.

## 3. Storage interface · Low

**When.** Revisit when a second storage implementation is needed or protocol tests depend heavily on disk setup.

**Plan.** Extract delivery, listing, reading and deletion from Mailboxes behind a small interface. Define stable IDs, byte sizes and who closes each stream. Keep file paths inside the disk implementation. Inject the store into both handlers.

**Check.** Run the same delivery, UIDL, retrieval and deletion tests against disk and an in-memory test store. Keep existing .msg files readable.

## 4. Remove the desktop’s global server reference · Low

**When.** Consider this when testing panes independently or managing two servers in separate windows. The handlers already receive dependencies directly.

**Plan.** Pass a server or a small controller to each pane during startup. Replace desktop calls to MailServer.getInstance(), scope event subscriptions to the window and unregister them on close.

**Check.** Change redirect settings and stop SMTP in window A. Verify window B keeps its own settings, sessions and event list.

## 5. Bound pending JavaFX updates · Low at test loads

**When.** Platform.runLater lets Netty continue, but a burst of session logs can leave the window far behind.

**Plan.** Buffer events in the UI adapter. Schedule one batch at a time, merge repeated mailbox refreshes and cap log history. Count dropped log lines. Refresh from the store after overflow so the mailbox view stays accurate.

**Check.** Slow down the UI and generate a burst of events. Verify bounded pending work, responsive mail sessions and a correct final mailbox view.

## 6. Authentication and TLS · Required before considering public access

**When.** The current server listens on all interfaces and POP3 accepts PASS after a mailbox is selected without verifying the password. Keep it on an isolated test network with synthetic mail.

**Plan.** Default to loopback, require explicit network configuration, use established TLS and authentication libraries, restrict each account to its mailbox and keep credentials out of logs. Plan matching client support. Review access controls and operational risks separately before any public deployment.

**Check.** Verify valid encrypted sessions and reject invalid credentials, cross-account reads and plaintext login. Check certificate validation on the client and inspect logs for sensitive data.
