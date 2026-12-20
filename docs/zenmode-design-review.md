# Zen Mode · Android design review

**Decision requested** — approve a visual direction per screen. No changes to the Android app are included.

Keep the light-catching rim, cool glass, illustrated badges and full-screen nature photography. The biggest weakness is that a statistic, a preference and Begin all look like equally important glass rectangles. Give the timer and Begin a common surface. Reserve the brightest reflection for Begin. Keep purchases outside the focus and island views.

## Evidence and scope

I inspected the Compose activities, shared components, wallpaper and badge renderers, rank dialogs, session formatting, billing and widget layout. I inspected one live emulator frame of the Stone island and the four archived store screenshots. The store Home still shows a circular dial and the old Settings has two rows. The current code uses a three-column wheel and four settings rows. Use the code as the baseline and refresh store imagery separately after approval.

The Stone frame shows the right rock cropped at the edge, a clear separation between the switch and Close, and Home text faintly visible behind the island. The crop could reflect the current zoom or orbit. Check the default camera before treating that as a defect. Do not change the camera from this frame alone.

The rest of the findings are source observations and predicted layout risks. No session was started, no preferences changed and no purchase attempted. The design studies use sample data, existing posters, rank illustrations and a crop of the captured scene. They show representative list content and selected moments. Keep all current options, weekly history, progress data and supported interactions in production. A still preview cannot establish Android performance, accessible operation or motion quality.

## Findings by priority

Paths below are relative to `app/src/main/java/com/urbanmonk/zenmode/` except Android resources. **High** means a core action, access or trust is at risk. **Medium** means recurring friction. **Low** means polish or consistency.

### High

1. **Focus and exit** · `ui/ZenLockActivity.kt:300–375,391–445`, `service/ZenSessionService.kt:244`. The center stack and bottom panel measure independently. A 64sp timer has only 256dp after horizontal padding at 320dp width. A value like 23:59:59 may wrap, and a tall exit panel can cover the call message or timer. Reserve the bottom area first, measure the longest localized time, keep digits on one line and let decorative space shrink. Keep End early quiet but readable. The hold uses pointer input with no explicit accessible equivalent. Design and test an accessible way to perform the same deliberate 20-second hold with TalkBack and Switch Access. Any change to the gesture or enforcement requires separate approval. Preserve release behavior, cancellation and the streak consequence.
2. **Duration entry** · `ui/components/DurationWheelPicker.kt:39–42,68–88,132–155`, `ui/ScheduleActivity.kt:143–165`. Five 40dp rows put 30sp digits inside a fixed line box. Three 76dp columns plus two 8dp gaps require 244dp. The schedule card at 320dp leaves exactly 244dp after 44dp page and 32dp card padding. There is no width reserve. Size equal columns from available space, measure the line height, use three visible rows on short screens, and keep the selected band aligned. Give each column a unit, current value and accessible increment/decrement actions. Retain snap, ranges, haptics and validation. Show the actual invalid duration instead of a summary clamped to one minute.
3. **Rank dialogs** · `ui/RankViews.kt:237–294,317–369,380–436`. Non-scrolling columns with 360dp celebration, 300dp intro or 220dp notice artwork compete with translated copy and actions. Constrain art to remaining height, make copy scrollable, reserve safe space for Continue, Later or Start again. Keep the reveal order. Home can request Journey while a notice or celebration also qualifies after the intro (`ui/MainActivity.kt:231–251`). Reproduce that state and review a single-dialog queue separately before changing sequencing.
4. **Wallpaper cost and selection** · `ui/WallpaperActivity.kt:79–129`, `ui/wallpaper/VideoBackground.kt:45–93`, `ui/wallpaper/ZenWallpaper.kt:55–93`. The non-lazy grid requests every animation, including four video sources, potentially alongside the active page video. This is a decoder and battery risk, not a measured frame drop. Use a lazy adaptive grid and existing posters. Let the selected page show motion once, with a still fallback. Mark live options clearly. This changes preview behavior and needs approval. At 320dp the current three columns leave about 85dp each for a name and 9sp badge. Stack metadata, prefer two columns at phone widths and merge artwork, name, action and checked state into one accessible node.
5. **Purchase pressure** · `ui/RankViews.kt:148–165,410–436`, `ui/SettingsActivity.kt:124–133`. The loss warning and purchase card precede the ladder. The reset dialog places purchasing above starting again. Settings leads with purchase and still shows a chevron when the owned handler does nothing. Lead with earned progress and free recovery. Put a quiet protection details row after everyday choices, and present owned status without a false tap affordance. Any new preview route needs explicit approval.

