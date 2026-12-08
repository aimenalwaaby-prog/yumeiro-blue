#!/usr/bin/env bash
set -euo pipefail

# Keep upstream source updates separate from the fork's release stream.
# Run from any directory inside this repository.
repo_root="$(git rev-parse --show-toplevel)"
cd "$repo_root"

git remote get-url upstream >/dev/null 2>&1 || git remote add upstream https://github.com/siamform/yumeiro.git
git fetch --prune upstream main
git switch blue-main

git merge --no-ff upstream/main -m "chore: sync upstream main"
printf '\nUpstream merged locally. Run tests and build before pushing:\n'
printf '  ./gradlew testMobileDebugUnitTest\n'
printf '  ./gradlew assembleMobileDebug\n'
printf '  git push origin blue-main\n'
