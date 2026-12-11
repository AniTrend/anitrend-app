# AniTrend Agent Notes

## Architecture and module boundaries
- Real Gradle project is single-module `:app` (`settings.gradle.kts`); `app-compose/` exists in repo but is a stale, excluded build-output directory, not a module. Do not include it in the build.
- App build logic is centralized in `buildSrc` via plugin `com.mxt.anitrend.plugin` (`app/build.gradle.kts`); prefer changing `buildSrc/src/main/java/com/mxt/anitrend/buildsrc/components/*` over adding ad-hoc module config.
- Product flavors are `app` and `github` (`app/src/app/`, `app/src/github/`); the `github` flavor adds a `-github` version suffix and has its own manifest/service surface. Preserve flavor behavior when editing build logic.
- Read current toolchain versions from `gradle/wrapper/gradle-wrapper.properties` (Gradle), `gradle/libs.versions.toml` (`gradle-plugin` for AGP and `jetbrains-kotlin` for Kotlin), and `.java-version` (JDK). SDK levels and Java/Kotlin targets are centralized under `buildSrc/src/main/java/com/mxt/anitrend/buildsrc/components/`. Do not conflate Gradle, AGP and Kotlin or change configured versions as cleanup.
- View Binding is enabled and Data Binding is disabled. Legacy KAPT remains in use alongside ObjectBox, GraphQL code generation, Kotlinx serialization, parcelize, and Spotless; do not opportunistically migrate to KSP.
- `app/.config/configuration.properties` is committed configuration. Secrets and signing properties are local or CI-provisioned and must never be committed.

## GraphQL migration state
- GraphQL is codegen-first: schema + operations live in `app/src/main/graphql/**`.
- Generated operation API package is `com.mxt.anitrend.graphql.generated` (configured in `GraphQLComponents.kt`), using Kotlinx serialization.
- Use typed generated requests (`SomeOperation.request(...)` / `GraphQLRequest<...>`); do not reintroduce removed legacy patterns `@GraphQuery`, `QueryContainerBuilder`, or `RequestHandler` in new work.
- `KeyUtil.*_REQ` request routing still exists (for example in `StaffPageAdapter`, `CharacterPageAdapter`, and `MediaFormatViewModel`); do not add new `KeyUtil.*_REQ` routing and migrate existing routing when touched.
- GraphQL list input variables that are semantically absent must be passed as `null`, not an empty list. Empty lists are treated by the AniList backend as real filter/search input and can produce no results, as seen around `MediaBrowseFragment` and its ViewModel.
- Avoid nullable list item types for GraphQL filters unless the schema or business rule explicitly requires nullable elements. Prefer `List<T>?` over `List<T?>?` for values such as genres or tags, because lists like `["value", null, null]` are not meaningful backend input.
- The unit-test workflow checks out retrofit-graphql branch `0.12.1`, while the catalog pins the runtime/API at `0.13.0`. Current Gradle files do not prove that checkout is consumed, so treat this as an unverified or unused CI checkout/version mismatch, not as proof that CI builds against `0.12.1`.

## Build and verification commands
- Fast local verification after code changes:
  - `./gradlew :app:compileAppDebugKotlin :app:assembleAppDebug --no-daemon`
  - Run `bash .github/scripts/setup-config.sh` first when `app/.config/secrets.properties` is absent.
- Flavor APK builds:
  - `./gradlew :app:assembleAppDebug`
  - `./gradlew :app:assembleGithubDebug`


