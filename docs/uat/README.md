# AniTrend UAT

`AGENTS.md` owns the acceptance policy. `journeys.json` is the reusable Given/When/Then regression catalog. `.github/scripts/uat.py` owns build-bound run records and evidence checks; `.omp/agents/anitrend-uat.md` owns interactive flow execution. The managed `anitrend-uat` skill is a discovery shortcut to this procedure, not a second policy source.

## Plan the change

Select the affected journeys and adjacent regressions before implementation. Shared startup/navigation/application-wide changes use the complete flavor matrix and full instrumentation suites. A smaller feature plan can set `requireFullInstrumentation` to false only with an explicit `requiredInstrumentationClasses` list covering its impact. The runner accepts complete class names, never method selectors.

Keep externally dependent states in separate journey IDs so a current user-approved exclusion cannot hide adjacent checks. They remain required by default in later runs.

Each acceptance outcome is observable: initial state, action, expected result, actual result, and recovery. Include relevant lifecycle/Back, empty/error/loading, permissions, locale/font scale and accessibility paths. Do not invent a draft-save capability or count a local fixture as a successful remote-service journey.

For collections inside native collapsing headers, compare the actual window-relative row anchor and the outer header position after Back/recreation, before corrective scrolling. Compose-root-relative bounds alone can stay unchanged while the native parent expands and displaces the whole collection. Preserve transitional frames separately from the settled, untouched result.

Before long role-grouped detail journeys, compare the current response's accepted role/identity pairs with the actual header boundary and rows on both sides. A correct count can coexist with wrong membership. Returning roles in one response or later accumulated pages must remain in their own group, with first-seen role/member order preserved. Capture the current response and pixels; do not assume a server sort or pin future service membership to a fixture.

The first-seen role contract covers character roles, media staff roles and staff-role media. It does not replace the established explicit sorting of relation, format, language or year groups. Compare each group's actual contract before treating a different service/display order as a defect.

Track the complete ordered request/response stream for that query before comparing counts. A later page-1 refresh starts a new accepted generation; do not deduplicate page numbers first or compare a refreshed header with all historical pages in the log. Returning to a header with native downward gestures can reach the pull-to-refresh boundary. Stop at the required visible boundary, then verify which generation actually owns the captured rows.

For public media-list re-entry, load both drawer roots before selecting the other Profile's Anime and Manga metrics again. Compare actual request owner/type, pushed-versus-root chrome and the immediate Back caller. Navigation 2 saved-stack restoration matches destination IDs and can replace fresh arguments with old drawer arguments; valid-looking viewer rows do not establish the requested public route.

Native search typing filters the loaded media list; submitting Enter opens global search. Inspect matching/empty local results before submitting, and do not report a global aggregate score as the collection owner's entry score.

A deliberately scrolled row can legitimately clip at a viewport or sticky-header boundary. Position the complete statistic group inside the visible body before attributing a missing label to layout overflow; preserved semantics alone do not establish visible glyphs.

After a draft guard's Keep or dialog cancellation, operate the restored editor or control and inspect its actual value. Retained text behind a hidden modal, or a semantics-only confirmation state, does not prove that editing can continue. Use run-specific draft sentinels honestly; an older run's marker spelling is not a product contract.

## Remote execution

OMP, Gradle, the runner, Argent and the assigned existing emulator can run on a remote host such as Spark. Keep the checkout, build outputs and canonical `captures/uat/` run records on that host's persistent storage. Give one worker exclusive device ownership; do not create another emulator for a run.

Device leases are scoped to each checkout, not shared across hosts. Select one host as the sole device driver before starting any run.

Before testing, verify the remote non-default branch and commit, compare `source_fingerprint()` with the laptop, and compare the UAT plan, runner, project instructions and UAT agent separately. The source fingerprint does not cover those policy and plan files. Verify the installed APK and test APK hashes against the build record; do not reuse evidence from a different build. Keep credentials and ignored configuration private on the host, and pass toolchain settings per process rather than changing shell profiles.