### Medium

- **Home, setup and stats** · `ui/MainActivity.kt:253–398`, `ui/StatsCard.kt:73–164`. Rank, stats and a 200dp wheel precede Begin. The page scrolls, but the primary action may be below the fold. Pair duration with Begin. Separate the badge action “Visit Bodhi” from the row action “View journey” in semantics and feedback. Keep the one Settings destination for the sound/background summary. During setup, prioritize only outstanding permissions, preserving the reason for each. A no-op Begin still has click semantics. Expose disabled state and the reason. Keep the existing daily descriptions. Use a short empty message before the first completed session and show the full chart once data exists.
- **Bodhi** · `ui/MeditateActivity.kt:566–581,713–775`. Top-start and top-end overlays do not negotiate space. The switch uses 6dp vertical padding and the hint fades after 3.5 seconds. Use measured wrapping, 48dp targets, selected semantics and an accessible persistent description of scene actions. Keep overlay hit areas clear of orbit and pinch. Test both islands at default and maximum zoom. Compare the current window blur and the two in-session blur layers with a static tint on lower-powered devices. Preserve the engine lifetime and all model interactions.
- **Schedule** · `ui/ScheduleActivity.kt:170–253,285–320`. Three equal repeat choices can wrap unevenly. The cancel icon has a nominal 34dp surface before possible system touch expansion. Allow repeat options to stack, label each cancellation with its session time and keep a 48dp hit box. Preserve exact-alarm guidance, conditional reminders and the notification-to-start distinction. Keep time picker behavior.
- **Settings, Sound and Language** · `ui/SettingsActivity.kt:93–118,156–173`, `ui/SoundActivity.kt:87–113`, `ui/LanguageActivity.kt:75–117`. The pinned support cup can cover scrolling content at short heights. Put it in the flow or reserve its footprint. A small dot and brighter fill are weak selection cues. Use a check and selectable semantics. Sound already saves on tap and stops the preview on pause. Explain both selection and listening without suggesting a separate Save. Retain native names, translations, phone default and RTL alignment.
- **Shared contrast** · `ui/components/Glass.kt:29–54`, `ui/wallpaper/PhotoBackground.kt:85–104`. The white gradient lightens bright photographs further. As a stress case, faint #A6AEBC on a final neutral #7E7E7E is about 1.82:1. On #3C3C3C it reaches 4.94:1. These are computed swatches, not sampled frames. Darken the local text bed before increasing global dimming. Check bright water, cloud edges, user photos and motion frames.
- **Motion** · `ui/RankBadge.kt:69–77`, `ui/RankViews.kt:215–260`. Pulse is initialized even for static badges. Gate continuous work by visibility and glow. Preserve the old badge while a clip loads. Offer a static final badge under reduced motion, with the same earned state and dismissal. Check scene frame callbacks and videos independently of Compose animation scale.

### Low

- **Shared frame** · `ui/components/ZenScaffold.kt:47–87`. Keep system inset handling and scrolling. Normalize Home and page headers, which currently duplicate styles. Make Done reachable after long lists, use mirrored vector chevrons instead of text glyphs, and keep a clear distinction between dismiss and navigate.
- **Widget** · `res/layout/widget_zen.xml`. Test the weighted Today label beside longer streak text at the smallest launcher size. Allow stacking and reserve a 48dp action area. Retain existing action routing. System permissions, Play checkout, notifications and Quick Settings should keep platform chrome.

## How to compare the directions

The effort and rendering estimates below apply to each row unless noted. They are relative estimates for UI work. None requires new 3D art or live backdrop filtering.

