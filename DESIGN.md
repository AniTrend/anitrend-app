# AniTrend Material 3 Design System

## Product decisions

AniTrend is an anime and manga tracking app for AniList. Decision order: comprehension, task efficiency, consistency, then expression. Preserve the dense hierarchy of artwork, identity and progress. Avoid ornamental shadows, gradients outside necessary artwork scrims, and nested cards around every row.

Application content uses Jetpack Compose Material 3 inside the retained Activity/Fragment and Navigation 2 hosts. Keep the existing drawer and top app bars. Do not introduce Navigation 3, a second navigation model, bottom action bars or a bottom-sheet drawer.

## Theme and native-shell boundary

`ui/designsystem/AniTrendTheme.kt` is the single Compose theme and authoritative palette. Production roots pass the observed stored mode explicitly. Isolated previews default deterministically to light and must not initialize the application graph, account state or network requests.

Compose construction never reads XML theme attributes, infers darkness from luminance, resolves device-name fonts, loads custom font resources or uses Koin. Unknown persisted theme values follow the established light default.

Retain light, dark and black/AMOLED modes. The brand primary is `#0A5CAA` in light and `#AAC7FF` in dark; the surfaces are `#F9F8FC` and `#131318`. These raw values live only in the theme implementation. Black keeps dark foregrounds and accents while blackening the existing background and surface/container roles.

The equivalent XML palettes (`AppThemeLightBase`, `AppThemeDarkBase`, `AppThemeBlack`) remain a compatibility boundary for native navigation and the top-toolbar shell. They are not runtime inputs to Compose. Native shell changes must preserve the same paired roles.

Use `MaterialTheme.colorScheme` throughout content:

- Pair `primary` with `onPrimary`, containers with their matching foregrounds, and corresponding secondary, tertiary and error roles.
- Use `surface`/`onSurface` for ordinary content and `onSurfaceVariant` for supporting content.
- Use `surfaceContainerLowest`, `surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh` and `surfaceContainerHighest` for necessary tonal grouping, not ornamental elevation.
- Use `outline` for meaningful control boundaries and `outlineVariant` for separators.
- Preserve inverse roles for inverse surfaces. Do not substitute arbitrary white icons or accent-colored text.
- Artwork overlays may use white text only with a sufficient dark scrim. Keep this exception out of ordinary controls and content.

## Typography, shapes and spacing

Use native `Typography()` with system sans-serif through `MaterialTheme.typography`. There is no condensed-font compatibility alias.

- In-content screen identity: `headlineSmall` with heading semantics.
- Section headings: `titleMedium` with heading semantics.
- Content, values and item titles: `bodyMedium`.
- Controls: `labelLarge`.
- Supporting text and captions: `bodySmall`.

Respect system font scaling. Allow wrapping where needed; do not preserve legacy measured text heights at the cost of clipping large text.

Native shapes are extraSmall 4dp, small 8dp, medium 16dp, large 24dp and extraLarge 28dp. Posters use medium, grouped surfaces large and sheets extraLarge. Fully rounded chips and buttons remain component choices.

Use 16dp screen/card insets, 8dp or 12dp within related groups and 24dp between major sections. Prefer direct rows and headers over layers of nested cards. Content is at most 1040dp wide; prose is at most 720dp wide. Adaptive poster grids retain a minimum tile width of 148dp. Do not add speculative navigation rails or extra panes.

## Navigation and categorical selection

Native top app bars remain. Secondary destinations have visible Back and available actions, but no duplicated toolbar title. Identity belongs in content. Drawer roots retain Menu; a pushed owner list is not a root list.

Preserve Back ordering: dismiss drawer or search first, then pop/navigateUp, with the existing external-task finish policy. Do not implement unconditional finish-as-Back.

Use visible single-select `FilterChip` controls with a checkmark and selected semantics for categorical sections and query presets. Use `LazyRow` for compact strips, `FlowRow` for small multi-select groups and an advanced sheet for large sets. Do not hide query selection in pager-backed tabs. Swipe paging is for onboarding and image browsing only.