On ARM hosts using x86 Android build tools, verify the existing translation handler and `aapt2` before the build. Do not install or change host-level handlers automatically. If memory pressure recurs, stop the owned Gradle work and the assigned emulator as directed by its owner.

For remote Argent sessions, follow the project agent's private-server ownership checks. A wrapper may override HOME; never stop or reuse a shared server merely because it is discoverable.

Before starting a private server or forward, capture the ADB server identity and existing forward list privately. Compare the same server's forward list before and after cleanup; do not assume a forward is owned from timing alone. Remove only verified owned forwards. If an unknown forward disappears or server identity cannot be established, report the uncertainty and do not recreate it. Transfer only sanitized counts or ownership findings, not connection details.

Copy only explicitly selected screenshots and sanitized audits, not a worker's scratch directory. Exclude private HOME, XDG, SDK, server connection files, tokens, raw OCR output, private trees and authenticated HTTP payloads; verify the destination contains no such material.

After a run completes, copy its evidence into a new private, gitignored directory on the laptop without overwriting existing files. Check the transfer result and verify reviewed screenshot hashes against the recorded manifests. A copied run retains its original absolute paths and provenance: run `verdict` and `finalize` against the canonical remote records, not a relabeled copy.

## Prepare and isolate

Prerequisites on macOS/Linux: the project's Java/Android toolchain, Python 3.11+, `adb`, Android CLI and Argent on PATH, and an existing authorized device/AVD. Media-viewer fixtures additionally require an existing `ffmpeg`. Use the Android CLI and Argent skills for current command help. This runner never creates or boots an emulator, installs SDKs, or alters browser cookies.

The runner also needs `aapt2` on PATH or `ANDROID_HOME`/`ANDROID_SDK_ROOT` pointing to the existing SDK. Use `android info` to resolve the installed SDK before `prepare`; Gradle succeeding through `local.properties` does not prove a separate Python subprocess has this selection. Set the variable in the owned command environment, not a shell profile, and do not install another SDK to repair an unset variable.

Use a new ignored output directory for each source/configuration revision:

```sh
mkdir -p captures/uat
chmod 700 captures/uat
python3 .github/scripts/uat.py prepare --output captures/uat/current-acceptance
python3 .github/scripts/uat.py start --build-record captures/uat/current-acceptance/build.json --flavor app --serial emulator-5554 --name app
python3 .github/scripts/uat.py instrument captures/uat/current-acceptance/app/run.json
python3 .github/scripts/uat.py reset captures/uat/current-acceptance/app/run.json
```

Preparation builds both app/test APKs, runs both unit variants and Spotless, then records source/configuration fingerprints and APK hashes. The fingerprint includes the root `.editorconfig`; changes to it invalidate earlier build records. The secret file contributes only to the aggregate fingerprint; its contents are never printed. Start verifies the installed package/version and clears application data. Device commands also verify installed APK bytes and use a nonblocking device lease. Both flavors share the package, so test them sequentially.

Every `start` stores the canonical acceptance-plan path and SHA-256 alongside its run snapshot. `verdict` reloads that file and blocks a missing or changed plan; legacy runs without a plan binding are blocked at verdict time. A custom plan must be passed to `start` for that flavor and to `finalize` below. Captures, logs and records remain available for historical diagnostics even when an old run cannot earn a verdict.

Instrumentation stops Argent's servers and clears app/test data before each attempt. **No concurrent UI automation.** `reset` then clears fake instrumentation state and launches a fresh real UAT session while retaining Chrome account cookies. Only the assigned device owner may run Argent or ADB actions.