## Mandatory user acceptance testing
- No added or changed functionality may be accepted on unit tests, compilation, or instrumentation alone. UAT must exercise the current app's impacted user journeys and adjacent regressions before a completion or readiness claim.
- Define the change's acceptance scope before implementation, using Given/When/Then outcomes for happy paths, validation/errors, recovery, empty/loading/content states, and relevant Back, recreation, permission and accessibility behavior. Use `docs/uat/journeys.json` as the regression catalog, not as permission to silently omit affected paths.
- Read `docs/uat/README.md` and use `.github/scripts/uat.py` for repeatable build identity, fresh-data runs, screenshots, process logs, instrumentation results and verdicts. The `anitrend-uat` skill and project-local `.omp/agents/anitrend-uat.md` agent provide the execution workflow.
- Shared behavior changes require App and GitHub coverage. Flavor-only changes require their actual variant and the other flavor's exclusion/gate regression. Both flavors use `com.mxt.anitrend`, so verify the installed version and APK identity for every run; never assume simultaneous installations.
- Reuse an existing AVD or device. Do not create an emulator without explicit user authorization. Clear only the application/test data for unique runs, preserve browser account cookies, and give one worker exclusive device ownership. Stop Argent's device servers before instrumentation; do not drive UI while instrumentation owns UiAutomation.
- Run complete affected test classes, not individual methods. Shared startup, navigation or application-wide cutovers also require complete current-source instrumentation suites for both flavors. Parse declared/completed cases, failures and explicit flavor-only skips; an ADB exit code of zero or a partial run is not a pass.
- UAT evidence must identify source/configuration, APK, flavor, device/API, initial state, actions, expected/observed outcomes, reviewed screenshots and sanitized application logs. Keep raw evidence in the git-ignored `captures/` directory. Rebuild and recheck affected acceptance after behavior changes; old screenshots and unit mocks do not prove a changed live path.
- Bind each run to the current acceptance plan. A scoped per-run verdict is not overall readiness: use the runner's `finalize` command to require complete current-plan App and GitHub coverage against the same build. Changed or missing plans, omitted journeys and a missing flavor block acceptance.
- Record `PASS`, `FAIL`, `BLOCKED` and `EXCLUDED` distinctly. Only a current explicit user approval can exclude a required journey, and the result remains an exclusion, never a tested pass. Missing credentials, unavailable services, unexecuted paths, unexpected skips and unresolved consumer-visible findings prevent an unqualified acceptance claim.
- Grouped-collection UAT must compare actual service role-scoped identities with visible header membership, not just header counts. Run the early semantic gate in `docs/uat/README.md` before long navigation journeys; backend order and accumulated pages may interleave roles.
- Test accounts and destructive actions require explicit scope. Do not send, post, like, follow, edit or delete remote data merely to obtain coverage. Draft-only authorization stays draft-only; approved reversible private fixtures must be restored and their cleanup verified.
- For tooling/docs-only changes, exercise the changed command, agent discovery or acceptance gate itself. Do not substitute static review for that smoke check or boot an unrelated emulator.

## CI scope and release gotchas
- PR/develop unit CI (`android-unit-test.yaml`) currently requests JDK 25 Temurin despite its step label saying JDK 21, and executes `./gradlew :app:spotlessCheck --stacktrace` and `./gradlew test --stacktrace`. It does not separately assemble APKs or execute UAT; a green unit workflow is not acceptance evidence.
- Tag release CI (`android-build.yaml`) builds release APKs through Fastlane via `bash .github/scripts/fastlane.sh` and uploads them to the GitHub release. Do not claim CI globally never assembles; scope any claim to the workflow in question.
- CI always runs `bash .github/scripts/validate-changelogs.sh`; any file in `fastlane/metadata/android/en-GB/changelogs/*.txt` must be `<= 500` chars.
- Fastlane lanes live in `fastlane/Fastfile`: `verify`, `build`, `submit_beta`, `submit_prod`, and `deploy`.
- Version metadata is automated by workflow `version-updater.yml` on branch `platform/update-version-meta-data`, targeting `develop`; check that branch/PR before manual version-file edits. Version data lives in `gradle/version.properties`.
- The experience refresh's minimum Android API is 24. Keep the centralized build, `app/.meta/version.json` and version-update workflow producer aligned; do not reinstate historical API 21/23 values or change the floor as cleanup.

## Dependency and build-edit conventions
- Use version catalog aliases from `gradle/libs.versions.toml`; do not hardcode dependency coordinates in module build files.
- Keep current toolchain choices unless asked explicitly: AGP/Kotlin/JVM levels, KAPT (do not opportunistically migrate to KSP), ObjectBox/DataBinding compatibility settings.

## ViewModel-first architecture (new and refactored UI)

### Default direction
- `ViewModel` owns loading, parsing, filtering, and state. Activities, Fragments, and Custom Views observe and render.
- New ViewModels extend `androidx.lifecycle.ViewModel` directly. Do not
  reintroduce the deleted legacy base-class wiring.
- Production collections use Compose lazy lists, grids, and pagers inside existing XML/View activity and fragment shells. Navigation remains AndroidX Navigation 2.9.8; Navigation 3 is not active. See `docs/architecture/compose-migration-inventory.md` for the collection cutover and verification history.
- Navigation 2 drawer stacks use `NavigationAnchorFragment` as permanent initial infrastructure so every user-facing root can be saved with its full caller chain. Seed the configured root above that anchor before startup observers or ingress can push another destination, and never expose the anchor through root Back. Do not use Anime or another real root as the excluded save boundary, infer the active stack from drawer highlighting, or disable ordinary pushed restoration to compensate for cross-root aliases.