`ui/format/EnumLabels.kt` is the context-specific resource mapping location for media type/format/status/season/source/list status, character role, staff language, media relation and sort. Keep actual GraphQL and persisted wire values unchanged. Unknown optional metadata is omitted; required labels use localized Unknown. Unknown is never invented as a query option. Never translate user/server-authored prose, names or arbitrary staff production-role descriptions.

Categorical resources require genuine English, Arabic, German, Spanish, French, Italian, Dutch, Polish, Portuguese and Swedish coverage. Reuse existing matching translations. Every touched resource has an immediate translator-facing comment; formatted resources use positional placeholders with documented meanings. English fallback or copied English is not completed translation.

## Components

### Sheets and dialogs

Use Compose M3 sheets, `AlertDialog` and date controls for application content. Retained Fragment sheet hosts may provide lifecycle and navigation infrastructure, not an embedded legacy content screen.

Forms open expanded. Body content scrolls above pinned task actions and respects the IME and navigation-bar insets. Do not let Save, Send or Cancel scroll away or become obscured. Native sheet hosts bridge real lazy scroll state using nested-scroll interop; a mid-list downward gesture scrolls content before dragging the sheet.

The manage editor's handle is a native Material `BottomSheetDragHandleView` hosted through Compose interop, with a 48dp target and the observed Compose outline color. Material registers that native handle for touch interception; a decorative Compose bar inside the nested-scrolling host is not a functional native drag handle. Keep native cancellation routed through the existing draft guard.

When a child date dialog owns window focus, the manage form does not forward focus-driven scroll or fling consumption into its inactive native parent. Native post-fling cleanup still runs. Applying or canceling either calendar or numeric input returns to a visible, interactive parent with the staged date and pinned actions intact.

Date dialogs put the field-context heading in the Material date picker's title slot. Do not add a second heading above its built-in header and squeeze the calendar body. Weekday labels and selected/today circles retain separate painted space at 200% text; calendar and numeric modes keep the same staged date and Apply/Cancel behavior.

Manage-list footer actions retain their natural label widths and wrap onto additional rows when needed. Existing-entry Cancel, Remove and Save, and new-entry Cancel and Add to list, remain separate reachable targets above a docked IME at 200% text; do not force equal-width columns or shrink labels.

Filter-sheet Reset, Cancel and Apply actions use natural label widths with independent 48dp targets and a wrapping trailing action group. Measure that group before allocating the scrollable options viewport. Neither radio-choice nor checklist sheets may fracture action words, cover their options, or drag the native host during a mid-list downward gesture.

Choose one inset owner per host: native-dialog resizing, the Material sheet or an explicit activity-root inset modifier. Shared content renderers respect that viewport instead of subtracting the IME again.

On API 30+, MainActivity does not natively pan or resize for the keyboard: each Compose destination owns its IME space. The API-qualified window-mode resource preserves older Android's existing adjustment. Native compatibility fitting must not subtract the IME before Compose subtracts it again, and focus must not pan pinned chrome into system bars.

Sheet header titles wrap within the space reserved between independent action targets. Expanded recipient-bound message sheets keep a concise native title and show the complete recipient identity in the scrollable body rather than repeating it in the pinned header. Other long header titles must not overlap Close or search, and both actions keep at least 48dp targets in LTR, RTL and 200% text.

Destructive confirmations use an error-role text action, with clear Cancel. Composer draft discard dialogs initially focus Keep editing so a repeated keyboard confirmation does not discard the draft. Draft changes remain staged until successful save; failed requests do not erase the draft. Changed, nonempty drafts require discard confirmation on explicit Back, dismissal or sheet drag.

Native cancellation must reach the draft/pending guard before the window is removed, not through a late hidden-state callback. An open discard confirmation remains visible across activity recreation until the user chooses Keep or Discard. Confirmed discard commits dismissal or navigation immediately; configuration recreation must not replay the discarded draft.

Canceling an expanded Compose composer's native dismissal restores its existing sheet to a visible, interactive expanded state, including Preview/Write and retained text/selection. Clearing only the confirmation flag is insufficient. The UI coroutine restoring the sheet belongs to the composer lifetime, not the transient confirmation dialog.

