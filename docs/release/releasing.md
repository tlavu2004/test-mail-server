# CI and release checks

[README](../../README.md) · [Distribution builds](../distribution/distribution.md)

The Verify workflow runs the Java 25 Maven Wrapper build on Windows and Linux for pull requests and pushes to master, using one job per operating system. macOS verification is temporarily paused because GitHub-hosted ARM64 runners have repeatedly experienced long queues. Restore `macos-latest` to the matrix when runner capacity allows reliable verification.

Both workflows use Bash for commands and Python 3.13 for the Maven bootstrap and release tag validation. The wrapper retries HTTP 429 up to three times with increasing delays.

Each job then launches both Maven profiles with JUnit, sends and retrieves MIME messages, checks SMTP and POP3 ports, and restarts on the same ports after interrupting Maven. Linux GUI uses Xvfb. The macOS launch checks use the hosted runner's graphical session when enabled, and Windows uses its desktop session. POSIX tests send SIGINT to Maven, and Windows terminates Maven directly to exercise the same server parent-exit behavior. You can also start verification from the Actions tab.

To prepare a release, merge the stable Maven version first. Push the matching tag (for example, `v2.0.0` for version `2.0.0`) on the reviewed commit. The release workflow rejects snapshots and mismatched tags. Only the draft job has write access. Review the generated notes, executable JAR and SHA-256 file in GitHub Releases before publishing manually. The workflow does not publish desktop packages or container images.
