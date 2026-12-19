# CI and release checks

The Verify workflow runs the Java 25 Maven Wrapper build on Windows and Linux
for pull requests and pushes to master. It runs the Python compatibility test
when available. You can also start it from the Actions tab.

To prepare a release, merge the stable Maven version first. Push the matching
tag (for example, `v2.0.0` for version `2.0.0`) on the reviewed commit.
The release workflow rejects snapshots and mismatched tags. Only the draft job
has write access. Review the generated notes, executable JAR and SHA-256 file
in GitHub Releases before publishing manually. The workflow does not publish
desktop packages or container images.
