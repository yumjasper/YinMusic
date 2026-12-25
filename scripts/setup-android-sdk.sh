#!/usr/bin/env bash
# Google Android SDK repository2-4.xml: pinned stable Linux command-line tools.
set -euo pipefail
sdk_root="${RUNNER_TEMP:-/tmp}/yin-android-sdk"
tools="$sdk_root/cmdline-tools/latest"
archive="${RUNNER_TEMP:-/tmp}/yin-commandlinetools-linux-17093898.zip"
if [[ ! -x "$tools/bin/sdkmanager" ]]; then
  curl --fail --location --retry 3 --silent --show-error \
    https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip \
    --output "$archive"
  test "$(stat -c %s "$archive")" = "172115615"
  printf '004febf4fc1c08a429c3a8bb9811ce5b48c69652  %s\n' "$archive" | sha1sum --check -
  tmp="$(mktemp -d "${RUNNER_TEMP:-/tmp}/yin-sdk-tools.XXXXXX")"
  unzip -q "$archive" -d "$tmp"
  mkdir -p "$sdk_root/cmdline-tools"
  mv "$tmp/cmdline-tools" "$tools"
fi
export ANDROID_HOME="$sdk_root"
export ANDROID_SDK_ROOT="$sdk_root"
sdkmanager="$tools/bin/sdkmanager"
# The license step handles yes receiving SIGPIPE after the manager exits.
set +o pipefail
yes | "$sdkmanager" --sdk_root="$sdk_root" --licenses >/dev/null
set -o pipefail
"$sdkmanager" --sdk_root="$sdk_root" "$@"
if [[ -n "${GITHUB_ENV:-}" ]]; then
  printf 'ANDROID_HOME=%s\nANDROID_SDK_ROOT=%s\n' "$sdk_root" "$sdk_root" >> "$GITHUB_ENV"
  printf '%s\n' "$tools/bin" "$sdk_root/build-tools/36.0.0" >> "$GITHUB_PATH"
fi
