# Signature Icon Grammar — Drawable Mapping (Level 2)

Shippable Android vector assets implementing the approved Level-2 signature
icon grammar. Wiring into Compose is OUT of scope (product owner connects
these after the palette lands).

## Tinting contract (important)

Every `ic_sig_*.xml` uses **single-color `android:fillColor="#FFFFFF"`**
(stroke `#FFFFFF` for the one stroked arc in `ic_sig_budget.xml`).
**No brand/palette colors are hardcoded in any asset.** The app tints at
runtime (`categoryColor()` / nav tint), so the concurrent palette rework
can land without touching these files.

## Grammar (applies to all 17)

- 24dp viewport, glyph confined to ~2dp optical padding (content in 2..22).
- Recognizable Material-style core glyph + **ONE squared bottom-right
  exterior corner** (0dp sharp `L` joint; every other exterior corner
  rounded with `Q` curves or round caps).
- **ONE ledger-notch**: a single square negative-space punch, ≤2.5dp per
  side, cut with `fillType="evenOdd"` **inside a closed counter or filled
  mass** — never breaking an open stroke. Exactly one cut per icon.
- Consistent visual weight ≈2dp (minimum walls/gaps ~0.8–1dp only where
  the host mass constrains; still legible at 24dp).
- No gradients, no tiny detail below ~1dp, no extra decorative elements.

## File → destination → notch → replaces

| File | Category / destination | Squared BR corner sits on | Ledger-notch sits in | Replaces (`categoryIcon()` / nav) |
|---|---|---|---|---|
| `ic_sig_food_drink.xml` | Food & Drink | knife-handle foot (19,20) | 2×2 punch in knife-handle mass (16.1,16) | `Icons.Rounded.Restaurant` |
| `ic_sig_groceries.xml` | Groceries | basket body lower-right (16.6,16) | 2×2 punch in basket body (10,11) | `Icons.Rounded.ShoppingCart` |
| `ic_sig_transport.xml` | Transport | body rear-lower / right end (21,16.5) | 2×2 punch in rear-door mass (12,13) | `Icons.Rounded.DirectionsCar` |
| `ic_sig_shopping.xml` | Shopping | bag body foot (19,20) | 2×2 punch in bag body (11,14) | `Icons.Rounded.ShoppingBag` |
| `ic_sig_bills_utilities.xml` | Bills & Utilities | receipt body foot (18,18) | 2×2 punch in receipt header (13.5,6.4) | `Icons.Rounded.Receipt` |
| `ic_sig_rent_home.xml` | Rent & Home | house-body foot (18,20) | 2×2 punch in body left of door (7.6,13) | `Icons.Rounded.Home` |
| `ic_sig_health.xml` | Health | cross vertical-bar foot (14,19) | 2×2 punch in cross intersection (11,11) | `Icons.Rounded.Favorite` (metaphor changed heart → medical cross; see notes) |
| `ic_sig_transfers.xml` | Transfers | ledger-plate foot (21,21) | 2×2 punch in bottom-right ledger plate (17.3,18.2) | `Icons.Rounded.SwapHoriz` |
| `ic_sig_salary.xml` | Salary | base-bar right end (19.5,20.2) | 2×2 punch in pediment triangle (11,6.8) | `Icons.Rounded.AccountBalance` |
| `ic_sig_freelance.xml` | Freelance | briefcase-body foot (19,19.5) | 2×2 punch in briefcase body (11,13) | `Icons.Rounded.Work` |
| `ic_sig_interest.xml` | Interest | baseline-bar right end (20,20.2) | 1.8×1.8 punch in arrowhead mass (16.5,6) | `Icons.Rounded.TrendingUp` |
| `ic_sig_other.xml` | Other | BR grid-cell foot (19,19) | 2×2 punch in BR grid cell (15,15) | `Icons.Rounded.Category` |
| `ic_sig_home.xml` | Nav: Home | house-body foot (17.5,19.5) | 2×2 punch in house body (10,13.5) | nav Home destination |
| `ic_sig_expenses.xml` | Nav: Expenses | wallet-body foot (20.5,18.5) | 2×2 punch in wallet body right of card slot (15.5,12.8) | nav Expenses destination |
| `ic_sig_budget.xml` | Nav: Budget | baseline-bar right end (19.5,20.4) | 1.6×1.6 punch in needle-hub mass (11.2,14.7) | nav Budget destination |
| `ic_sig_reports.xml` | Nav: Reports/Insights | axis-bar right end (20,20.2) | 1.6×1.6 punch in tallest bar (15.5,8) | nav Reports/Insights destination |
| `ic_sig_savings.xml` | Nav: Savings/Goals | base-bar right end (19,20.2) | 2×2 punch in pennant flag mass (12,6.4) | nav Savings/Goals destination |

## Simplifications vs. Material source (and why)

- **Health → medical cross instead of heart** (`ic_sig_health.xml`): a
  heart's only natural sharp point is bottom-center, which cannot satisfy
  "squared bottom-right exterior corner" without an awkward asymmetric
  kink, and neither lobe cleanly hosts a square punch with safe walls.
  A rounded plus-sign cross gives 11 roundable corners, one natural
  squared foot, and a guaranteed-solid intersection for the notch.
- **Transfers arrows + ledger plate** (`ic_sig_transfers.xml`): swap
  chevrons are open strokes with no closed mass, so the notch cannot live
  in them (grammar forbids breaking an open stroke). A small fused-shape
  ledger plate at bottom-right carries both the squared corner and the
  notch; arrowheads keep their naturally sharp tips (documented, tiny).
- **Salary pediment hosts the notch** (`ic_sig_salary.xml`): the base bar
  is only ~2.4dp tall — a 2dp punch would leave unsafe walls — so the
  notch sits in the solid pediment triangle instead; the base bar keeps
  the squared corner.
- **Notch scaled to host (1.6–1.8dp) on interest/budget/reports**:
  arrowhead, needle hub, and chart bar are too narrow for a full 2dp
  punch with safe walls. Grammar allows ≤2.5dp, so these use a smaller
  square punch rather than thinning surrounding walls below ~0.8dp.
- **Budget dial is stroked, everything else filled**
  (`ic_sig_budget.xml`): a filled semicircle would swallow the needle in
  a single-color asset (no contrast between same-fill shapes). The dial
  arc is therefore a 2.4dp round-cap stroke with open gaps separating it
  from the filled hub/needle/baseline group.
- **Windows/doors/lines are concave outline inlets, never extra punches**
  (receipt line slots, bag opening, house doorway, wallet card slot,
  flag swallowtail): each opens to the glyph edge, preserving the
  one-cut-max rule for the ledger-notch.
- **Rent/Home vs nav Home share the house motif deliberately**:
  category version has an open-bottom doorway; nav version has a chimney
  and solid body — distinct silhouettes, same family.
- **Interest vs Reports kept distinct**: interest = diagonal shaft +
  wedge arrowhead on a baseline (TrendingUp replacement); reports =
  three separated rounded bars fused to an axis (chart replacement).
