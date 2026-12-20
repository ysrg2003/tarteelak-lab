# AI Handoff — Tarteelak (`offline-tajweedformer`)

> **Purpose**: Complete state dump so any AI model can continue work on `ysrg2003/tarteelak-lab` (`offline-tajweedformer`) immediately without re-discovering context or violating Quran Lab SDK rules.
> **Last updated**: 2026-12-20

---

## 1. Repository, Branches & Remotes

- **Local workspace**: `e:\tarteelak`
- **Remotes**:
  - `origin` → `https://github.com/ysrg2003/tarteelak-lab.git` (public experimental copy — **push here**)
  - `upstream` → `https://github.com/ysrg2003/tarteelak.git` (original repo — **do not touch**)
- **Active branch**: `offline-tajweedformer` (branched from `main` at `8defdff`)
- **Other branches on `origin`**:
  - `main` (`8defdff`) — upstream `f31dfa2` + `AGENTS.md`
  - `live-word-tasmee` (`4a1b504`, tag `tarteelak-v1.0.12-022`) — note: upstream shipped Copy 22 code (live partial preview, keep forms across updates, warm first correction) lives here, NOT on `main`!
- **Commits on `offline-tajweedformer`**:
  1. `b69cd33` — Initial TajweedFormer V4 integration + `RecitationEngineStore`, `TajweedFormerManager`, `TajweedFormerSession`, Settings UI, `SharingSheetHost`/`SharingSettings`, CI secrets wiring.
  2. `40b5eec` — Replaced initial Levenshtein matcher with official calibrated CTC engine (`TajweedFeedbackEngine.kt`), downloaded/verified `v4.0_747b7b4c.json` engine vectors fixture, added `TajweedFeedbackEngineTest.kt`, added `QURANLAB_KEY` reading from `local.properties`, added `quranlab_sample` debug intent, sent app declaration + icon to Quran Lab portal, added `quranlab-sdk` block to `AGENTS.md`, installed `.agents/skills/quranlab-sdk/SKILL.md` (v3.1.36).
  3. `ca2c0b2` — Added `.github/workflows/build-debug-apk.yml`.
  4. `0d0f0dd` — Fixed `TajweedFeedbackEngineTest.kt` count assertion (`checked >= 50` → `checked >= 29`, matching the 29 cases with `heads` in `v4.0_747b7b4c.json`).

---

## 2. CI Build & Verified Artifacts

- **GitHub Actions Secret on `ysrg2003/tarteelak-lab`**:
  - `QURANLAB_KEY` is configured (value NEVER committed).
  - Note: `RECLONE_CONTENT_KEY`, `RECLONE_KS_B64`, `RECLONE_KS_PASS` exist on `upstream` (`ysrg2003/tarteelak`), NOT on `tarteelak-lab`.
- **Latest passing CI run**:
  - Workflow: `.github/workflows/build-debug-apk.yml`
  - Run: `https://github.com/ysrg2003/tarteelak-lab/actions/runs/50612421540`
  - Result: **SUCCESS** (3m25s) — **432 tests completed, 0 failed, 15 skipped** (all **29/29** official `v4.0` engine vector cases passed within tolerance!)
  - Artifact: `tarteelak-tajweedformer-debug` (`tarteelak-tajweedformer-debug.apk`, 32,412,416 bytes)
  - Package: `com.example.quranoffline.apiaudioreclone`, `versionCode=39`, `versionName=1.0.12`, label `ترتيلك: اقرأ وارتق ورتل`
  - SHA-256: `8fbc04736c98b6f411ddd4d6ad7c895bc3dc9ea518090c5066a226e83d589bde`
- **Local Windows machine constraint**:
  - Has **JRE 1.8 only** — NO JDK 17/21, NO Gradle, NO Android SDK. Always build & test via GitHub Actions on `offline-tajweedformer`.

---

## 3. Quran Lab Portal & SDK State