For activity recreation, a rotated screen or unchanged `dumpsys activity top` `ACTIVITY` header is not sufficient evidence. In Android 16 AOSP, that header identifies a system-server ActivityRecord, while the nested `Local Activity` marker is derived from the client Activity object. Verify the target section, process lifetime and applicable device framework before comparing markers; different client markers in the same process establish different instances, while equal identity hashes do not prove the instance is unchanged. A missing or ambiguous marker leaves recreation **BLOCKED**. Keep authenticated dumps private and report only the comparison outcome, not marker values or account data. See [ActivityTaskManagerService](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android16-release/services/core/java/com/android/server/wm/ActivityTaskManagerService.java) and [Activity](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android16-release/core/java/android/app/Activity.java).

For cold external-entry or OAuth acceptance, verify the actual app-only task stack, resumed component and process identity. `reset` launches Welcome, so a subsequent `am start` is not proof of a cold task-root entry. Likewise, a successful `am kill` command is not proof of process death: observe that the old PID is absent before delivering a cold callback, then identify the new PID. Preserve the setup and endpoint when these prerequisites are unproved, and record `BLOCKED` rather than attributing a Back result to a product defect. If Launcher is the expected endpoint, establish actual HOME before the cold route; otherwise record the real prior surface. A finished app task returning to prior Settings is not Launcher proof. Never infer an endpoint from a screenshot filename or a transient Login screen as browser cancellation.

For a controlled cold OAuth error, open the original native Login from onboarding again after cancellation checks, then go HOME. Require the original Welcome/Login records to be `STOPPED` before the package-scoped process-death step, and verify both old-PID absence and the retained caller task before delivering the callback. Do not substitute force-stop after establishing that pending caller chain: destroying the caller can make standalone Login finish to HOME normally, which is not evidence about pending-media restoration. The first callback Cancel can reveal the original Login; inspect it before a second Cancel returns to onboarding.

Derive a cold entry's original saved root from the actual highlighted drawer row before testing restoration. A different root's grid is not restored-media proof. On gesture navigation, an ordinary one-finger edge swipe can invoke Android Back; prefer a visible drawer control or verified keyboard route. The project agent documents a device-specific single-pointer edge hold and swipe observed to open an unlocked drawer, with pointer-release verification. The previously used two-pointer Argent recipe has repeatedly left synthetic pointers down on the existing API 36 emulator. Follow the recovery guidance only with the required authorization, and record the journey `BLOCKED` if no safe route proves the transition.

On the existing API 36 Spark emulator, Argent 0.35.0 `gesture-pinch` also returned success while two synthetic pointers remained down. Its two-contact `gesture-custom` path shares the same transport and is not a proven safe substitute. Do not repeat either gesture merely to recover coverage; verify InputDispatcher after any multi-touch attempt, preserve the interrupted evidence, and mark the affected journey `BLOCKED` if no real, safe pinch path is established. The native release failure's cause remains unknown.

Dispatch a fresh `anitrend-uat` task when moving from a no-device preflight to live execution. An absolute assignment-level no-device restriction cannot be removed by a later steering message. A worker interruption is not user authorization to waive journeys: keep unexecuted paths `BLOCKED`, preserve the evidence and continue the remaining scope with an explicit device-ownership grant.

For real IME acceptance, inspect whether the installed keyboard is docked, floating or a stylus toolbar. Floating/handwriting input does not prove docked inset behavior. On the existing API 36 Gboard, temporarily disabling **Settings > Write in text fields > Use stylus to write in text fields** exposes docked QWERTY. Record the original switch and Android **Show on-screen keyboard** setting before changing them, restore both after the flavor matrix, and never replace the IME or fabricate insets to obtain a pass.

Before a native mid-list/body gesture, establish a genuinely scrolled state from visible content and fresh bounds. A downward drag starting on top-level tabs or a body already at its top can legitimately reach the sheet's dismissal guard. A gesture that exhausts the child's remaining scroll range can also legitimately hand its remainder to the native sheet. To test premature interception, use bounded, momentum-free motion that leaves content away from its top, then compare body movement with native chrome. Do not patch normal boundary handoff. A clipped field rectangle alone does not establish an internal scroll range or an unreachable draft tail. Confirm text and terminal selection separately, and leave an unproven touch path `BLOCKED` rather than inventing a pass or layout fix.