- **A · Refined** uses existing cool glass, clearer selection and tighter grouping. Low effort and little new draw cost. It keeps familiar scanning order but repeats more panel edges.
- **B · Cinematic** gives the scene or badge most of the upper field and anchors controls below. Medium effort, higher for the island and responsive overlays. A still gradient is inexpensive. Dynamic imagery makes contrast harder to guarantee and leaves less room for dense lists. Keep one existing scene and no second live preview.
- **C · Luxury glass** groups information into smoked teal surfaces with a pale mint action and thin internal dividers. Medium effort for shared grouping and reflow. One composited fill per group can replace per-row decoration. Avoid nested transparency. Large panels obscure more artwork.

| Screen or state | A · Refined | B · Cinematic | C · Luxury glass | Choice and reason |
|---|---|---|---|---|
| Home and stats | Familiar rank and week first, longer reach to Begin | Large Bodhi gives warmth, pushes stats down | Timer and Begin together, rank below loses some prominence | **C** for fast repeat starts. Keep the complete weekly breakdown below. |
| Setup | Reasons immediately visible, several outlines | Welcoming opening, less room for permissions | One checklist scans quickly, needs clear separators | **A** for visible individual permission actions. |
| Focus | Centered badge and clock, familiar but dense | Separated badge and lower clock reveal scenery, needs a dark clock bed | Glass clock stays legible but covers the scene | **B** with C’s local tint on bright photos. |
| End early | Explicit inline warning, little context separation | Dock isolates the hold but consumes height | Grouped timer and confirmation, more surfaces | **C** for a clear warning and cancel target. Reserve height first. |
| Island | Keeps switch and Close at top, needs wrapping | Switch below the scene frees the sky, risks thumb interference | Caption and switch grouped, taller footprint | **A** protects the gesture field and existing muscle memory. |
| Journey | Clear milestones, repeated panels | Current medal commands attention but delays next goals | Compact ladder with separators, less spectacle | **C** makes the next day and current rank easy to compare. |
| Introduction | Straightforward invitation, less dramatic | Hero badge and story dock, less room for copy | Contained explanation, heavier presentation | **A** keeps Later visible and reduces interruption. |
| Rank up | Familiar badge and title, modest emphasis | Art leads into one acknowledgment, requires careful clip timing | Framed reward is readable but visually restrained | **B** gives the existing animation a special occasion. |
| Streak reset | Plain recovery first, still resembles a celebration | Big loss imagery can feel punitive | Contained recovery with optional details, more chrome | **C** makes the free next step unmistakable. |
| Schedule | Familiar time and repeat blocks, longer form | Oversized time is memorable but crowds upcoming items | Time summary and grouped choices, less atmospheric | **C** helps check the time and repeat rule together. |
| Settings | Separate rows are obvious but repetitive | Hero consumes space needed by utilities | One preference list with a quiet support link | **C** for short scanning distance. |
| Sound | Individual choices read clearly, more scrolling | Current track has presence but duplicates the selection | Compact rows prioritize comparison, need strong checks | **C** for browsing successive samples. |
| Language | Separate native labels, more vertical space | Current language dominates a long list | Bilingual rows share a surface, need flexible height | **C** maximizes visible names. |
| Wallpaper | Equal previews simplify comparison, smaller scenes | Selected scene fills the backdrop, others use posters | Featured tile shows detail but biases the first choice | **B** shows movement once without hiding discovery. |
| Access symbols | Crown is legible but suggests status | Sparkle is subtle but ambiguous beside rank effects | Faceted gem reads as special, can imply currency | **C** with a text label. Use a shield check for owned protection. |
| Protection preview | Short explanation, conventional card | Character-led pitch could pressure users | Calm summary and optional details, extra surface | **C** for clarity without emotional pressure. |
| Purchase | Familiar action stack, fewer layers | Badge competes with purchase terms | Terms and action grouped, slightly taller | **A** with live Play price and clear cancellation. |
| Restore | Separate outcome rows are easy to distinguish | Hero adds no recovery information | Compact status and retry, needs clear error wording | **C** for one status at a time. The study compares possible outcomes together. |
| Owned | Plain confirmation, less celebratory | Large badge can be mistaken for rank up | Shield and freeze balance together | **C** for entitlement clarity without a recurring pitch. |

## Entitlements and interaction contract

`billing/RankProtection.kt` exposes one one-time product. It queries Play ownership on connection and uses Play’s formatted price. `session/SessionHistory.kt` distinguishes retained rank from streak freezes. The introductory comment in `session/Ranks.kt` conflicts with reset behavior. Use the actual session rules for copy review. No evidence here supports charging for the wallpapers or islands. The sample collection and sample scene are icon studies only.

