#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"

case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*)
        exec powershell.exe -NoProfile -File ./windows/build.ps1
        ;;
    *)
        printf '%s\n' 'Desktop packaging currently requires Windows x64. Run this script from Git Bash on Windows.' >&2
        exit 1
        ;;
esac
