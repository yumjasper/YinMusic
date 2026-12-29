#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
cd "$root"
dir=build/release-channel-tests
mkdir -p "$dir/classes"
base=https://repo.maven.apache.org/maven2
fetch() {
  local relative="$1" sum="$2" name
  name="$(basename "$relative")"
  curl --fail --silent --show-error --location "$base/$relative" --output "$dir/$name"
  printf '%s  %s\n' "$sum" "$dir/$name" | sha256sum -c -
}
fetch com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.jar b1050081b14bb7a3a7e55a4d3ef01b5dcfabc453b4573a4fc019767191d5f4e0
fetch com/squareup/okio/okio-jvm/3.9.1/okio-jvm-3.9.1.jar fe6fe91378f9bfa7b08c3864828ce418005cf28acca12e8847eb65c565c37500
fetch org/jetbrains/kotlin/kotlin-stdlib/2.3.21/kotlin-stdlib-2.3.21.jar 6f64eac736db9434dd6925b4a518b9d1d17177652320c37916cf9ba3ce7d7d7a
fetch org/json/json/20240303/json-20240303.jar 3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed
javac -encoding UTF-8 -cp "$dir/*" -d "$dir/classes" \
  app/src/main/java/com/olbyine/music/data/YinReleaseAssetPolicy.java \
  app/src/main/java/com/olbyine/music/data/YinReleaseChannel.java \
  tests/release/src/com/olbyine/music/data/YinReleaseChannelTest.java
java -cp "$dir/classes:$dir/*" com.olbyine.music.data.YinReleaseChannelTest