1. Free content has no sales marker. A check identifies the current selection. Unearned ranks show their day requirement and never a purchase symbol.
2. A small champagne gem plus “Preview” can identify future previewable content. A closed lock plus “Locked” is reserved for genuinely inaccessible content. Never stack a crown, diamond and lock. The proposed shield check means protection is active.
3. Open details only after voluntary selection. Explain the one-time purchase and five automatic monthly freezes. Distinguish restoring a previously earned rank from restoring a Play purchase. Show the exact eligible rank only when the existing logic supports it. No purchase prompt during focus, island play or celebrations.
4. Show the localized Play price before checkout. While unavailable, disable Buy and show “Checking price…” or a retry. Cancellation returns quietly. Pending payment stays pending until confirmed. Do not grant access on button press.
5. Keep automatic ownership reconciliation. An explicit Restore purchases control is a proposal requiring separate authorization and billing integration. Show checking, confirmed ownership, no matching purchase or retry as mutually exclusive outcomes. A connection failure is not proof of no ownership. Remove purchase actions when owned.

## Recommended shared components

| Component | Proposed specification |
|---|---|
| Glass surface | Preserve #F7F9FC primary, #D2D8E2 secondary, #9BD8EE cool accent and #5DCAA5 success. Use #0D1926 under text, starting near 72% opacity on bright imagery. Tune against the final composite. Retain the existing white 11% to 4.5% sheen and 30% to 6% rim. One soft shadow on raised sheets only. |
| Type | System sans with script fallbacks. 26/32sp page title, 20/26 section, 16/22 row, 14/20 body and 13/18 metadata. Tabular clock digits where available. Measure text before allocating artwork. Reserve B’s serif for optional display headings with tested glyph coverage. |
| Geometry | 4dp base, 8dp related gap, 12dp row gap, 16dp internal padding, 20dp page margins, 24dp section gap. Use 16dp tiles, 22dp cards, 28dp sheets, full pills for primary actions. Limit wide forms to about 520dp and center them. |
| Actions and icons | 20–24dp vectors, 16dp decorative gem, 48dp minimum interactive area, 52dp primary minimum height. Use one bright action per decision. Combine text, icon and state semantics. Provide a visible focus ring. |
| Feedback | 100–140ms press highlight, 180–220ms panel fade. No continuous button gleam. Reduced motion uses instant states, static posters and quiet rank art. Preserve elapsed session time, hold duration, billing and reveal bookkeeping. |
| Dialogs and lists | Fixed safe actions, flexible scrollable body, adjustable art. Keep media edge to edge and controls inside safe drawing and gesture insets. Use stable rows during loading, posters on video failure, useful empty messages and inline retry. No advertising placeholders. |

## Approval and validation plan

1. Agree on the screen choices, gem and shield treatment, and which proposed interaction changes are in scope. Treat preview playback, restore, modal sequencing, accessible hold behavior and reduced-motion changes as separate decisions.
2. After approval, prototype shared surfaces and picker sizing in isolation. Review Home and Setup, then the secondary lists, then Focus and Bodhi, then Journey and commerce. Compare each change against the same wallpaper and data before moving on.
3. Validate 320, 360, 412 and 600dp widths, short landscape and split window where supported, multiple densities, cutouts, gesture and three-button navigation. Check 100%, 130% and 200% text, Arabic RTL, German and Indic scripts. Require reachable actions and no clipped values. Check normal text at 4.5:1 and large text and meaningful controls at 3:1 against representative frames.
4. Test TalkBack traversal, Switch Access, keyboard focus, zero animation scale, unavailable 3D, missing photo, long timers, pause/resume, denied permissions, exact alarms, no history, all ranks, resets and purchase recovery with test accounts only. Validate the complete exit hold and release on a dedicated emulator after approval.
5. Compare identical release-like builds and scenes on a physical lower-tier phone and a higher-refresh device. Track frame-time percentiles, missed frames, decoder count, peak memory and thermal drift through repeated gallery scrolls, island opens and sustained focus. Verify players stop when hidden. Reject regressions against the same-device baseline. No performance improvement is claimed yet.

