# TODO - Android Persistent Overlay TTS Reader

Goal: Build an Android app you can install on your phone that stays available on top of other apps (including Chrome), reads webpage text aloud using the device Text-to-Speech engine (Google Speech Services), and provides simple playback controls.

## Progress update (2026-03-15)
- [x] Base Android Kotlin + Compose project scaffolded.
- [x] Milestone 1 local playback prototype implemented (paste text, sentence splitting, TTS play/pause/stop/next/previous).
- [x] Speech rate + pitch controls wired to Android TextToSpeech.
- [x] In-app current sentence highlighting and context view implemented.
- [x] Milestone 2 scaffold started: foreground overlay service + notification controls + start/stop actions from app UI.
- [x] Milestone 3 scaffold started: Chrome accessibility capture service + load captured text action.
- [x] Share-to-app fallback import path implemented (ACTION_SEND / ACTION_PROCESS_TEXT).
- [x] Overlay upgraded with expand/minimize panel, context, rate/pitch sliders, and saved position/state.
- [x] Main screen now includes setup checklist and diagnostics (TTS engine/language + capture preview).
- [x] Reliability pass: background accessibility parsing, debounce, crash-safe overlay restart, and input-size guardrails.
- [x] Metadata flow added: captured page title/URL stored in session and shown in diagnostics/overlay.
- [x] Overlay context now auto-scrolls to keep the active sentence visible while reading.
- [x] Resume points by URL added (restores last sentence index when loading the same page again).
- [x] Sleep timer controls added (15m/30m/clear with auto-stop on expiry).
- [x] Per-site cleanup rules added for common novel hosts to reduce boilerplate capture noise.
- [x] Bluetooth headset media controls wired via active MediaSession callbacks.

## 1. Scope and constraints (decide first)
- [ ] Confirm target Android versions (recommended: minSdk 26+, target latest stable SDK).
- [ ] Confirm first browser target is Chrome (`com.android.chrome`) and whether to support Firefox/Samsung Internet later.
- [ ] Accept Android limitation: direct in-page highlight inside Chrome is not generally possible for third-party apps.
- [ ] Define highlight behavior as: highlight current sentence inside the app's floating reader panel.
- [ ] Optional future mode: in-app browser/WebView for true in-page sentence highlight.

## 2. Project setup
- [x] Create Android project in Kotlin (Jetpack Compose + Service-based architecture).
- [x] Add modules/packages:
  - [x] `overlay/` floating controls + floating text panel
  - [x] `accessibility/` page text extraction
  - [x] `tts/` speech engine wrapper
  - [x] `reader/` session state, sentence indexing, playback control
- [x] Configure `AndroidManifest.xml` basics:
  - [x] Foreground service
  - [x] Overlay permission usage (`SYSTEM_ALERT_WINDOW`)
  - [x] Accessibility service declaration (`BIND_ACCESSIBILITY_SERVICE`)
  - [x] Notification permission for Android 13+ (`POST_NOTIFICATIONS`)

## 3. Core architecture
- [x] Build `ReaderSessionManager` (single source of truth):
  - [x] current page title/url (if available)
  - [x] extracted full text
  - [x] sentence list
  - [x] current sentence index
  - [x] playback state: idle/playing/paused/stopped
  - [x] speech rate/pitch values
- [x] Build `TtsEngine` wrapper around `android.speech.tts.TextToSpeech`:
  - [x] initialize with default engine
  - [x] if available, prefer Google engine package (without hard-failing)
  - [x] expose play/pause/stop/speakSentence(index)
  - [x] support `setSpeechRate()` and `setPitch()`
  - [x] handle `UtteranceProgressListener` callbacks for sentence completion
- [x] Build sentence splitter:
  - [x] start with `BreakIterator` / regex heuristics
  - [x] normalize whitespace and strip noisy UI text where possible

## 4. Accessibility text capture from browser
- [x] Implement `ReaderAccessibilityService`.
- [x] On window/content change events:
  - [x] detect active package is Chrome
  - [x] traverse `AccessibilityNodeInfo` tree
  - [x] collect visible text nodes in reading order
  - [x] deduplicate repeated fragments
- [x] Add extraction filters:
  - [x] ignore nav/menu boilerplate where possible
  - [x] minimum length threshold before enabling playback
- [x] Add manual refresh action in overlay to re-capture page text.
- [x] Add fallback import path:
  - [x] Android Share intent (`Send/Process Text`) from browser into app
  - [x] use shared text as reader content if accessibility extraction is weak