Qualify the touch region before diagnosing an unreachable editor: measure the current body viewport against the native header, pinned footer, IME and system-gesture exclusions. Do not reuse a previous run's fixed edge coordinate. If an edge drag does not establish body movement, use one bounded interior body drag away from actions and links, then inspect fresh pixels and field bounds. Recipient chrome at the top can leave the input below a scrollable viewport without giving the input zero height.

Prove actual input scrolling, the full draft and terminal caret above the real keyboard separately from Preview. If a correctly scoped touch resolves an earlier failed attempt without a source change, retain that attempt and its producers and state the corrected diagnosis. FAIL is sticky in the runner: use a new build-bound run and repeat its required scope for passing acceptance. Do not append PASS to a failed run, turn a geometry correction into a production workaround or silently rewrite history.

After interrupted or partial text entry, inspect the editor's actual value before continuing. Do not blindly retype the whole draft, duplicate its suffix or treat a tool's successful return as proof that every character reached the application.

Argent's Android keyboard action uses `adb input text`; its returned key count is not a delivery receipt, and `delayMs` does not pace that transport. In the verified API 36 setup, a long command returned successfully after about ten seconds with only a prefix entered. Event expiry is an inference, not an observed application text limit. Preserve that attempt, then continue from the actual value in fresh small batches with exact readback after each batch. Batches of at most 32 characters completed the checked 443-character Account draft; do not count a partial prefix as complete input or silently replace the draft.

For long native forms containing a nested editor, establish the outer form's actual end before declaring optional controls absent. Inspect a fresh screenshot/tree, compare the real account configuration, and use a bounded gutter gesture outside the editor and system edge to move the outer content. A gesture consumed by Notes proves neither the outer end nor missing advanced/custom controls. Keep configured values unchanged unless remote mutation is explicitly authorized.

For nested date dialogs, test both calendar and numeric modes with the actual docked IME, including a staged date retained through recreation and Keep editing. After Apply and Cancel, inspect the parent form and operate it again. Check the native sheet position and focused window when it becomes invisible: Compose focus relocation can dispatch touch-classified nested scroll while the parent window is inactive. A visible child picker or retained background semantics alone does not prove parent recovery.

Distinguish Compose field focus, native window focus, visible IME and the current served input connection. A global `mInputShown=true` does not identify the picker receiving hardware keys. Native key-entry regressions require the focused picker view to be active in `InputMethodManager` and accepting text; assert the resulting raw `SemanticsProperties.InputText` before Apply, then the exact localized full date and selected state afterward. `EditableText` includes visual transformations. Keep real key events and the existing timeout bounds rather than substituting semantic text replacement or retrying an unchanged input into success.

Before dialog Back, require the expected modal in the focused native application window, not just visible Compose semantics. Compose virtual accessibility providers do not implement the platform text-search hook, so a focused-window verifier must inspect child nodes directly within the target package instead of relying on `findAccessibilityNodeInfosByText`. Recycle acquired nodes/windows and restore temporary `UiAutomation` service flags on both success and failure. A verifier's unsupported lookup is a harness failure, not evidence that the visible app dialog is missing.

During live IME testing, inspect the actual foreground after each Back action rather than assuming a fixed number hides the keyboard and opens a guard. Back may be consumed by the IME transition or reach the dirty form's confirmation. Preserve unresolved attempts, require a settled non-IME window before testing its Back boundary, and operate the restored editor after Keep. An `EditorInfo.initialSelStart` sample is not the current selection: exact subsequent terminal typing can prove caret retention without treating a stale connection-creation value as live state.

