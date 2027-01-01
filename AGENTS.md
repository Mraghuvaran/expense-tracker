# Project Directives — Minimalist Expenses (v4)

Single authoritative directive file. Read this before any change; the M3 facts below must be
re-verified against the vendored skill, and the product/architecture sections describe what the
code actually does today (September 2026).

On-device Android expense tracker. SMS + AI auto-categorization, Room DB, Jetpack Compose UI.
Package `com.minimalist.expenses` · minSdk 29 · targetSdk 35 · versionCode 3 / versionName 3.0.
DB version 6 (explicit `MIGRATION_2_3` + `MIGRATION_3_4` + `MIGRATION_4_5` + `MIGRATION_5_6`; no destructive fallback — a missing
migration path fails loudly instead of wiping rows).

> **v5/v6 Update (Jan 2027):** DB v5 stores `smsBody` on imported rows for deterministic re-derivation. DB v6 adds
> classification provenance & validation (`classificationSource`, `classificationConfidence`, `predictedCategory`,
> `predictedTxnType`, `validationFlags`, `validationScore`) plus the append-only `classification_feedback` table for real
> on-device P/R/F1, Macro-F1, confusion matrices (`ValidationMetrics.kt`), and scrubbed local JSONL retraining export.
> Interactive Risograph-native Compose charts (`ui/charts/InteractiveCharts.kt`), `AnalyticsEngine.kt`, `InsightsScreen.kt`,
> and `AiDiagnosticsSheet.kt` extend the UI. `llama_jni.cpp` caches loaded model weights across resync batches;
> `ModelSmsParser.kt` supports both the new compact 0-shot multi-task GBNF JSON schema (`sms-classifier-v1-Q4_K_M.gguf`)
> and legacy FunctionGemma fallback. Kaggle LoRA fine-tuning pipeline lives in `tools/sms-llm/`.

---

## 1. Material Design 3 / M3 Expressive (source contract)

The M3 Expressive specification is vendored at `.agents/skills/m3-expressive/`.

Before writing or reviewing any Material Design UI (components, dp values, corner radii, motion
springs, type styles, color roles, adaptive layouts), read `.agents/skills/m3-expressive/SKILL.md`
and follow its "Where to look" table into the specific reference file.

Never state a number, token name, or component name from memory. Look it up:
- exact values (type scale, radii, springs, elevation) -> `references/tokens.md`
- per-component dp geometry -> `references/component-tokens.md`
- component behavior, variants, do/don'ts -> `references/components/*.md`
- platform API availability -> `references/platforms.md`

If a value genuinely isn't in M3, say so and label it "my design decision (not in M3)" rather than
presenting it as spec.

### Creative latitude (explicitly allowed)

M3 Expressive is the required usability backbone and source contract for M3 facts, but it is not a
ceiling. Original shapes, typography, motion, layout, and custom components are explicitly
encouraged where they improve attention, hierarchy, emotion, or product identity. Prefer M3 where it
is already strongest; depart from it deliberately rather than merely for novelty. Every bespoke
design choice must answer the product question: does this guide attention to what matters, or make a
key interaction more legible, memorable, or emotionally resonant? M3 factual claims must still cite
exact reference values. Custom designs must be labeled "creative decision (not M3)" and must preserve
contrast, minimum touch targets, reduced-motion behavior, theme behavior, existing functionality, and
established signature patterns unless the change explicitly supersedes them with justification.

---

## 2. Product model

### v4 pillars (approved Sep 2026 — bold Indian fintech)

- **A. Onboarding** (`Onboarding.kt`, gated in `ExpenseRoot` when `!onboardingDone && target == 0 && history.isEmpty()`):
  value-prop → SMS permission + 6-month scan (`importOldSms(ctx, 6)`) → found-count + target
  suggested from last month actuals (`spendForMonthOffset(-1)`, rounded up to ₹5,000 step, min
  ₹10,000) with accept / manual / skip. Skip/tour-skip sets `ONBOARDING_DONE`.
- **B. Living home feed** (`Home.kt`): hero card (left-to-spend, safe/day, gold burn-pace track,
  pace trajectory, 7-day bars) + review-nudge card + `SmartMove` card + chronological feed with
  sticky day separators, merchant tiles, AUTO badges, red unreviewed dots (tap row = mark
  reviewed). Titles use `Transaction.shortTitle()` (strips " · Auto-imported via SMS").
  Day totals and hero spend exclude Transfers.
- **C. Visual identity** (`Design.kt`, scheme in `Theme.kt`): "Espresso Dark" / warm-paper light,
  gold accents — full token table in §3.