The activity-backed shared composer is expanded or dismissed, not parked collapsed behind the IME. Stable native collapsed/hidden boundaries use its existing dirty/submitting guard. Restore expansion after native hierarchy restoration and on Keep or canceled Back without treating restoration itself as a discard request.

In the shared composer, only a direct pointer drag may hand scrolling to the native sheet. Keyboard or accessibility focus relocation, mouse-wheel scrolling and trackpad panning stay within the Compose content. Child scrolling remains available, and native fling callbacks still terminate any active handoff.

### Buttons, fields and choices

Use `Button` for the primary action, `OutlinedButton` for an equally reachable alternative, and `TextButton` for lower-emphasis actions. Use M3 icon buttons with labels and at least 48dp targets.

Use `OutlinedTextField` or the shared composer core for input. Field labels, helper text and validation remain visible outside placeholders where context matters. Do not introduce raw EditText content.

Use `Switch` for boolean settings and `Slider` with an explicit value/range for numeric choices. Chips show selected state through both semantics and a visible mark, not color alone. Do not ship disabled promise rows or Coming soon controls.

Switch captions wrap within the width left after reserving the switch and an 8dp gap. Never let an unweighted caption consume the row and draw underneath the switch, including 200% text and RTL.

### Collections and state

Use `LazyColumn`, `LazyRow`, lazy grids and the permitted pagers with immutable item snapshots and stable domain-ID keys. Namespace heterogeneous keys by entity type. Never mutate a submitted list/item or create a renderer-owned canonical entity collection.

ViewModels own loading, filtering, formatting, paging and mutations. Cells render supplied state and forward callbacks. They do not resolve repositories/Koin business dependencies, start business coroutines, or clear pending mutation state using guessed timeouts.

Manual paging has one append trigger, query/page identity, ID deduplication, same-page explicit retry and terminal/duplicate-only append gates. Use Paging Compose only where the existing owner already exposes PagingData.

Compact collection cards reserve measured, separate space for metadata and rating/list-state badges. Keep badges in the content flow rather than painting them over text. Allow the card to grow at 200% text in LTR and RTL; do not shrink captions or estimate a fixed badge width.

Review lists beneath a retained native collapsing header attach nested-scroll interop at that host. Ordinary body gestures must move the header as needed and expose the complete final actions, not require a separate banner drag. Reusable or flat renderers accept the host modifier without allocating a native bridge globally. Disable native bottom-load gestures where the lazy collection already owns append requests.

Review sections bind a complete query-qualified immutable snapshot before activation, including request generation, errors and continuation. The canonical review store owns committed pages; the Fragment saves only viewport coordinates. Reject older cached completion generations before they change rows or append gates, and resolve reader membership against the same immutable query identity as the clicked row.

`ui/state/ScreenState.kt` contains presentation-only LoadingState, EmptyState and ErrorState composables, not a universal business-state model. Initial loading uses static, geometry-matched placeholders. Empty states explain the absence and offer useful actions; initial failures offer Retry. Refresh and append failures retain existing content and retry the failed request. Retained-content retry snackbars place the action on a separate line so long error messages remain readable. Optional detail-section failure does not replace the entire loaded screen.

### Markdown, composer and media

Markwon TextView through the shared `MarkdownText` wrapper is the sole embedded native content View. Production routes supply the configured renderer and navigation callbacks. Previews supply an isolated real renderer and deterministic text with inert callbacks, never a production graph or hidden empty fallback.

Ranking-card Markdown captions opt into `MarkdownText(selectable = false)` so a real caption touch activates the card instead of native text selection. Keep ordinary prose selectable and retain its configured link movement. Do not infer one global selection policy from the presence of a click callback. Verify actual caption input through its destination, not only a programmatic native `performClick()`.

Ranking-grid minimum cell width grows with the native font scale. Let adaptive columns reflow to preserve complete caption words and reachable actions at 200% text in LTR and RTL; do not retain narrow columns by shrinking or truncating text. Keep the finite viewport and native nested-scroll bridge.