If recreation or Preview leaves the editor unfocused, first establish a known interior caret position and exact synthetic draft before the transition. Stop Argent's device server, use a one-shot UiAutomator accessibility dump to verify keyboard Tab has focused the actual editor without a pointer tap, then type a synthetic marker and compare its exact insertion offset and surrounding text. Keep raw accessibility output private. Restart Argent only after UiAutomator releases the device. If focus or the insertion offset cannot be verified, record selection retention as blocked rather than inferring it from unchanged text.

On the API 36 test device, `uiautomator events --help` started an event stream instead of displaying help. Use `uiautomator help` for usage. Accessibility events can contain private text: if an event stream is necessary, filter it on the device before transport and retain only approved numeric or boolean evidence. A host-side timeout may leave the device pipeline running; track and stop only verified owned processes and confirm they exited.

For Compose multiline editors, ordinary hardware Tab inserts a tab character rather than moving focus. If the editor is already focused, use Shift+Tab to traverse backward and then verify a subsequent Tab return with the independent focus check. Account for every literal tab actually inserted into the synthetic draft; unchanged text or three Tab key events alone do not prove traversal.

For the recreated external-share form, inspect native sheet bounds and keyboard focus after each Tab without tapping the editor. A visible first frame and retained semantics do not prove the sheet stayed in the viewport: focus relocation can start a later native drag. Verify an exact insertion at the retained caret. Use platform mouse-wheel events in both directions from a genuinely scrolled body and compare child movement with native sheet bounds; it must not leave the sheet displaced. Then use a real touch drag to reach the dirty dismissal guard. Stop Argent before one-shot UiAutomator dumps. If a loop fails, account for every key already sent; a missing final loop message does not mean no input occurred.

On API 36, after resolving a safe interior body point `X,Y` and confirming scroll room in both directions, use `adb -s "$SERIAL" shell input mouse scroll "$X" "$Y" --axis VSCROLL,-2` followed by the same command with `VSCROLL,1`. Compare a visible child anchor and the native sheet's bounds before and after each event. These injected mouse events prove that device path, not a physical mouse or every Android release.

Native physical-click regressions must synchronize actual child dismissal and the parent's focused, expanded, layout-ready window. Compose idleness and semantic visibility alone do not settle native sheet motion. Resolve window coordinates when input is injected, not before Espresso resolves its native root; keep lifecycle, real IME and dirty-draft assertions intact instead of adding sleeps, retries or larger timeouts. For Compose targets, map live `boundsInRoot` through the owning native Compose content view's screen origin in that focused window. Public `AbstractComposeView` covers both app ComposeViews and Material3 DialogLayout. Do not mix cached Compose `boundsInWindow` with independently sampled decor offsets across IME/window relayout.

For native handle input, resolve the current registered handle's visible bounds and keep the gesture below the actual status-bar exclusion. The native `design_bottom_sheet` rectangle can include system-bar padding; its top plus a guessed offset is not the visible handle. Physical regressions inside a Compose host use the actual content child's screen origin. If Notification Shade gains focus, preserve that attempt, close the shade and correct the input geometry before interpreting later no-focus failures as application behavior.

## Recover only the owned environment

Keep original producer files and a run/verdict snapshot before resuming an interrupted or blocked attempt. A worker interruption never waives unfinished journeys. Finish independent local/offline paths while a service is unavailable; an error screen is not positive-path acceptance.