- **D. AI review queue** (`ReviewScreen.kt`, route via `showReview` in `ExpenseRoot`):
  `Transaction.reviewed/autoTagged` (DB v4), DAO `reviewQueue()` = `reviewed = 0 AND autoTagged = 1`
  — hand-entered expenses (`autoTagged = 0`) never enter the queue. VM `reviewQueue` flow +
  `confirmReview` / `fixAndConfirmReview`. Cards with chip picker (current tag preselected;
  Transfers not offered → CONFIRM keeps it), progress header, all-clear empty state.
  Auto-import sites (`SmsBackfill`, `SmsReceiver`, `AiParseWorker`, `importJson` via note sniffing)
  set `autoTagged = true`; manual adds stay `false`. Backups round-trip `reviewed` (`exportJson`
  writes it, `parseBackup` reads it — additive key in the v1 wire schema, so restores keep review
  state and older files still read as unreviewed).
  `Transaction` = id, amountMinor, isIncome, category, note, timestamp, reviewed, autoTagged,
  smsRef, smsSender.
- **E. Actionable insight**: `computeSmartMove()` pure fn → `smartMove` flow (subscription repeat →
  top habit ×3+ → over-pace top uncapped cat). CTA opens shared `CapDialog` (`internal` in
  `BudgetScreen.kt`) prefilled with the rounded suggestion; save calls `setBudget` + toast.
  Dismissal is session-only. Shown with or without a target.

### v3 model (kept unless v4 overrides above)

- **Home**: safe-to-spend hero (`target − spent`, days-left), burn-pace bar, pace line
  (`spent vs pace-expected`), ±SPEND/EARN, TODAY list, target setup CTA.
- **Total-Month Burn**: one monthly target + **max 2 flex caps** (`MAX_FLEX_CAPS = 2` in
  `BudgetScreen.kt`). Legacy users with >2 caps keep them editable; no new caps past 2.
- **Killed**: streaks, 7-day challenge, scrolling insight lists, delight copy.

---

## 3. Design system (tokens in `Design.kt`, scheme in `Theme.kt`)

- **Surface Scale** (warm espresso black; hairlines decorative, not 3:1 boundaries):
  - `M3Surface` (`#0F0E0C`): base screen background
  - `M3SurfaceContainerLowest` (`#0A0908`): deep recess
  - `M3SurfaceContainerLow` (`#151310`): activity list rows & cards
  - `M3SurfaceContainer` (`#1B1712`): bottom navigation bar & standard cards
  - `M3SurfaceContainerHigh` (`#221D15`): hero cards & dialogs
  - `M3SurfaceContainerHighest` (`#2B2419`): chips, segmented pills, search
  - `M3OutlineVariant` (`#2E2820`): 1dp decorative card hairlines
- **Accent Roles** (every accent/on pair ≥ 4.5; Earn vs Spend differ in hue + lightness):
  - `primary` (`#E4B34D` molten gold / on `#3A2A00`): high-emphasis actions (Spend, Confirm)
  - `secondary` (`#45A873` deep emerald / on `#04281B`): positive flows (Income, Earn)
  - `tertiary` (`#A9C2E8` frost / on `#1E2F4D`): smart moves & review nudges
  - `error` (`#FF7E6E` ember / on `#570E08`): over-budget alerts & overdue bills
- **Type**: Inter body (`AppFontFamily`) + Fraunces numerals (`DisplayFontFamily`);
  `heroNumeral()` (40/48 SemiBold), `displayTitle()` (24/32 Medium), `eyebrowStyle()` (11sp caps),
  `moneyStyle()` / `displayEyebrowStyle()` (§6). Always pass an explicit
  `TextStyle(fontFamily = …)` and keep tabular numerals (`fontFeatureSettings = "tnum"`) on money.
- **Category visuals**: `categoryColor()` map (9 expense + income reuse), `categoryIcon()` →
  signature drawables (`docs/drawable-mapping.md`), `MerchantTile` (40/48dp squircle, 12% wash),
  `AutoBadge` pill, `Transaction.shortTitle()`.
- **Light theme**: `LightPaper` in `Theme.kt` (warm paper); `res/values-night/{colors,themes}.xml`
  mirror the dark scheme so the cold-start window background matches Compose in both modes.
- **Legacy aliases removed**: the pre-M3 color names (`Obsidian`/`Ink`/`Card`/`Gold`/`Amoled*`/
  `Hairline`/`DialogSurface`) no longer compile — deleted from `Design.kt`/`Theme.kt`. New UI must
  use the M3 token names above.
