# CI and release checks

The Verify workflow runs the Java 25 Maven Wrapper build on Windows, Linux
and macOS for pull requests and pushes to master. Separate Linux and macOS
jobs launch each Maven profile, send and retrieve MIME messages, check SMTP
and POP3 ports, and restart on the same ports after interrupting Maven.
The Linux GUI job uses Xvfb. The macOS GUI job uses the hosted runner's
graphical session. You can also start verification from the Actions tab.

To prepare a release, merge the stable Maven version first. Push the matching
tag (for example, `v2.0.0` for version `2.0.0`) on the reviewed commit.
The release workflow rejects snapshots and mismatched tags. Only the draft job
has write access. Review the generated notes, executable JAR and SHA-256 file
in GitHub Releases before publishing manually. The workflow does not publish
desktop packages or container images.
