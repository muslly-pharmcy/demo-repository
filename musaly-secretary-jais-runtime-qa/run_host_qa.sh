#!/usr/bin/env bash
# Future separately authorized public hosted QA only. DO NOT run on a real device.
set -euo pipefail
hold(){ printf 'HOLD: %s\n' "$1" >&2; exit 2; }
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted &&
   "${RUNNER_OS:-}" == Linux && "${GITHUB_REPOSITORY_ID:-}" == 1310508665 &&
   "${GITHUB_REPOSITORY:-}" == muslly-pharmcy/demo-repository &&
   "${GITHUB_REF:-}" == refs/heads/experiment/musaly-ai-secretary &&
   "${MUSALY_QA_SCOPE:-}" == jais-one-synthetic-conversation ]] || hold "not explicitly isolated hosted scope"
[[ -c /dev/kvm && -r /dev/kvm && -w /dev/kvm ]] || hold "KVM unavailable"
[[ -n "${ANDROID_HOME:-}" && -n "${RUNNER_TEMP:-}" ]] || hold "SDK missing"
adb="$ANDROID_HOME/platform-tools/adb"
emu="$ANDROID_HOME/emulator/emulator"
avd="$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager"
[[ -x "$adb" && -x "$emu" && -x "$avd" && -d "$ANDROID_HOME/system-images/android-33/google_apis/x86_64" ]] || hold "preinstalled emulator image missing"
# No SDK provisioning, no license acceptance, no real targets.
[[ "$("$adb" devices | tail -n +2 | grep -c '[^[:space:]]' || true)" == 0 ]] || hold "existing Android connection"
avail="$(awk '/MemAvailable:/{print $2}' /proc/meminfo)"
[[ "$avail" =~ ^[0-9]+$ && "$avail" -ge 12582912 ]] || hold "host RAM under 12 GiB available"
disk="$(df -B1 --output=avail "$RUNNER_TEMP" | tail -1 | tr -d ' ')"
[[ "$disk" =~ ^[0-9]+$ && "$disk" -ge 16106127360 ]] || hold "host disk under 15 GiB available"
"$emu" -accel-check || hold "accelerator unavailable"
apk="${1:-}" test_apk="${2:-}"
[[ -s "$apk" && -s "$test_apk" ]] || hold "fresh compiled APKs missing"
for p in "$apk" "$test_apk"; do
  "$ANDROID_HOME/build-tools/34.0.0/apksigner" verify "$p" || hold "debug signature"
  perms="$("$ANDROID_HOME/build-tools/34.0.0/aapt2" dump permissions "$p")"
  if grep -Eq 'uses-permission|permission:' <<<"$perms"; then hold "APK requests permissions"; fi
done
mkdir -p evidence
sha256sum "$apk" "$test_apk" > evidence/apk-sha256.txt
dir="$(mktemp -d "$RUNNER_TEMP/jais-qa-XXXXXX")"
export ANDROID_AVD_HOME="$dir/avd"
mkdir -p "$ANDROID_AVD_HOME"
pid=""
cleanup(){
  if [[ -n "$pid" ]];then
    "$adb" -s emulator-5554 emu kill >/dev/null 2>&1 || true
    kill "$pid" 2>/dev/null || true
  fi
  rm -rf "$dir" # created QA temp directory only
}
trap cleanup EXIT
# Host-only authorized public exact-model retrieval; app has no network access.
model="$dir/jais.gguf"
curl --fail --location --silent --show-error --max-time 300 --retry 0 \
  "https://huggingface.co/IFM/Jais-3-3.7B-GGUF/resolve/36c8c13837060e79094f4ffcc768a5444ba5110f/Jais-3-3.7B-Q4_K_M.gguf" \
  --max-filesize 3156606176 -o "$model" || hold "public model download failed"
[[ "$(stat -c %s "$model")" == 3156606176 ]] || hold "model size mismatch"
printf '%s  %s\n' d2039e169049f0646f79bc27aec82ffc0842ff9af1bf75bfc16628929636e09a "$model" | sha256sum -c - || hold "model digest mismatch"
printf '%s\n' d2039e169049f0646f79bc27aec82ffc0842ff9af1bf75bfc16628929636e09a > evidence/model-sha256.txt
echo no | "$avd" create avd -n isolated-jais-qa -k 'system-images;android-33;google_apis;x86_64'
"$emu" -avd isolated-jais-qa -port 5554 -memory 8192 -partition-size 8192 -no-window -no-audio -no-snapshot -wipe-data -no-boot-anim -gpu swiftshader_indirect -accel on > evidence/emulator.log 2>&1 &
pid=$!
timeout 240 "$adb" -s emulator-5554 wait-for-device || hold "emulator connection timeout"
deadline=$((SECONDS+240))
while [[ "$("$adb" -s emulator-5554 shell getprop sys.boot_completed | tr -d '\r')" != 1 ]]; do
  (( SECONDS<deadline )) || hold "emulator boot timeout"
  sleep 3
done
[[ "$("$adb" devices | tail -n +2 | grep -c '[^[:space:]]' || true)" == 1 ]] || hold "unexpected device connection"
[[ "$("$adb" -s emulator-5554 shell getprop ro.kernel.qemu | tr -d '\r')" == 1 &&
   "$("$adb" -s emulator-5554 shell getprop ro.build.version.sdk | tr -d '\r')" == 33 &&
   "$("$adb" -s emulator-5554 shell getprop ro.product.cpu.abi | tr -d '\r')" == x86_64 ]] || hold "wrong target"
free_kib="$("$adb" -s emulator-5554 shell df -k /data | tail -1 | awk '{print $4}' | tr -d '\r')"
[[ "$free_kib" =~ ^[0-9]+$ && "$free_kib" -ge 3600000 ]] || hold "emulator disk"
"$adb" -s emulator-5554 install "$apk" | grep -Fx Success
"$adb" -s emulator-5554 install "$test_apk" | grep -Fx Success
"$adb" -s emulator-5554 shell 'run-as com.musaly.jais.runtimeqa mkdir -p files'
# Only the disposable emulator's debug app-private sandbox. No phone or UI.
timeout 240 "$adb" -s emulator-5554 shell -T "run-as com.musaly.jais.runtimeqa sh -c 'cat > files/qa-jais-verified.gguf'" < "$model" || hold "private model stage timeout"
timeout 360 "$adb" -s emulator-5554 shell am instrument -w -r -e scope jais-one-synthetic-conversation \
  com.musaly.jais.runtimeqa.test/com.musaly.jais.runtimeqa.JaisSmokeInstrumentation | tee evidence/instrumentation.txt || hold "instrumentation failed or timed out; no termination claim"
grep -F 'status=TWO_FINALS_OBSERVED_REVIEW_REQUIRED' evidence/instrumentation.txt || hold "no final result"
grep -Fx 'INSTRUMENTATION_CODE: -1' evidence/instrumentation.txt || hold "instrumentation non-success"
echo 'Two synthetic finals observed; manual quality review required. Not physical-phone or release proof.' | tee evidence/result.txt