### Coexistence with legacy
- `CommonActivity` is the current Koin `activityScope` shell for activities. Existing presenter dependencies are compatibility debt that must not be expanded.
- The former direct-ViewModel activity precedents now live in Navigation 2 destinations such as `LoggingFragment`, `StudioFragment`, `ProfileFragment`, `MediaFragment`, `CharacterFragment`, and `StaffFragment`. `CommonActivity` remains the legacy main-shell boundary, not a reason to expand presenters.
- Do not add new presenter usage. Presenters are legacy-only and should be removed during refactors instead of being carried forward.
- When presenter dependencies still exist during legacy cleanup, inject the required presenter explicitly at the usage site with `by inject<T>()` rather than relying on removed base-class presenter wiring.

### Feature shape
- **Local feature** (app-local data, no API/domain layer): `UI -> ViewModel -> local collaborators` (e.g. `LoggingFragment`, settings screens).
- **Domain feature** (API-backed, needs business logic): `UI -> ViewModel -> interactor/use case -> repository/data source`. Only required when a real domain boundary exists; do not force this for every screen.

### State and testing
- New ViewModel state surfaces use `StateFlow` by default. `SharedFlow` is reserved for explicit one-shot UI feedback, such as review submission feedback, never committed business state. `LiveData` is acceptable for screens already using it.
- Inject dispatchers into new ViewModels for testability. Keep `lifecycleScope` usage in activities limited to UI-bound launches and observation glue.
- Parsing, filtering, state reduction, and metadata assembly must be unit-testable outside the activity.

### Custom views
- Custom views remain view-only. They must not own a ViewModel or initiate data loading. Activities/Fragments observe the ViewModel and push data into custom views.

### Reference
- See `docs/superpowers/specs/2026-07-19-viewmodel-first-architecture-modernization-design.md` for the design spec and migration strategy. `LoggingFragment` and `LoggingViewModel` are the current local-feature precedent; older `LoggingActivity` references are historical.

## State synchronisation and mutation architecture

The full specification lives at `docs/architecture/state-synchronization-and-mutation-refactor.md`. It is a proposed specification: the rules below are mandatory for new and refactored code in migrated domains (feed, comments, likes, replies, media-list entries) only. Do not assume the entire repository is migrated or that the specification is complete.

### Canonical stores
- Each migrated domain has one canonical store as the exclusive mutable owner of committed entity state. Repositories commit successful mutation responses into stores; ViewModels observe store state.
- Do not introduce repository `SharedFlow` mutation events (`mutationEvents`); the pattern appears only in the proposed specification and has no current main-source symbol. Business state must live in observable store or ViewModel state, not transient event streams.
- Do not create one generic global store. Stores are domain-specific (`FeedStore`, `MediaListStore`).

### Render-only collection cells and widgets
- Lazy cells and custom views must not resolve repositories or any Koin business dependency.
- Render immutable item state and forward actions through callbacks. Do not launch business coroutines from collection cells or widgets.
- Legacy entity equality often compares IDs only. Snapshot every displayed field, including committed follow state, rather than relying on mutable entity fields to trigger rendering.

### Immutable Compose collections
- Use native Compose lazy lists/grids or pagers with immutable item snapshots. No submitted list or item may be mutated after submission.
- ViewModels own loaded result snapshots; renderers must not create a second canonical entity collection or append a replayed success state.
- Use stable domain IDs as keys, not `hashCode()`, object identity, or positions. Namespace heterogeneous keys by entity type, for example `"media:123"` and `"character:123"`.
- App-owned RecyclerView, NavigationView, ViewPager2, adapter/holder/section infrastructure, and the generic RecyclerViewAdapter have been retired. Do not reintroduce them.
- A manual paged collection has one append trigger, scoped query/page identity, ID-deduplicated snapshots, same-page explicit retry, and a terminal or duplicate-only append gate. Bridge actual lazy scroll state to native refresh boundaries; disable competing native bottom-load gestures.
- Compose collections inside native bottom sheets use nested-scroll interop so mid-list downward gestures scroll content rather than dragging or dismissing the sheet.
- When a native sheet opens a separate child dialog, its nested-scroll bridge must not move the unfocused parent during Compose focus/viewport animation. Preserve native scroll termination after focus loss. Exercise actual numeric date input with the docked IME, Apply/Cancel and Keep editing; retained semantics behind an invisible modal are not acceptance.

