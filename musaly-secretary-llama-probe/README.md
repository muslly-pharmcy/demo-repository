# Isolated Musaly llama.cpp build-link probe — NOT conversational inference
Source pin: official ggml-org/llama.cpp release b13755, commit 2da0b02475e852c933bc6613ca86b9a2161440ee (MIT; release-tag build, not certified LTS). Keep upstream LICENSE and dependency notices with any distribution. Models have separate license/hash requirements.

Current app Java 17 / AGP 8.7.3 / Gradle 8.10.2 / compileSdk 35 / minSdk 26. Upstream example AGP 8.13.2, Kotlin 2.3.0, SDK36/minSdk33, NDK29.0.13113456, CMake3.31.6, arm64-v8a/x86_64. Direct copy not drop-in. Probe preserves SDK35/AGP8.7.3 and limits minSdk33, Java-only, no launcher or runtime permissions, no model/no auto download or invocation. Pinned C-API symbol checked in header. Do not replace user APK.

After independently provisioning official SDK/NDK/CMake/JDK17/Gradle8.10.2 and clean pinned source:
    gradle :app:assembleDebug -PllamaSource=/absolute/clean/source --no-daemon
Verify both ABI .so outputs and APK signature; check 16KiB ELF/ZIP alignment for Android 15+, permissions in merged manifest. Build-only checks are not inference. Current local environment lacks javac/Android SDK; manifest parse only.

## Real integration
- Separate optional local-AI capability; engine unavailable until ABI, model integrity, architecture and chat template checked. Retain basic task functions on older Android/non-supported ABI. No default INTERNET, no automatic model downloads.
- ACTION_OPEN_DOCUMENT and CATEGORY_OPENABLE; explicit user-selected GGUF, no name/MIME trust. Validate official publisher SHA256, header/metadata with bounded parser. Copy via buffered stream into app-private temporary file; StatFs free-space reserve before/during import, cap byte count even unknown size, atomic rename on success, remove partials. No public paths/automatic cloud model source.
- Preflight Build.SUPPORTED_ABIS and ActivityManager.MemoryInfo (availMem, threshold, lowMemory), reject insufficient dynamic headroom. Quantized weights are not total RAM; KV cache grows with context plus buffers. Initial 512–1024 context, 128–256 output tokens, conservative CPU threads; measure peak RSS, token/sec, thermal/battery on actual phone. Small 0.5–1.5B quantized variants are candidates, not quality guarantee; 8B unsafe as low-RAM default.
- Single serialized ExecutorService/native state owner off UI thread; bounded UTF-8 streaming/coalesced main-thread updates; no hidden thinking display. Atomic cancellation and pinned llama_set_abort_callback (CPU), plus decode-loop check; stop and await worker before context/model free. Generation/session IDs prevent stale callbacks on rotate/cancel; close/reset; release under memory pressure, never retain Activity refs from JNI. Separate import cancellation. Avoid background inference by default.
- Truthful ENGINE_NOT_INSTALLED/MODEL_REQUIRED/IMPORTING/READY/GENERATING/CANCELLED/ERROR. Generated natural conversation only on actual successful inference using verified model chat template/tokenizer. Keep deterministic actions separately typed, preview, human confirmation, receipts; never report model-claimed completion. No financial/medical sensitive data. Android platform ASR/TTS may be networked; separately opt-in and explain.
- Build/link gate, then synthetic model real inference (rx_review handling CPU CI), held-out Arabic multi-turn/corrections, actual ABI smoke, physical import/load/generation/cancel, low RAM, rotation, corrupted model, offline, process death, stale UI/voice, Android13+ and 16KiB Android15. Independent QA and explicit staged release.

Primary sources:
https://github.com/ggml-org/llama.cpp/releases/tag/b13755
https://github.com/ggml-org/llama.cpp/blob/2da0b02475e852c933bc6613ca86b9a2161440ee/LICENSE
https://github.com/ggml-org/llama.cpp/blob/2da0b02475e852c933bc6613ca86b9a2161440ee/examples/llama.android/lib/build.gradle.kts
https://github.com/ggml-org/llama.cpp/blob/2da0b02475e852c933bc6613ca86b9a2161440ee/docs/android.md
https://github.com/ggml-org/llama.cpp/blob/2da0b02475e852c933bc6613ca86b9a2161440ee/include/llama.h

## Stable toolchain retry
Actual original build stopped on NDK preview license prompt (GitHub Actions run 52433479656, job 162198617603); no compilation occurred. Retry uses NDK 29.0.14206865 and SDK CMake 3.31.5 explicitly documented as already installed in exact hosted runner image ubuntu24/20261129.29. The pinned upstream build-android workflow also uses NDK 29.0.14206865. The original example's CMake 3.31.6 requirement is in its Kotlin integration wrapper; our independent wrapper can use 3.31.5 without changing upstream, whose root and ggml CMake minimum are 3.14. All components checked before Gradle; no sdkmanager, agreement acceptance, or preview packages. Actual compile/link still to be proven in CI.
https://github.com/actions/runner-images/blob/ubuntu24/20261129.29/images/ubuntu/Ubuntu2404-Readme.md
https://github.com/ggml-org/llama.cpp/blob/2da0b02475e852c933bc6613ca86b9a2161440ee/.github/workflows/build-android.yml
