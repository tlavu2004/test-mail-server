$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '../..')
try {
    $jpackage = Join-Path $env:JAVA_HOME 'bin/jpackage.exe'
    if (!(Test-Path -LiteralPath $jpackage)) { throw 'Set JAVA_HOME to a Windows JDK 25 installation.' }

    # Keep the launcher and its bundled modules independent of the Maven cache.
    & .\mvnw.cmd -B clean verify org.apache.maven.plugins:maven-dependency-plugin:3.9.0:copy-dependencies `
        '-DincludeGroupIds=org.openjfx' '-DincludeClassifiers=win' '-DoutputDirectory=target/staging/fx'
    if ($LASTEXITCODE) { throw 'Build or JavaFX staging failed.' }

    [xml]$pom = Get-Content -Raw pom.xml
    $version = $pom.project.version
    $jar = "test-mail-server-$version.jar"
    Copy-Item -LiteralPath "target/$jar" -Destination target/staging
    & $jpackage --type app-image --name TestMailServer --app-version ($version -split '-')[0] `
        --input target/staging --main-jar $jar --dest target/desktop `
        --java-options '--module-path=$APPDIR/fx' `
        --java-options '--add-modules=javafx.controls' `
        --java-options '--enable-native-access=javafx.graphics'
    if ($LASTEXITCODE) { throw 'jpackage failed.' }

    Compress-Archive -Path target/desktop/TestMailServer -DestinationPath "target/test-mail-server-$version-windows-x64.zip"
} finally {
    Pop-Location
}