- If formatted `describe` or `await-ui-element` retains an old loading/page state while a current PNG shows other content, obtain a fresh `ui-tree` and compare its actual frames with the PNG. Preserve the unsatisfied wait; do not retap completed navigation merely to make a cached check pass. Refresh only the owned Argent server when needed; a refresh return alone proves neither fresh state nor an app defect. Do not change the application to accommodate a transport artifact.
- `await-screen-idle` waits for stable accessibility content, not a completed network response or guaranteed pixels. Confirm the intended foreground and read the PNG; retain transitional/loading frames separately from settled content rather than calling a stable skeleton positive-content proof.
- Before attributing missing glyphs or clipping from an inline scaled preview, inspect lossless, unscaled crops of the exact original PNG. Derive crop bounds from that frame's dimensions and view bounds, keep the original file/hash and crop coordinates, and inspect separate regions sequentially. A transformed preview or inspection error is not an application-rendering failure when the source pixels contain the complete text. Preserve any earlier attempt and append the corrected attribution; do not add redraw, overscroll or hardware workarounds for a display-only artifact.
- If `describe` works after an emulator restart but gestures fail, inspect the emulator's actual gRPC listener, authentication mode and discovery metadata before restarting again. A working ADB connection does not establish the separate gesture transport. On the verified Argent 0.28.0 / emulator 37.2.12 setup, localhost `-grpc 8554 -grpc-use-token` restored gestures; explicitly enabling JWT instead produced `Unauthenticated: Missing the 'authorization' header`. Preserve authentication, keep discovery credentials private, and use current tool help rather than disabling security or treating these version-specific flags as universal.
- Retain the complete owned emulator launch arguments with its service/PID/serial in the ignored recovery audit, not just GPU and DNS summaries. Preserve the existing approved headless and crash-reporting flags. On the verified emulator37.2.12 setup, omitting the original `-crash-report-mode never` exposed a previous-crash consent dialog before guest boot; restoring the original `-no-metrics -crash-report-mode never` configuration booted the same AVD without wiping data or sending a report. Inspect bounded startup facts or the launch-argument annotation, not raw crash-memory annotation dumps. These are version-specific recovery facts, not permission to install another emulator or change another worker's configuration.
- Start a fresh Argent server with `argent server start --detach --port 0`, retaining its connection output privately, or use an owned long-lived supervisor. A foreground server started inside a finite command timeout dies with that command. Drain only the assigned device's services before replacing stale transport state; do not disrupt another worker's device.
- Before resuming UAT, require one actual gesture on a freshly resolved harmless control, inspect the resulting pixels, and register an owned screenshot/log pair. A server health response or successful `describe` alone is not recovery proof. Preserve the interrupted attempt, original data epoch and settings; emulator exit without owned application crash evidence is an environment interruption, not an attributed app defect.
- For emulator DNS errors, distinguish device resolution from a fresh query to the host's configured resolver; a host cache hit alone is insufficient. Record actual resolver configuration, network state and errors. One owned WiFi/data cycle followed by an explicit retry is a bounded recovery, not permission for blind retries.
- If the emulator path remains broken while its configured host resolver answers, preserve data/cookies and gracefully stop/restart **the same AVD** with its proven flags and `-dns-server` set to that existing resolver. Do not create/wipe an AVD, clear Chrome, change host/VPN/global DNS or add an app-network fallback. See [Configure emulator DNS settings](https://developer.android.com/studio/run/emulator-networking-dns).
- Resume positive coverage only after observing real application responses and the intended foreground content. Keep the earlier outage/partial record distinct; transport recovery alone does not pass a journey.

## Execute the real journeys

Use Argent to inspect and operate the actual app. Resolve controls from fresh trees, but do not mistake occluded background nodes for the active surface. Capture each meaningful checkpoint, read the PNG immediately, and inspect the application log before recording a verdict:

Duplicate labels can belong to different layers: `Series Reviews` names both a drawer destination and an obscured Media tab. Resolve the foreground drawer row by its actual ancestor or bounds, then verify the destination chrome. A first exact-label match can merely close the drawer; an unchanged background surface is not successful navigation.

For review-author journeys, require the reader heading and Close control immediately before selecting its author. The current reader's author name is display text; its independent 48dp avatar button owns navigation. Verify the actual Profile chrome, exact service-owned user identity and reader dismissal before recreating. Downward reader gestures can dismiss the sheet and expose a same-name label in the underlying list. Preserve that driver attempt; do not mistake recreating the list and then leaving its caller for an author-return failure.

Enumerate the actual visible category set, including horizontally off-screen tabs, before treating a category journey as complete. For example, profile favourites include Studios beyond Staff; a fixed four-category assumption is not coverage of "remaining categories".

```sh
python3 .github/scripts/uat.py capture captures/uat/current-acceptance/app/run.json account-draft
python3 .github/scripts/uat.py log captures/uat/current-acceptance/app/run.json account-draft
```

New `capture` checkpoints stream the selected device's real `adb exec-out screencap -p` PNG into the run directory. The runner validates the PNG before publishing it, preserves existing evidence names and records the capture backend and its startup SHA-256. It refuses to publish if its file changes after startup or during capture. Earlier checkpoints retain their original provenance. A screenshot still needs actual visual review and an owned process log before it can support a PASS.

On an ARM host without an x86 binfmt handler, an existing build-bound run can use native Python and a verified compatible native ADB server for `capture`, `log`, `record`, `verdict` and `finalize`. This does not make the x86 Android build tools available. Do not alter the host's binfmt configuration or run a data-clearing command merely to recover evidence capture.

Current log checkpoints bind the application PID, own UID, kernel process-start ticks and a device-clock lower bound. The producer filters recycled-PID history before checking fatal markers and retains genuine owned postmortem failures. Unverifiable ownership produces a retained `diagnostic-log`, not passing application evidence. Never clear logcat or delete the earlier contaminated output to manufacture a clean result.

Credential sanitization is not account-data redaction: HTTP checkpoints may still contain authenticated responses. Preserve the original files and hashes, but keep response payloads out of transcript output. Inspect narrow process, lifecycle and error markers. Perform required identity/membership comparisons privately and report only the necessary verdict and aggregate counts; retain detailed audits in the ignored evidence directory with restricted permissions.

Complete membership checks need the complete authenticated response for the active owner/query, not a truncated HTTP prefix, a profile statistic, an anonymous replacement or matching row counts. Compare distinct entry/media identities and each entry's owner, status, score and progress with the full loaded snapshot and rendered membership. Custom-list duplicates in the transport are not duplicate rendered entries. Prove cached owner revisits before using an explicit refresh to obtain separate fresh-service evidence.

When normal diagnostics truncate a large response, a verified debuggable APK may be inspected through a temporary owned loopback JDWP forward. Read only the necessary typed DTO and active subscribed ViewModel fields. A source breakpoint at the collection mapper can expose the actual parsed authenticated receiver before normalization; resolve it through visible local-variable metadata rather than guessed argument slots. Preserve observer source/class hashes, source/APK/query identity, PID/UID/start ticks and the selected-field schema. Never invoke target methods, write target values, dump the heap or read credentials. Resume/dispose the debugger and remove only its owned forward before continuing UI actions. A missing method-entry event proves neither that no request occurred nor that cached data supplied the result. Debugger-assisted inspection does not establish uninstrumented timing or performance.

An active StateFlow collector or a bound detail section does not establish the foreground: Character and Staff destinations collect multiple models while other sections are hidden. Bind the exact resource, media type and filter query to the selected tab and current pixels before interpreting an observer snapshot. A settled accepted/rendered snapshot corroborates membership; it does not replace the independent service stream, visible group boundaries or untouched Back/recreation anchors.

Use `fixtures RUN` after a reset to generate and install real deterministic image/GIF/video files for the production viewers. The command prints their scalar file URIs. Real service selection remains a separate journey.

For looping GIFs, compare actual displayed frame counters or changing content inside the image viewport, not only whole-screenshot hashes. Two equal samples can show a repeated loop phase. Verify that the fixture contains distinct frames, retain the original samples and take one bounded non-periodic sample pair before diagnosing a freeze. Do not restart the viewer or keep resampling until green; an unproved or failing animation path must remain explicit.

Record a result only after observing the complete selected Given/When/Then outcome. `record RUN JOURNEY --status PASS --observation TEXT --evidence SCREEN.png CHECKPOINT.log --reviewed` stores reviewed evidence from the runner's actual capture/log registry. Each checkpoint pair belongs to one journey and its data epoch. Record completed journeys before resetting data; generated fixtures and instrumentation output cannot masquerade as live checkpoints. `FAIL` records an observed mismatch; `BLOCKED` records a missing prerequisite or unexecuted path. Preserve failed attempts instead of replacing logs or screenshots.

`record PASS` rejects another passing journey's checkpoint references immediately and requires both reviewed runner capture and log proof. Before any later data reset, run `verdict RUN` and resolve all evidence-provenance blocks while that epoch is still current; pending OAuth or a real missing fixture remains a separate blocker.

Do not drop an essential shared reference to keep a PASS. If an older-epoch journey lacks valid unique evidence for any plan clause, re-execute the entire affected journey at the current epoch with dedicated checkpoints and append a new result. Do not relabel old epochs, combine partial cross-epoch chains, rewrite attempts/checkpoints or fabricate a new producer by copying a file.

Exclusions require the current user's explicit approval, supplied at `start` through `--exclude`, `--approval` and `--exclusion-reason`. Catalog history does not grant a future waiver. Excluded journeys stay excluded, never passed. Never paste a credential into a command, prompt, observation or evidence file. Public activity and message testing remains draft-only unless the current user explicitly changes that boundary.

## Decide and restore

```sh
python3 .github/scripts/uat.py verdict captures/uat/current-acceptance/app/run.json
python3 .github/scripts/uat.py verdict captures/uat/current-acceptance/github/run.json
python3 .github/scripts/test_uat.py
python3 .github/scripts/uat.py finalize \
  --build-record captures/uat/current-acceptance/build.json \
  --runs captures/uat/current-acceptance/app/run.json \
         captures/uat/current-acceptance/github/run.json
```

Each `verdict RUN` is explicitly scoped to that run's selected journeys and flavor; it is not overall readiness. It checks current source/plan/APK identity, selected-scope completeness, original instrumentation output, reviewed checkpoint provenance/integrity, failures and run-specific exclusion approvals. An observed journey or instrumentation `FAIL` remains in its attempts and prevents the run from passing, even after a later passing attempt. Resolve its cause and start a new build-bound run instead of hiding it. Run verdicts are `PASS`, `PASS_WITH_APPROVED_EXCLUSIONS`, `FAIL` or `BLOCKED`.

`finalize` derives required journeys separately for App and GitHub from the current plan and requires exactly one run for each flavor. Every currently applicable journey must be `PASS` or have a valid exclusion approval in its own run; therefore a passing per-run subset cannot stand in for omitted journeys or the other flavor. It also requires both runs to match the supplied build, source, current plan path/hash and flavor APKs, and refuses any per-run `FAIL` or `BLOCKED`. It writes `final-verdict.json` beside `build.json`; `PASS_WITH_APPROVED_EXCLUSIONS` reports accepted exclusions without relabeling them as passes.

With a custom catalog, pass the same `--plan PATH` to both `start` commands and to `finalize --plan PATH`. The default finalization plan is `docs/uat/journeys.json`.

The current PR/develop workflow runs normal Gradle tests and Spotless, not authenticated device journeys. Its green status is not UAT acceptance. The Python regression suite checks the evidence gate itself; it also does not replace the app flows. Overall readiness requires a successful `finalize` result and the current user's scope/exception review.

Run both flavor workflows sequentially, then obtain both scoped run verdicts and use the `finalize` command above once. Restore locale, font scale, rotation, IME settings and all approved reversible test data. Clear app/test state after instrumentation, remove only owned temporary device fixtures/exports, preserve local audit files, and stop only the emulator this task owns. Do not claim Layoutlib, release/R8, another API level or physical-device acceptance from this emulator run.
