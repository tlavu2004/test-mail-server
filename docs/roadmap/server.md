# Server roadmap

[Current architecture](../architecture/architecture.md)

## Developer tooling

- [x] Add [Maven Wrapper launch profiles](../development/running.md) for GUI and console. Verify both modes from a terminal with JDK 25, without an IDE or a manually configured JavaFX SDK.

## Deferred coverage, CI, and delivery

The PR numbers below are provisional. PR #12 prepares the v2.0.0 release. Work is deferred while PostalWire CLI implements and tests its first SMTP-to-POP3 flow. Use the executable JAR for that integration.

- [ ] **PR #13 — Test coverage.** Add JaCoCo, address test warnings, and add unit and integration tests for gaps found in the client integration. Measure the baseline before choosing a coverage threshold.
- [ ] **PR #14 — CI verification.** Share verification between CI and release workflows. Add smoke tests for the Docker console image and Windows portable package, publish failure diagnostics, and review caching and Actions updates.
- [ ] **PR #15 — Release delivery.** Publish the tested console image to GHCR with version tags and a recorded digest. Attach the Windows portable ZIP and checksums to the GitHub release alongside the executable JAR.

## Server improvements

These server improvements are unscheduled. Check an item once its implementation and verification steps are complete. If you regularly test delivery to multiple recipients, start with the first item.

- [ ] [Handle partial delivery to multiple recipients](#1-multi-recipient-delivery)
- [ ] [Move slow disk operations off Netty workers](#2-disk-io-on-netty-workers)
- [ ] [Introduce a storage interface](#3-storage-interface)
- [ ] [Remove the global server reference from JavaFX](#4-desktop-server-reference)
- [ ] [Bound pending JavaFX updates](#5-pending-javafx-updates)
- [ ] [Add authentication and TLS](#6-authentication-and-tls)

## 1. Multi-recipient delivery

**Priority** · Medium

**When.** An sends to Bình and Chi. If the second copy fails, Bình may already see the first file. Publishing each file atomically protects one copy at a time. Retrying the whole message can give Bình two copies.

**Plan.** Stage all copies before publishing any. Clean up on staging failure. Track which files became visible if publication fails halfway. Define the SMTP failure reply and retry policy before changing the code. Emit CREATED only for published files. Independent renames cannot guarantee all-or-nothing delivery across folders.

**Check.** Fail the second write, then the second rename in separate tests. Compare POP3 results, events and the SMTP reply. Retry and check the documented duplicate behavior.

## 2. Disk I/O on Netty workers

**Priority** · Medium

**When.** A Netty worker serves several connections. Measure whether a large attachment delays another client on the same worker.

**Plan.** Move slow storage work to a bounded pool. Preserve command order within each session, resume replies on the connection’s event loop and wait for storage success before SMTP 250. Limit pending work and clean up on disconnect.

**Check.** Pause a write. A second client should still get a greeting. Resume the write and verify response order, queue saturation and shutdown.

## 3. Storage interface

**Priority** · Low

**When.** Revisit when a second storage implementation is needed or protocol tests depend heavily on disk setup.

**Plan.** Extract delivery, listing, reading and deletion from Mailboxes behind a small interface. Define stable IDs, byte sizes and who closes each stream. Keep file paths inside the disk implementation. Inject the store into both handlers.

**Check.** Run the same delivery, UIDL, retrieval and deletion tests against disk and an in-memory test store. Keep existing .msg files readable.

## 4. Desktop server reference

**Priority** · Low

**When.** Consider this when testing panes independently or managing two servers in separate windows. The handlers already receive dependencies directly.

**Plan.** Pass a server or a small controller to each pane during startup. Replace desktop calls to MailServer.getInstance(), scope event subscriptions to the window and unregister them on close.

**Check.** Change redirect settings and stop SMTP in window A. Verify window B keeps its own settings, sessions and event list.

## 5. Pending JavaFX updates

**Priority** · Low at test loads

**When.** Platform.runLater lets Netty continue, but a burst of session logs can leave the window far behind.

**Plan.** Buffer events in the UI adapter. Schedule one batch at a time, merge repeated mailbox refreshes and cap log history. Count dropped log lines. Refresh from the store after overflow so the mailbox view stays accurate.

**Check.** Slow down the UI and generate a burst of events. Verify bounded pending work, responsive mail sessions and a correct final mailbox view.

## 6. Authentication and TLS

**Priority** · Required before considering public access

**When.** The current server listens on all interfaces and POP3 accepts PASS after a mailbox is selected without verifying the password. Keep it on an isolated test network with synthetic mail.

**Plan.** Default to loopback, require explicit network configuration, use established TLS and authentication libraries, restrict each account to its mailbox and keep credentials out of logs. Plan matching client support. Review access controls and operational risks separately before any public deployment.

**Check.** Verify valid encrypted sessions and reject invalid credentials, cross-account reads and plaintext login. Check certificate validation on the client and inspect logs for sensitive data.