- **Optical Roundness Rule**: always obey $\text{inner radius} = \text{outer radius} - \text{padding}$.
  E.g. inside a 20dp card (`CornerLargeIncreased`) with 12dp padding, nested items use 8dp
  (`CornerSmall`), never reusing 20dp.
- **Spring Physics**: spatial = fast spatial spring (damping 0.6, stiffness 800) for bounding
  boxes/cards; effects = damping 1.0 (no overshoot) for color & opacity. Non-M3 motion tokens and
  the reduced-motion snaps live beside them in `Design.kt`/`Home.kt` (§6).

---

## 4. Feature freeze / inviolable rule

**Do NOT disturb any functionality.** These features are fully wired and must remain intact:

1. SMS auto-capture and historical backfill (`SmsReceiver.kt`, `SmsBackfill.kt`)
2. Merchant aliasing and categorization rules (`MerchantRule`, `applyMerchantRuleToExisting`)
3. Fixed commitments and recurring bill detection (`RecurringBill`, `CustomSubscription`)
4. Split bill calculations with individual share settlement tracking (`SplitBill`, `SplitShare`)
5. CSV export & JSON backup/restore (`exportCsvAll`, `exportBackup`, `importBackup`)
6. On-device AI parsing toggle (`ModelManager.kt`)
7. GBNF grammar-constrained decoding in `LlamaBridge.kt` and `ModelSmsParser.kt` ensuring zero JSON
   hallucination for LLM parsing fallback.
8. SMS re-sync & bank source extraction (`SmsParser.extractBankSource`, `SmsBackfill.resync`, sync
   modal in `HistoryScreen.kt`) allowing instant re-indexing with composite merchant-bank tagging.

Also frozen: backup v1 format, the JNI `LlamaBridge` name, splits, and
these UI signatures — `fieldColors()` (gold-focus), `formatRs()`, `parseRupees()`, `monthLabel()`,
explicit `TextStyle(fontFamily = AppFontFamily)`, tabular numerals. Room schema is versioned (v4):
any new column needs an explicit `Migration` + default value; there is deliberately **no**
destructive fallback.

### 4a. SMS parsing rules — UNFROZEN (Sep 2026)

The SMS parsing rules were previously listed as frozen above. They are **deliberately unfrozen**:
extraction accuracy is a core product surface and the rules must stay free to change as real bank
formats are observed. Unfreezing is not a licence to churn — these invariants still bind every
change:

- **Deterministic extraction.** Amount and merchant always come from `SmsParser`; the on-device
  model stays decision-only (§5). A model never supplies a number or a name.
- **Canonical taxonomy.** Only the 9 expense + 4 income categories in §5 may be emitted.
- **`Transfers` stays out of every spend sum.**
- **Every rule change ships with a test.** Pinned by `SmsParserTest`, `SmsParserCoverageTest`,
  `SmsParserAmountAnchorTest`, `SmsTemplateTest`, `SyntheticEvalTest`.
- **Prefer additive over rewriting.** New bank shapes belong in `SmsTemplates` (sender-keyed,
  full-match, weight-ordered) rather than widening the shared keyword lists — cross-bank
  interference from shared gates is the specific failure mode that motivated the layer.
- **Never put a wrong amount in.** A missed import is visible as an empty month; a wrong amount
  silently corrupts every total, budget and pace figure. When a body is ambiguous, return null and
  let it abstain rather than guessing.

---

## 5. Canonical taxonomy (9 expense + 4 income) and amount handling

- Expense: `Food & Drink, Groceries, Transport, Shopping, Bills & Utilities, Rent & Home, Health,
  Transfers, Other`. Income: `Salary, Freelance, Interest, Other`.
- **`Transfers` is excluded from every spend sum** (`Entities.kt` DAO: `category != 'Transfers'`) and
  excluded from the Add-entry and cap pickers.
- Rules (`SmsParser.guessCategory`): credit-card bill wording → Transfers; dotted-VPA / bare
  10-digit merchants → Transfers; rent → Rent & Home; streaming → Bills & Utilities; entertainment
  → Shopping.
- **AI verdict is decision-only** — amount/merchant always come from deterministic
  `SmsParser.buildParsed`.
- Legacy names (`Food/Travel/Bills/Grocery/Fun`) heal via `Repository.migrateTaxonomyV3()`: once on
  first launch (DataStore flag `taxonomyV3Done`) AND after every backup import
  (`ExpenseViewModel.importBackup`); `renameCategory` is idempotent.