## 5. Persistent overlay UI
- [x] Foreground service hosts always-available floating widget.
- [x] Create compact control bubble:
  - [x] Play/Pause
  - [x] Stop
  - [x] Next sentence
  - [x] Previous sentence
  - [x] Expand button
- [x] Create expanded panel:
  - [x] current sentence + nearby context
  - [x] highlighted active sentence
  - [x] slider(s) for speech rate and pitch (optional toggle)
  - [x] "Recapture page" button
  - [x] "Pin/Minimize" behavior
- [x] Save overlay position and panel state between sessions.

## 6. Playback behavior details
- [x] Play:
  - [x] if new page text exists, rebuild sentence list
  - [x] begin at current index
- [x] Pause:
  - [x] stop current utterance but keep index
- [x] Stop:
  - [x] stop utterance and reset index/session as designed
- [x] Next/Previous sentence:
  - [x] bounds-safe index movement
  - [x] immediate re-speak selected sentence
- [x] Auto-advance:
  - [x] move to next sentence on `onDone`
  - [x] stop at end or loop (configurable later)

## 7. Highlight strategy
- [x] Highlight active sentence in overlay text panel using span/annotated text.
- [x] Auto-scroll overlay text so highlighted sentence stays visible.
- [x] Show clear note in settings: in-page highlight in Chrome is restricted by Android security model.

## 8. Permissions and onboarding UX
- [x] First-run checklist screen:
  - [x] Enable accessibility service
  - [x] Enable draw-over-other-apps permission
  - [x] Enable notifications (if required)
  - [x] Disable battery optimization (recommended)
- [x] Add diagnostics screen:
  - [x] TTS engine status
  - [x] voices/language status
  - [x] accessibility capture preview text

## 9. Reliability and performance
- [x] Debounce accessibility events to avoid over-capture.
- [x] Offload node tree parsing to background thread.
- [x] Add crash-safe service restart behavior.
- [x] Keep persistent notification with clear stop action.
- [x] Add guardrails for empty content and very large pages.

## 10. Testing plan
- [ ] Device test matrix:
  - [ ] Android 12, 13, 14+ (at least one real device)
  - [ ] Chrome stable version on each device
- [ ] Functional tests:
  - [ ] play/pause/stop/next/previous all work from overlay
  - [ ] rate/pitch sliders affect speech immediately
  - [ ] extraction works on article/novel pages
  - [ ] fallback Share-to-app works
- [ ] Edge cases:
  - [ ] dynamic websites with frequent DOM changes
  - [ ] pages with little visible text
  - [ ] screen rotation and app process death

## 11. Packaging and install on phone
- [ ] Build debug APK first (`app-debug.apk`) and install via USB.
- [ ] Verify onboarding permissions after first launch.
- [ ] Build signed release APK once stable.

## 12. Nice-to-have backlog
- [ ] Chapter detection.
- [x] Resume points per URL.
- [x] Per-site cleanup rules.
- [x] Bluetooth headset media button support.
- [x] Sleep timer.
- [ ] Export/import settings.
- [x] Persistent dual glossary (Global + Local) with smart replacement and quick add-from-selection flow.
- [x] Main menu polish: Setup card auto-hides once fully configured.
- [x] Reader mode polish: smoother sentence flow with more visible context and fade edges.
- [x] Settings persistence: dark mode + speech rate/pitch survive app restarts.
- [x] Launch prep: v1 versioning + README.
- [x] Glossary entries can now be edited in-place (Global and Local).
- [x] Version bumped to v1.1.0 with presentable APK naming.

## Suggested implementation order
- [ ] Milestone 1: TTS engine + local text playback screen (no overlay, no accessibility).
- [ ] Milestone 2: Overlay controls + foreground service playback.
- [ ] Milestone 3: Accessibility extraction from Chrome + recapture.
- [ ] Milestone 4: Sentence highlight in overlay + polish + onboarding.
- [ ] Milestone 5: Testing, bug fixes, release build.

## Definition of done (MVP)
- [ ] App can run while Chrome is open.
- [ ] Overlay controls stay available and responsive.
- [ ] App can capture readable page text from Chrome on common novel pages.
- [ ] Play/Pause/Stop/Next/Previous work reliably.
- [ ] Current sentence is visibly highlighted in overlay panel.
- [ ] Speech uses phone TTS engine, with rate/pitch controls (or defaults if unavailable).