The shared Compose composer core preserves draft text/selection and operation identity. Inline thread input keeps reply/edit context, multiline input and adjacent Send. Expanded posts/messages place identity, Write/Preview, shared-link controls and the editor in one scrollable body above pinned tools, edit Cancel and submit. The body owns a measured viewport; cap the expanded editor to that height so the body scrolls its context while the text field scrolls long content internally. A docked IME or 200% text must not collapse the input to zero height or move task actions below the keyboard. Notes remain part of their parent media-list draft transaction. Success alone clears or closes a remote draft.

Inline reply and recipient identity wraps in the available host width, including 200% text; a complete semantics label does not excuse clipped pixels. Inline toolbar Up and system Back protect changed nonempty drafts. Keep and dialog dismissal retain the draft and cancel destination exit; expanded-editor cancellation stays distinct from leaving the destination. Confirmed destination discard follows the original caller or cold-entry navigation policy.

The native composer host supplies one stable remaining-height measurement below its toolbar and divider. Do not use a zero-height weighted Compose child in the wrap-content bottom sheet: AT_MOST LinearLayout measurement can alternate between chrome-inclusive and remaining-height constraints, restarting focused-field relocation.

Inline and expanded composer footer actions wrap as a group when space is insufficient. Preserve 48dp formatting targets and each submit label's natural width instead of squeezing the primary action between tools. This applies to clean, loading, content and error states at default and 200% text in LTR and RTL.

Review-card Read More and vote controls use the full card width independently of the artwork/text column. Preserve natural labels and separate touch targets at default and 200% text in LTR and RTL; counts must not squeeze Read More into vertical fragments.

Use Compose zoom/pan for image/GIF viewing, compatible Media3 Compose UI for direct video, and Compose Canvas plus accessible textual summaries for charts. Preserve lifecycle/error/Back behavior and real values. YouTube remains the existing external URL action, not an embedded player or an upload feature.

Chart selection labels and values appear below the ring, with room to wrap at large text sizes. They must not overlap the chart or rely on fixed center dimensions; the chart and its selectable legend retain the same values and selection.

When multiple external links share a site name, show each actual destination beneath the site label so sighted and accessibility users can distinguish the links. Preserve each link's open and copy actions. Scale the link grid's minimum column width with font size so service names remain whole and destination text can wrap at 200% in LTR and RTL.

## Accessibility, motion and feedback

Use at least 48dp interactive targets, labeled meaningful icons, heading/selected/loading/disabled semantics and visible keyboard focus. Support RTL and 200% font scaling. Meaningful icons require at least 3:1 contrast against their surface and ordinary text 4.5:1 where applicable. Popup surfaces and foregrounds must remain paired in all three modes.

Profile statistic groups retain natural label/value widths and independent 48dp targets. Reflow complete cells when the available width is insufficient instead of splitting words inside fixed equal-width columns; preserve the existing count formatting and actions.
Profile overview identity preserves the complete user name beside a natural-width Follow action. At large text or narrow widths, wrap the action instead of splitting the name; retain its independent 48dp target.

Drawer avatar, identity and provider text use measured flow with a minimum header height, not overlapping fixed offsets. Media-card progress and rating controls wrap when their combined width is insufficient. Compact titles, progress, metadata and status/favourite footers reserve separate space rather than obscuring each other.

Honor reduced motion and system animation settings. Prefer static initial placeholders over ornamental loading motion. Never communicate state only through color.

Prefer local validation and inline feedback. Use Snackbar for appropriate screen-level feedback and Toast only for transient background events that need no decision. Pending actions prevent duplicates; committed state follows server success and canonical stores, not optimistic renderer mutation.

## Verification

Exercise actual UI surfaces and their errors, restoration, keyboard/IME, nested scrolling and Back behavior. Compilation and Compose instrumentation capture do not prove IDE preview rendering. Record actual Layoutlib diagnostics separately, including renderer limitations, and time-box preview-tooling investigations rather than changing unrelated tooling or masking failures.