- **Amounts are `Long` paise.** Never prefill edit fields with `amountMinor / 100` (drops paise) —
  use `BigDecimal.valueOf(minor, 2).toPlainString()` + decimal keyboard + `parseRupees()`. Applies to
  History Edit, Cap and Target dialogs. Blank/invalid cap input disables SAVE instead of removing the
  cap.

---

## 6. Bespoke patterns agents must preserve (deliberate departures from M3)

These are product choices, not M3 defaults. Improve around them or supersede them explicitly with
justification — never silently regress or half-migrate them toward stock M3.

- **Hero numeral**: `heroNumeral()` (Fraunces SemiBold 40/48) + `displayTitle()`. M3's scale has no
  serif voice in this product.
- **`fieldColors()`**: the unfocused text-field border pins `M3Outline` directly instead of the theme
  `outline` role, because `outline` intentionally carries tertiary-text color in both themes.
- **Nav/overflow/segmented components in `Screens.kt`**: the `NavItem` list, badges and popover
  internals are custom-built rather than stock `NavigationBar`/`NavigationRail` (one `NavTab`
  implementation shared by the bottom bar and the rail). Check M3 spec/color-role/elevation/dp facts
  before touching them, and keep the reduced-motion snap behavior.
- **Creative pass 3 (Sep 2026)** — shared vocabulary in `Design.kt`, all labeled "creative decision
  (not M3)" and all reduced-motion gated:
  - `moneyStyle()` — Fraunces SemiBold tabular amounts (Home feed rows, day-ribbon totals);
    `displayEyebrowStyle()` — Fraunces 13sp for the hero's own eyebrow.
  - `MoneyMoment(amountMinor, formatAmount, …)` — hero animated rupee readout: 650ms FastOutSlowIn
    count-up over a 0..1000 permille fraction (**no `animateLongAsState` in this Compose version** —
    it uses `animateIntAsState`), pop-spring scale settle, one Confirm haptic per change.
  - `CornerCutHero` (28/8 asymmetric cuts) for the hero card only; every other card stays
    `CornerLargeIncreased` (20dp). `heroAura()` = radial gold wash behind hero content only.
  - `EnterStep(step, reducedMotion) { … }` — Home's top-down assembly stagger (rise 56dp + fade,
    60ms/step, capped ≈300ms). `SquishCta` — stadium CTA that squeezes to the 8dp pressed corner on
    press + LongPress haptic.
  - Haptics run through `LocalHapticFeedback` only (`Confirm` = commits incl. rail FAB and review
    confirm; `TextHandleMove` = nav/tab/month steps; `LongPress` = hero CTA press). Never a platform
    `View`, never behind a permission.
  - Sticky day headers: the Home feed uses `stickyHeader` with the surface-backed `DaySeparator`
    (M3 pins only app bars).
  - `AnimatedContent` travel: onboarding pages (direction-aware slide/fade) and the Home month label
    (24dp nudge); Review queue cards cascade on entry (240ms fade + expand, 40ms/card, capped
    ≈320ms).
  - Verified on the emulator in light + dark (hero aura, serif eyebrow/amounts, CTAs, feed, Activity).