- **SDK installed**: `ai.quranlab:tajweedformer:4.1.2` and `ai.quranlab:tajweedformer-compose:4.1.2`
- **Skill installed**: `.agents/skills/quranlab-sdk/SKILL.md` (version `3.1.36`; `quranlab-sdk.checked` is git-ignored)
- **Portal key**: `k3r4gzgb24d5` (`https://sdk.quranlab.ai/keys/k3r4gzgb24d5`), name `"Tarteelak, Android, production"`, `type: "apps"`, `environment: "production"`, `sdk4_only: true`, packages `["com.example.quranoffline.apiaudioreclone", "com.example.quranoffline"]`.
- **Assistant token**: stored outside repo at `%APPDATA%\quranlab\assistant-token` (never commit/print).
- **Local key**: `QURANLAB_KEY` is in git-ignored `local.properties` (never commit/print).
- **Declaration & icon**: SENT (`POST /v1/setup` → `200`, `POST /v1/setup/icon?evidence=app/src/main/res/drawable-nodpi/ic_launcher_fg.png` → `201`, listing id `558`).
- **`GET /v1/setup/check?tool=Antigravity&mark=0` status**:
  - `key_active`: `true`
  - `identity`: `true`
  - `environment`: `true` (`production`)
  - `icon`: `true`
  - `registered`: `false` (becomes `true` on first successful launch with `QURANLAB_KEY`)
  - `signing_digests`: `[]` (**Left for user**: must confirm Play App Signing + upload key SHA-256 digests in Play Console before strict production release)
- **Mandatory SDK Rules (from `.agents/skills/quranlab-sdk/SKILL.md` & `ref/engine.md`)**:
  - Never judge mistakes using a Levenshtein/diff/string comparison of `chunk.decoded.text` or greedy tokens against the ayah.
  - Never hardcode calibration thresholds in code — always read `model.calibration` at the take's `context`.
  - Never emit mistake flags from live chunks — run `TajweedFeedbackEngine` only on whole takes after `session.finish()`.
  - Never add unmeasured heads or thresholds.
  - Never use words that sound like a religious ruling.
  - Following the learner's place in the text (highlighting current ayah/word, scrolling) is explicitly allowed to use decoded output as long as it does not judge right/wrong.
  - Never disable/hide/skip the SDK's built-in sharing consent sheet (`SharingSheetHost` / `SharingSettings`).

---

## 4. Files Added/Modified on `offline-tajweedformer`

| File | Purpose |
|---|---|
| `app/build.gradle.kts` | Adds `ai.quranlab:tajweedformer:4.1.2`, `tajweedformer-compose:4.1.2`, reads `QURANLAB_KEY` from env or `local.properties`, restricts release `abiFilters` to `arm64-v8a`, `armeabi-v7a`. |
| `.github/workflows/build-debug-apk.yml` | Runs `:app:testOnlineDebugUnitTest` + `:app:assembleOnlineDebug`, uploads APK artifact. |
| `.github/workflows/build.yml` & `build-main-identity.yml` | Passes optional `QURANLAB_KEY` secret to release builds. |
| `app/src/main/java/com/example/quranoffline/data/RecitationEngineStore.kt` | Persists `RecitationEngine` (`QURAN_LAB` default, `ONLINE` fallback) in `SharedPreferences("quran_recitation_engine")`. |
| `app/src/main/java/com/example/quranoffline/data/TajweedFormerManager.kt` | Single-process owner of `TajweedClient` + `TajweedModel`; `ensureModel`, `prefetch`, `evaluateTake` (calls `TajweedFeedbackEngine`), `removeModels`, `diagnoseJson`, Arabic error descriptions. |
| `app/src/main/java/com/example/quranoffline/data/TajweedFormerSession.kt` | Wraps `model.listen(options)` with `ENGINE_HEADS = ["log_probs", "inter1_log_probs", "timing_log_probs", "attr_qalqalah", "gem"]`, emits `Started`, `LiveText`, `Finished(heads)`, `Failed`, `Stopped`. |
| `app/src/main/java/com/example/quranoffline/data/feedback/TajweedFeedbackEngine.kt` | Pure-Kotlin double-precision implementation of Quran Lab's documented CTC forward-backward + Viterbi engine (`ref/engine.md` steps 1–14). |
| `app/src/test/java/com/example/quranoffline/TajweedFeedbackEngineTest.kt` | Runs all 29 cases with `heads` from `v4.0_747b7b4c.json` and verifies path, spans, LLR, fused, Madd, Qalqalah, Gemination, flags within official tolerances. |
| `app/src/test/resources/engine_vectors/v4.0_747b7b4c.json` | Official engine vectors fixture (SHA-256 `b4a4f6b9b78cfd11d91009ef5f953de97adba03f8f4eae6c1860ba2d337199a2`). |
| `app/src/main/java/com/example/quranoffline/data/QuranViewModel.kt` | Wires `QURAN_LAB` as default engine, `prefetch` on init, `startTajweedSession`/`stopTajweedSession`/`handleTajweedUpdate`, keeps `ONLINE` (`SpeechRecognizer`) fallback. |
| `app/src/main/java/com/example/quranoffline/MainActivity.kt` | Upgrades `EngineCard` with engine picker, download progress/buttons, diagnose dialog, `SharingSheetHost` + `SharingSettings`, and debug `quranlab_sample` runner. |