### Identity-only navigation
- Navigation destinations receive stable IDs and presentation-independent arguments, not complete mutable entities.
- Activity results must not return a complete application entity to synchronise another screen. Use identity-only or explicit user selections.
- Fresh media-list navigation must preserve explicit owner, media type and route origin instead of restoring incompatible drawer arguments. Both ROOT and PUSHED routes reject saved media-list entries; only ROOT applies root pop/save behavior. Other destinations retain their existing restoration policy.

### Per-resource mutation serialisation
- Mutations affecting the same logical resource execute sequentially via `MutationExecutor` with `ResourceKey`. Unrelated resources may run concurrently.
- Server-authoritative mutations by default: update state only after server success. Optimistic mutations are prohibited until a revision and rollback protocol is implemented and tested.
- Stale responses must be rejected using revision ordering; an older response must not overwrite newer committed state.
- Media-list identity includes the actual AniList `userId`. Canonical records, query snapshots, media indexes and deletion revisions must remain owner-scoped. Public-owner collections must not replace the viewer's detail/browse entry; unknown canonical state preserves the request owner's initial projection, while a committed deletion clears it. Collection read tokens and mutation revisions share the existing singleton `RequestSequence`.
- Clearing media-list state must invalidate loaded request-owned entries even when the canonical store was already empty. Preserve request ownership per loaded Browse item, not as one owner reassigned by the latest append; account invalidation must not resurrect a previous user's entry or wedge native paging.

### Reference
- See `docs/architecture/state-synchronization-and-mutation-refactor.md` for phase gates, prohibited patterns, and completion criteria.
- Historical RecyclerView renderer examples in that proposed specification do not override the current Compose collection rules above.

## Kotlin-first domain model migration
- The migration is proposed, not complete. See `docs/adr/2026-08-01-kotlin-first-domain-model-and-navigation.md` and its companion inventory `docs/adr/2026-08-01-kotlin-first-domain-model-inventory.md`.
- The legacy `com.mxt.anitrend.model.entity` tree is a compatibility boundary. The checked-in inventory is a 95-class snapshot from its generation time; the current legacy tree has 87 Kotlin files after deletions, and migration work must reconcile the inventory.
- Do not treat every entity as a domain model. Update the checked-in inventory with every model migration PR; the assigned target roles are proposed, not completed work.
- New domain values should be pure Kotlin and immutable. Persistence, remote, UI, framework/container, and navigation roles remain distinct; domain models must not import Android, ObjectBox, serialization frameworks, or presentation inheritance, and domain APIs must not expose generated GraphQL types.

## Material 3 design system
- `@DESIGN.md` is the app-wide M3 design system. It defines color tokens, typography hierarchy, spacing scale, component specs (bottom sheets, dialogs, cards, buttons, text fields, switches, sliders, chips, lists, navigation, custom views, loading), motion and feedback rules, and do's and don'ts.
- Consult `@DESIGN.md` before any UI/UX work: new screens, layout changes, component selection, styling, spacing, color usage, typography choices, dialog or sheet design, custom view creation, or any visual refactor.
- The manage list editor (`BottomSheetSeriesManage`) is the reference implementation of this design language. Future design passes must carry the same philosophy across the whole app.
- When a design decision changes (new component pattern, revised token usage, updated spacing convention), update `@DESIGN.md` in the same PR so it stays the source of truth.

## Branch, commit, and PR conventions
- Primary integration branch is `develop`. Branch prefixes in use: `feat/`, `fix/`, `chore/`, `refactor/`, `platform/`, `renovate/`, `translation/`.
- Commits follow conventional commits; common scopes include `ui`, `deps`, `architecture`, `navigation`, `skill`, `startup`, `config`, `media-browse`. Automation/platform version bot commits are the exception.
- Architecture PRs must document the fields required by `docs/architecture/pr-checklist.md`, including invariants, compatibility paths, tests, commands, limitations, follow-ups, and rollback.

## Test stack
- Unit tests: JUnit 4, coroutines test, Mockito.
- MockK and Koin test are instrumentation-scoped.
- Turbine is declared for androidTest but currently unused.
- Instrumentation uses AndroidX test core/runner/rules/ActivityScenario, Compose UI tests and Espresso for native/OS boundaries. Fragment-testing is declared but currently unused.