- **Expressive pass (Sep 2026)** — Home re-tiered; all labeled "creative decision (not M3)", all
  reduced-motion gated, verified on physical Android hardware in light + dark:
  - **Hero superseded, deliberately.** The dashboard-hero (chart + flow tiles + week bars inside the
    card) is replaced by the number and one state line. Justification: M3 Expressive hero moments are
    brief and rare, and the 4× faster-spotting effect only holds while the focal number has no
    siblings competing inside its own container. `HeroCard` now takes `(ov, target, expenseMinor)`.
  - `heroNumeralXL()` (52/60 Fraunces SemiBold) — the stripped hero carries the number alone, so it
    speaks at display scale. `heroNumeral()` (40/48) is unchanged and still used by Budgets,
    onboarding and the past-month card.
  - **`CornerCutHeroBleed`** — the hero is full-bleed: the 20dp page gutter moved off the `LazyColumn`
    onto each item so the hero runs to both window edges, with the 28/8 cut on its **bottom** edge
    only. It reads as the page header rather than one more card.
  - **`MonthStrip`** — the demoted month detail (income-vs-spent split field, compact 56dp pace trail
    via `PaceTrajectory(compact = true)`, `WeekBars`). Same data the hero used to carry; nothing lost.
  - **Frost insight layer** — `SmartMoveCard` fills `tertiaryContainer` with `onTertiaryContainer` text
    (the sanctioned role pair) so the AI layer stops reading as a fourth brown card; the primary CTA
    stays gold on frost.
  - **`ReviewNudgeRow`** — the nudge is a notice, not a destination, so it is uncontained on the base
    surface next to the hero (was a card).
  - **De-carded** `TopCategories` and the feed; `FeedRow` tiles are 40dp (M3 40/48 signature size).
  - **Revised order (final)** — hero (number + Earn/Spend) → review notice → smart move → feed →
    month strip + top categories. The month split/pace/7-day bars and the category field are
    analysis, so they close the month as a "month in review" footer; the actions moved *into* the
    hero so the primary Spend action is at the top where the thumb is. This is what puts real feed
    rows on first paint (verified on phone 384dp and emulator 411dp, on-pace and over-pace states).
  - `MonthStrip` and `TopCategories` are de-carded/inset to the 20dp gutter; the standalone Earn/
    Spend row remains only for the states with no hero (no target set, or a past month).
  - **Fluid band numerals (device-adaptive).** `fittedNumeralSp(availableWidthDp, glyphCount)` +
    `heroNumeralScaled(sp)` — my design decision (not M3; the M3 type scale is fixed). The band
    numeral is sized from the band's own width via `BoxWithConstraints`, clamped 30–56sp, so a long
    amount never clips on the owner's 384dp phone while a short one still reaches display scale on a
    411dp window. Used by Home's hero (`MoneyMoment(amountStyle = …)`) and Budgets' target band.
    Covered by `app/src/test/java/com/minimalist/expenses/ui/FittedNumeralTest.kt`.
  - **Budgets adopts the band.** The total-target card is full-bleed `CornerCutHeroBleed` with the
    fluid display numeral, a primary/secondary-container progress track + 4dp stop dot, and
    spent/remaining on one row; the page gutter now wraps the body below the band. `CapCard` keeps
    its `tertiary` near-cap tier and shape-change end cap.
  - Every section keeps 20dp gutters and ≥48dp targets; dark + light both verified on device
    (full-bleed hero + aura, frost band, split field, slim 40dp pace trail, de-carded feed).
  - **Activity adopts the language.** The search field is now the M3 *contained* search style (`input.md`
    Search — persistent filled container, `surfaceContainerHigh`, 56dp, transparent indicator, primary
    caret) instead of an `OutlinedTextField`; the bespoke filter surfaces became real
    `FilterChip`s (`input.md` Chips — 32dp visual with Material's 48dp target, leading checkmark on
    select, `on surface variant` / `secondary container` / `on secondary container` / `outline
    variant` roles), so selection reads as fill **and** check rather than color alone; the filtered
    total moved to `moneyStyle()`; the re-sync icon button and the row overflow now hold 48dp targets.
    Hint text shortened so it does not truncate at 384dp.
  - **Review adopts the band.** `ReviewScreen` opens with a full-bleed `surfaceContainerHigh` band: the
    `REVIEW` eyebrow + Done, the queue size as a fluid display numeral (`fittedNumeralSp`, 34–46sp)
    with a `to review` label, the session-confirmed count in `secondary`, and the progress track
    (primary / secondary container + 4dp stop dot). The category picker uses the M3 filter-chip roles
    with a leading `Check` on the selected tag, so selection is fill + check, never color alone, and
    the chips no longer compete with the gold Confirm CTA.
  - **Split adopts the band.** The settle balance moved into a full-bleed band: the settled state
    shows the secondary check + `All settled up` (`displayTitle()`), and the owing state shows
    `OWED TO YOU` / `YOU OWE` with `moneyStyle()` amounts at exact paise (`formatRsExact`). The
    `New split bill` CTA and bill list sit below in the 20dp body column.
  - **More tidied.** Section cards dropped from `surfaceContainerHigh` to `surfaceContainer` (More has
    no primary band, so `High` stays reserved for the number bands); the dividers inside those cards
    were replaced with open space (M3: use dividers only when items can't be grouped with open
    space); and every settings row now holds a 48dp target (`SettingsActionRow`, scan, rules).

   - **Feel & Finish pass (Sep 2026)** — shared sensory vocabulary in new `Feedback.kt` + per-screen
     wiring; all labeled "creative decision (not M3)" (M3 publishes no haptic or sound language), all
     gated behind user toggles + silent-mode awareness for sound:
     - **Haptics** — existing per-site raw `HapticFeedbackType` calls migrated to a named `HapticKind`
       enum (`TICK`/`CONFIRM`/`NUDGE`/`PRESS`/`OVERFLOW_OPEN`/`DESTRUCTIVE`) with a single pure mapper
       (`hapticEventFor`) to platform types; a non-Compose context route (`performHaptic(context, …)`)
       covers background importers with no composition. Every call goes through `LocalHapticFeedback` +
       the in-app toggle — never a platform `View`, never behind a permission.
     - **Sound** — new channel: short system-prop tones on `STREAM_SYSTEM` at volume 45 via
       `ToneGenerator` (no asset files). Cue enum `SoundCue` (`CONFIRM`/`ALL_CLEAR`/`WARNING`/
       `DESTRUCTIVE`) mirrors haptic semantics so the two channels never contradict. Sound plays only
       when the in-app toggle is ON and the ringer is NORMAL — silent/vibrate mode is never betrayed.
       Runs on `Dispatchers.IO`; `ToneGenerator` is held for the tone duration then released.
     - **More screen gains user control** — `FeedbackSettingsRows` (Haptics + Sounds switches) sit
       beside the SMS toggle in the AUTOMATION & AI card, using the same 48dp row shape and identical
       Switch colors as the SMS toggle — no new patterns. Defaults: haptics on, sound on (gated).
     - **Wired across every interactive surface** — BottomTab selection = TICK; Rail FAB + Add/confirm
       commits = CONFIRM (+ sound); History row overflow open = OVERFLOW_OPEN; row "Confirm review" item
       = CONFIRM (+ sound); EditDialog save = CONFIRM (+ sound); More import-replace = DESTRUCTIVE
       (weighty haptic + sound on the Replace commit); hero CTA press stays LongPress via existing
       `HapticKind.PRESS` vocabulary. Navigation and per-recomposition never fire feedback.
     - **Verified** — `FeedbackMappingTest` (8 tests, pure mappers, no Android types): every `HapticKind`
       maps to a distinct platform type; every `SoundCue` maps to a distinct system tone; sound gate
       honors `soundEnabled && ringerModeNormal`; legacy vocabulary preserved; silent/vibrate never
       beeps. `compileDebugKotlin` clean (no deprecation warnings after fixing
       `Icons.Rounded.VolumeUp` → `Icons.AutoMirrored.Rounded.VolumeUp`); 21/21 test suites green.
      - **Committed Sep 2026** — this pass is complete and verified; committed as `feel-and-finish-feedback-system`.

  - **Add sheet aligned.** The add-expense/income sheet no longer paints its Expense side in the `error`
    role (expense is the normal case, not a failure): the Expense/Income segmented selector now uses
    `primary`/`on-primary` for spend and `secondary`/`on-secondary` for income — the same accent split
    as the Home CTAs — and the `NEW EXPENSE` / `NEW INCOME` header is a plain accent eyebrow instead
    of a tinted pill. Close button holds a 48dp target.
  - **Home feed: red unreviewed dots.** Pillar B specifies "red unreviewed dots (tap row = mark
    reviewed)" but the feed only ever rendered the AUTO badge. Any row the tap would confirm
    (unreviewed, not income) now carries a 7dp `error` dot next to the badge/amount, reusing the
    review notice's dot role. No data or behaviour change — the tap-to-confirm condition is unchanged.
  - **Onboarding speaks the product voice.** All four 36/44 headlines (value prop, SMS disclosure,
    SMS access, found-count) moved from Inter Medium to Fraunces SemiBold — the first screen now sets
    the editorial voice the hero numerals continue. `OnboardingBullet(icon, title, sub)` takes a real
    glyph instead of the title's initial letter: Sms (auto-capture), Sell (auto-tagged), DonutLarge
    (one number), Shield (only bank senders), Smartphone (stays on your phone), TouchApp (your
    choice). Verified on the emulator (fresh install, value-prop screen, light theme) and the Add
    sheet in light on the phone.
  - **Edit dialog aligned.** Placeholders moved from `outline` to `onSurfaceVariant` for readability;
    otherwise the dialog already spoke the language (28dp `surfaceContainerHigh`, gold-focus
    `fieldColors()`, category tiles, paise-safe prefill — verified untouched on the phone).
  - **Resync dialog de-emojied.** The ⚡/🧠 glyphs became `Bolt`/`SmartToy` Material icons
    (M3 foundations: icons, not emoji, carry meaning) with no layout change; verified on the
    phone (light) and the emulator (dark, synthetic data — dialog dismissed, no resync run).
  - **Breakdown verified on device.** The reworked Budgets `SPEND BREAKDOWN` (stacked share bar +
    per-row category bars, money-voice amounts, % labels) verified on the emulator in dark with
    synthetic data (4 categories: Transport 54%, Food & Drink 31%, Bills 10%, Other 2%).
  - **Onboarding + synthetic-data pass (emulator, phone offline).** Fresh install with 12 synthetic
    SMS → 9 auto-tagged expenses: dark found-count page (`WE FOUND 9 EXPENSES`, Fraunces headline),
    Home no-target → target set (₹25,000 → LEFT TO SPEND ₹16,303, 13 days left) in dark + light,
    feed on first paint with AUTO + red unreviewed dots, Review queue band (`9 to review` +
    progress track + checkmark chips) — all verified via Android MCP on `emulator-5554` (411dp).
  - **MonthStrip footer verified on device.** Scrolled Home past the feed on the emulator (dark,
    synthetic data): `THIS MONTH` income-vs-spent split (↓₹0 ↑₹8,697), demoted pace trail,
    `LAST 7 DAYS` week bars, and de-carded `TOP CATEGORIES` below — the analysis footer closes
    the month as designed, nothing lost from the stripped hero. Light footer also verified
    (warm card, legible track/bars, red dots visible).
  - **Over-pace verified in light (emulator, synthetic data).** Target lowered to ₹5,000 with
    ₹8,697 spent: Home hero shows `OVER PACE` pill (warning icon + words, never color alone),
    ₹0 left, `↑ ₹5,697 over pace` in error red; Budgets band goes full error-red track with
    `Over by ₹3,697`. Target restored to ₹25,000 afterwards; emulator left on-pace in dark.
  - **Activity rows de-crowded.** The inline `CONFIRM` pill is gone from `HistoryRow`: at
    10sp + 6×2dp padding it was a ~17dp target (M3 requires 48dp) and it squeezed the 12sp
    `time · category` line into `Bills &...` / `Tra...` on 384–411dp widths (caught on the
    emulator screenshot). Confirm still lives at 48dp in the row overflow menu (`Confirm review`
    item, verified open on device) and in the Review queue — no behaviour lost. Subtitles now
    read in full (`7:28 PM · Bills & Utilities`, `9:21 AM · Transfers`).
  - **Split + More verified with synthetic data (emulator, dark + light).** Split settled band
    (`All settled up` + gold `New split bill` CTA, empty-list state is clean); More shows both
    stepped-down cards, live `Spent ₹8,697 · Earned ₹0` summary, AI toggle off, SMS toggle on,
    and the on-device footer — frozen rows all wired. Review light also verified
    (warm band, `9 to review` numeral, mint checkmark chips, gold Confirm).
  - **Hero numerals now tabular.** `heroNumeral()`/`heroNumeralXL()`/`heroNumeralScaled()`
    were the only money styles missing `fontFeatureSettings = "tnum"` — the worst place for
    proportional figures, since `MoneyMoment` runs a 650ms count-up on the hero. Fixed in
    `Design.kt`; verified on the emulator (hero renders identically, full gates green).
  - **Reduced motion audited site-by-site (all UI files).** 23 animation call sites
    (`animate*AsState`, `AnimatedContent/Visibility`): every one resolves its spec through
    `reducedMotion` (`snap()`/`M3Snap*` vs spatial/effects springs), spot-verified at
    `Home.kt:716` (month-label travel), `Home.kt:1612` (week-bar height), `Design.kt:257`
    (`MoneyMoment` count-up + haptic suppression). No platform views, no un-gated springs.
  - **Contrast measured, not just claimed (both themes, WCAG math).** Computed relative-
    luminance ratios: dark gold/on 7.18, emerald/on 5.36, frost/on 7.37, ember/on 5.75,
    ivory/base 17.14, stone/base 7.46, deep-stone/hero-high 4.52; light gold/on 6.02,
    emerald/on 6.92, frost/on 8.03, ember/on 7.45, ink/paper 16.27, secondary-text 8.69,
    outline-as-text 5.63 — every accent/on pair ≥ 4.5, matching the `Theme.kt` comments.
  - **Touch targets finished (48dp audit).** Walked every `clickable`/`IconButton` site:
    full-row targets were already tall; two custom-built small ones fixed — the `9 TO REVIEW →`
    pill (`~24dp` → `heightIn(min = 48.dp)`, still routes to Review, verified on device) and the
    merchant-rule delete button (explicit `size(48.dp)` per app convention). All icon buttons
    now carry explicit 48dp; `FilterChip`s stay M3 stock.
  - **Stopped Sep 2026 (owner call).** The trailing constraint audits stopped yielding
    anything visible — the last `fontFamily` scan found only bare `Text()` falling back to
    the all-Inter `AppTypography`, so nothing was changed. No code changed in that pass.
    Redesign work is parked here; the next step needs owner direction (verdict or named issues).
  - **Device-parity check:** verified on the owner's S24 Ultra (1080×2340 @ 450dpi → **384dp**) and
    the `hearopilot` emulator (1080×2400 @ 420dpi → **411dp**), dark + light, on-pace + over-pace.
    The narrower phone is the constrained case; components do not crowd or clip on either width.