---

## 5. CONFIRMED Runtime Bugs Reported by Owner (2026-12-20 Device Test)

**Fix status (2026-12-20 follow-up):** The current working tree now restores the mushaf after
finished/stopped/failed takes, shows an Arabic listening status instead of raw phoneme tokens,
and maps completed calibrated feedback into the normal reader evaluation. The mapper only paints
word feedback green/red when the SDK reference word count aligns exactly with the canonical ayah;
otherwise those words remain uncertain. The changes are committed; physical-device behavior remains
unverified. The silence timeout is 4.5 seconds. The owner later reported the UI says it is listening,
but captures nothing and does not respond. A follow-up now labels chunks according to the SDK's
`speech` signal and returns a visible Arabic error after 12 seconds without detected speech; this
follow-up still needs an Actions build and a device check.

**No-speech follow-up CI:** Commit `ae6547f` passed Actions run
[`50626958596`](https://github.com/ysrg2003/tarteelak-lab/actions/runs/50626958596), including the
unit-test task and debug APK build. The resulting APK SHA-256 is
`8e2aab566a045bfeea2106043fcf9e5ef478e35208ea7f1e9be1d9d88bdf205b`.

**CI verification:** Commit `927ca0a` passed GitHub Actions run
[`50622728305`](https://github.com/ysrg2003/tarteelak-lab/actions/runs/50622728305): unit tests,
including `TajweedFeedbackEngineTest`, and `:app:assembleOnlineDebug` completed successfully.
The uploaded `tarteelak-tajweedformer-debug.apk` is 31 MB; SHA-256:
`26e27c65fac05115b923c3ee1b2c7b1532fd23a7864a80a13618605c593100ca`.
This confirms build and test success, not the physical-device behavior described below.

When the owner installed and tested `tarteelak-tajweedformer-debug.apk` on a real phone:

> **Owner's report (Arabic)**: «لا يلتقط الكلام او يظهر النطق ككلمات لكن ك احرف انجليجزية مثل ii وحتى لم يعتبرهم خطأ او يحدد بل بعد فترة الغى التحديد وجعل الصفحة فارغة حتى من ارقام الايات !!»

### Bug A — CRITICAL: Page turns completely blank (even ayah numbers disappear) & selection clears
- **Exact cause**:
  1. `startListening()` sets `state.hidden = true` and `tasmeeHidText = true`.
  2. When the take ends (via `endOnSilenceMs = 2_000` or stop), `QuranViewModel.handleTajweedUpdate()` handles `TajweedTakeUpdate.Finished` (`QuranViewModel.kt:1110-1145`) and `TajweedTakeUpdate.Stopped` (`QuranViewModel.kt:1151-1161`) by setting `listening = false`, **WITHOUT resetting `hidden` back to `false` (via `hiddenAfterStop(...)`)!**
  3. Because `state.listening == false` AND `state.evaluation == null`, `ImmersiveReader.kt:137` computes `tasmeeRunning = false`, dropping out of `CompositionLocalProvider(LocalRevealJudgedWhenHidden provides true)`.
  4. `WordReferenceLineView.kt:241` paints the entire line (including ayah numbers!) with `Color.Transparent` when `state.hidden && !revealJudged`. And line `278` skips all highlight building.
  5. Simultaneously, `ImmersiveReader.kt:265` sees `actionActive = state.listening || state.evaluation != null || state.openingBasmalaEvaluation != null` become `false` after `pendingSeen == true`, so it calls `viewModel.clearAyahSelection()`, clearing the user's selection!

### Bug B — Raw Latin phoneme tokens (`ii`, `aa`, `|`, etc.) shown as the "spoken word"
- **Exact cause**:
  - TajweedFormer V4's vocabulary is 38 phonetic symbols (`a`, `i`, `u`, `aa`, `ii`, `uu`, `|`, `N`, plus 28 consonants).
  - `QuranViewModel.kt:1096-1102` writes raw `update.text` directly into `state.rawTranscript` and `state.currentSpokenWord`.
  - `ImmersiveReader.kt:141-145` displays `state.currentSpokenWord` in large bold text centered above the mushaf page — showing things like `ii` instead of Arabic text or an Arabic listening indicator.
- **What to do**:
  - Either format phonetic tokens into readable Arabic/diacritic representation for display only, OR show a clean Arabic status indicator (e.g., `"جارٍ الاستماع…"` / Arabic word progress) instead of raw Latin phoneme strings like `ii`. Never hide errors or fake Arabic text from a guess.

### Bug C — No word highlighting / no visible mistake feedback on the mushaf page
- **Exact cause**:
  1. `TajweedTakeUpdate.LiveText` never updates `state.evaluation` (by rule, live chunks must NOT flag mistakes).
  2. `TajweedTakeUpdate.Finished` runs `TajweedFormerManager.evaluateTake(model, update.heads, surah, ayah)` for `startAyah` **only**, and then **never populates `state.evaluation`** with `WordEvaluation` entries derived from `FeedbackResult`! It only puts a short text string into `state.notice` inside the bottom bar (which is hidden while `barsVisible == false` or easily overwritten).
  3. Because `state.evaluation` remains `null`, `WordReferenceLineView` draws **no green or red highlights** on the ayah words at all.
- **What to do (staying 100% compliant with `ref/engine.md`)**:
  1. Map `FeedbackResult` (returned after `session.finish()`) into `RecitationEvaluation` / `List<WordEvaluation>` for the evaluated ayah (`surah:ayah`):
     - Words with no flagged sites/word-flags → `WordStatus.MATCHED` (green).
     - Words with flagged sites (`mustFlag["strict"]` or `word.flagged["strict"]`) → `WordStatus.EXTRA_OR_UNEXPECTED` (red), keeping the exact site class & alternative shown in a clear visible card/banner (with the recommended disclaimer).
     - Unrecited ayahs/words stay `WordStatus.UNCERTAIN` (never falsely flagged).
  2. Ensure `hidden = false` (or `revealJudged = true` via non-null `state.evaluation`) when `Finished` completes so the user **always sees the ayah, ayah numbers, and colored word feedback**.
  3. On `Stopped` / `Failed` / empty take, ALWAYS restore `hidden = hiddenAfterStop(state.hidden, revealText = true, ...)` and reset `tasmeeHidText = false` so the page is **never left blank**.
  4. Increase `endOnSilenceMs` from `2_000` to e.g. `4_000` (or `5_000`) — and/or allow manual Stop (`tajweedSession?.finish()`) to evaluate properly — so learners who pause briefly to breathe/think don't get cut off prematurely.
  5. **Important bug in `stopListening()`**: currently `ImmersiveReader` stop button calls `viewModel.stopListening(revealText = true)` which calls `stopTajweedSession()` → `session.cancel()` instead of `session.finish()`. Calling `stop` should either cancel cleanly (restoring page + clearing selection) or finish & evaluate via a dedicated "إنهاء وتقييم" action.
  6. **Handle multi-ayah selections**: when the user selects a range of ayahs (or recites more than 1 ayah), note `ref/engine.md` limits: *"The engine reads a take as one ayah recited from its start to its stop."* Clearly inform the user if multiple ayahs are selected, or evaluate one ayah per take (prompting/advancing to the next ayah after each take finishes).
  7. **Check `MainActivity.kt:215` (`runDebugQuranLabSample`)**: after the user runs the app once with internet, check `adb logcat -d -s QuranLab` to verify `model.backend`, `model.calibration != null`, `model.reference != null`, and `client.diagnose()`.

### Bug D — Check `QuranViewModel.startListening()` interaction with `hidden`
- When `QURAN_LAB` is active, consider whether to keep the ayah text hidden during the take OR show a subtle placeholder/dots + visible ayah numbers (`﴿١﴾`) so the page never looks broken/empty during listening. When `Finished` runs, reveal the evaluated ayah with green/red word highlights immediately and show the results panel (`barsVisible = true`).

---

## 6. Remaining Verification and Follow-up

1. Add focused mapper unit tests, especially exact alignment and uncertain fallback; the passing suite currently covers the official engine vectors.
2. Verify on a physical device that a take reveals the mushaf, highlights only calibrated flags, and handles stop/failure; check `adb logcat -d -s QuranLab` for diagnostics and calibration presence.
3. Keep multi-ayah selections out of a single evaluation unless the SDK engine's one-ayah-per-take contract is explicitly handled; the current integration evaluates the ayah captured at take start.