---

## 7. File map

- `app/src/main/java/com/minimalist/expenses/ui/` — `Screens.kt` (nav shell incl. onboarding gate +
  `showReview` route, Add sheet w/ category pills, Split, More w/ confirm-before-import),
  `Home.kt` (full-bleed hero + `ReviewNudgeRow` + `SmartMoveCard` + `MonthStrip` + de-carded feed +
  `TargetDialog` + `EnterStep`/`SquishCta`),
  `HistoryScreen.kt` (search + tiles + AUTO badges + overflow menu + review pill + Edit dialog),
  `BudgetScreen.kt` (target + flex caps w/ category spines; `CapDialog` is `internal`, shared with
  Home), `ReviewScreen.kt` (review queue cards), `Onboarding.kt` (first run + gold primary CTA),
  `Design.kt` (all tokens + shared components), `ExpenseViewModel.kt` (`Tab { HOME, HISTORY, BUDGET,
  SPLIT, MORE }`, `monthOverview` (Transfers-excluded, month-aware pace), `reviewQueue` +
  `confirmReview`/`fixAndConfirmReview`, `smartMove` + pure `computeSmartMove()`,
  `spendForMonthOffset()`, `onboardingDone`, `history` = `repo.allTransactions()` — the full uncapped
  activity list, plus pure `computeMonthOverview()`/`filterHistory()`/`computeRecurringBills()`),
  `Theme.kt` (Inter body + Fraunces numerals; dark/light schemes).
- `.../data/` — `Entities.kt` (DAO incl. `reviewQueue()` = `reviewed = 0 AND autoTagged = 1`,
  `allTransactions()`, `transactionCount()`), `AppDatabase.kt` (v4 + both migrations, no destructive
  fallback), `Repository.kt` (`Categories`, `formatRs`/`formatRsExact`, `parseRupees`,
  `migrateTaxonomyV3`, `RoomBackupStore` (atomic restore seam), `exportJson`/`importJson` with
  `reviewed` round-trip + autoTagged note-sniffing), `SmsParser.kt`, `SmsBackfill.kt`
  (`smsTransaction()`/`applyRules()` — shared row-builder for `SmsReceiver` + `AiParseWorker`),
  `Prefs.kt` (`MONTHLY_TARGET_MINOR`, `TAXONOMY_V3_DONE`, `ONBOARDING_DONE`, merchant rules,
  custom subscriptions).
- `.../ai/` — `ModelManager.kt` (download/delete of the bank-tuned GGUF),
  `ModelSmsParser.kt` (GBNF-constrained verdict, decision-only), `AiParseWorker.kt`,
  `LlamaBridge.kt` (JNI).
- **Removed — do not re-add**: old stats/challenge screens; VM `insights` / `noSpendStreak` /
  `last14Days` / `refreshStats` / `buildInsights` / `computeNoSpendStreak` / `recent` /
  `exportCsvCurrentMonth`; dead design tokens (Obsidian/Ink/Card/Gold/Amoled*/Hairline/DialogSurface
  and their light-theme twins).

---

## 8. Build, verify, deploy

Day-to-day: `./gradlew assembleDebug`, `./gradlew assembleRelease` (R8, must stay green — release is
what ships), `./gradlew testDebugUnitTest`, `./gradlew :app:compileDebugKotlin` after structural edits.

Full runbook — signing + `apksigner` verification, toolchain pins, the on-device model file, the test
inventory, emulator/Android-MCP drive commands, physical device deploy paths,
and the verification log — lives in **`docs/RUNBOOK.md`**. Read it before any build, test, signing or
device-deploy work.

## 9. More-screen invariants

- Import backup shows a "Replace everything?" confirm (wipes entries + budgets + splits).
- The AI parsing toggle and the SMS scan-range UI stay intact. Footer carries the on-device-only note.
