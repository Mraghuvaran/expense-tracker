package com.minimalist.expenses.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.minimalist.expenses.R
import com.minimalist.expenses.data.Transaction
import com.minimalist.expenses.data.formatRs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// =========================================================================
// Material Design 3 (M3) Expressive Design Tokens
// Exact values referenced from .agents/skills/m3-expressive/references/
// =========================================================================

// --- 1. Tone-Based Surface Container Hierarchy (Dark Theme) ---
// Design decision (not in M3): warm "espresso black" scale. M3 mandates
// tone-based (never elevation-overlay) surfaces; these custom warm-charcoal
// tones apply that rule for a grounded premium-fintech feel.
// Feel & Finish (Sep 2026): Lowest/Low deepened 1 step toward true black so
// card hierarchy reads on OLED at a glance (still warm R>G>B); High/Highest
// lifted 1 step so the hero/dialog tier stays brightest. M3Surface anchors.
val M3Surface = Color(0xFF0F0E0C)                  // Base background
val M3SurfaceContainerLowest = Color(0xFF080706)   // Deep recess
val M3SurfaceContainerLow = Color(0xFF131109)      // Sub-cards & quiet list items
val M3SurfaceContainer = Color(0xFF1B1712)         // Standard cards & Navigation bar
val M3SurfaceContainerHigh = Color(0xFF231E15)     // Hero card, dialogs
val M3SurfaceContainerHighest = Color(0xFF2D251A)  // Interactive selectors, search, chips

// Outline roles
// From M3 (color.md): dividers and card borders take `outline variant`;
// text-field and other important boundaries take `outline` (3:1 vs surface).
// These hairlines are decorative accents, not accessibility boundaries.
// Feel & Finish (Sep 2026): outline deepened one step (8A7B63 -> 7E7260)
// so text-field borders keep their boundary read against the deepened Low
// tier; outlineVariant deepened in lockstep to keep the hairline whisper.
val M3Outline = Color(0xFF7E7260)
val M3OutlineVariant = Color(0xFF2A241C)

// --- 2. M3 Expressive Accent Roles ---
// Design decision (not in M3): "molten gold + earth" accents. Earn (deep
// emerald) vs Spend (molten gold) separate in hue and lightness (1.53);
// danger Ember is a true red-coral, distinct in hue from the amber-brown
// Food category. Every accent/on pair below measures >= 4.5.
// Feel & Finish (Sep 2026): accents lifted ~1 tone step for glow against the
// deepened surfaces, on-roles deepened to match — every pair now >= 5.5
// (gold 8.89, emerald 6.80, frost 9.49, ember 6.58; WCAG luminance math in
// the commit notes). Hue families unchanged — refine, never rebrand.
val M3Primary = Color(0xFFEBBC55)                 // Molten gold (spend, confirm)
val M3OnPrimary = Color(0xFF2E2100)
val M3PrimaryContainer = Color(0xFF4A3410)
val M3OnPrimaryContainer = Color(0xFFF5D48A)

val M3Secondary = Color(0xFF55B981)               // Deep emerald (income, positive)
val M3OnSecondary = Color(0xFF032419)
val M3SecondaryContainer = Color(0xFF123A26)
val M3OnSecondaryContainer = Color(0xFFA9E2C0)

val M3Tertiary = Color(0xFFB3CFF2)                // Frost (smart moves, insights)
val M3OnTertiary = Color(0xFF16263F)
val M3TertiaryContainer = Color(0xFF24344F)
val M3OnTertiaryContainer = Color(0xFFD3E2F8)

val M3Error = Color(0xFFFF8A7A)                   // Ember (over-budget, overdue)
val M3OnError = Color(0xFF4F0D07)
val M3ErrorContainer = Color(0xFF5C1512)
val M3OnErrorContainer = Color(0xFFFFC9C2)

// Text hierarchy (all three vs surface measure >= 4.5)
// Feel & Finish: deep stone lifted one notch (8B8478 -> 8F887B, 4.76 on the
// hero-high tier) so tertiary text survives the deepened High surface.
val TextPrimary = Color(0xFFF6F1E7)               // Warm ivory
val TextSecondary = Color(0xFFA8A094)             // Warm stone
val TextTertiary = Color(0xFF8F887B)              // Deep stone

// Dark ink for content drawn on bright fills (category chips, count
// badges). Every category hue pairs with this token at >= 4.8.
val OnCategoryHue = Color(0xFF0A0908)

// --- 3. M3 Expressive Corner Scale (10-step) ---
// From M3: tokens.md corner radius scale — 10 steps. Bold = added May 2025.
val CornerNone = RoundedCornerShape(0.dp)
val CornerExtraSmall = RoundedCornerShape(4.dp)
val CornerSmall = RoundedCornerShape(8.dp)
val CornerMedium = RoundedCornerShape(12.dp)
val CornerLarge = RoundedCornerShape(16.dp)
val CornerLargeIncreased = RoundedCornerShape(20.dp)      // M3 Expressive card standard
val CornerExtraLarge = RoundedCornerShape(28.dp)
val CornerExtraLargeIncreased = RoundedCornerShape(32.dp) // M3 Expressive
val CornerFull = CircleShape

// --- 4. M3 Expressive Motion Springs ---
// From M3: tokens.md expressive scheme. Spatial bounces (geometry);
// effects never overshoot (damping 1.0 — color/opacity only).
// Fast spatial for small components, default spatial for partial-screen motion.
// My design decision (not in M3): which element takes fast vs default below.
val M3SpatialSpringFloat: SpringSpec<Float> = spring(
    dampingRatio = 0.6f,
    stiffness = 800f
)
val M3SpatialSpringDp = spring<androidx.compose.ui.unit.Dp>(
    dampingRatio = 0.6f,
    stiffness = 800f
)
// Effects: Damping 1.0 (no overshoot, Default effects from tokens.md)
val M3EffectsSpringFloat: SpringSpec<Float> = spring(
    dampingRatio = 1.0f,
    stiffness = 1600f
)
// Same effects token, typed for color animation (color never overshoots).
val M3EffectsSpringColor: SpringSpec<androidx.compose.ui.graphics.Color> = spring(
    dampingRatio = 1.0f,
    stiffness = 1600f
)
// Same default-spatial token, typed for size animation (expand/collapse).
val M3DefaultSpatialSpringSize: SpringSpec<androidx.compose.ui.unit.IntSize> = spring(
    dampingRatio = 0.8f,
    stiffness = 380f
)
// Same default-spatial token, typed for lazy-row placement (new rows
// settling into History — §37 "visually joins the financial history").
val M3DefaultSpatialSpringOffset: SpringSpec<androidx.compose.ui.unit.IntOffset> = spring(
    dampingRatio = 0.8f,
    stiffness = 380f
)

// --- Category Palette: 8 Authentic Riso Spot Inks ---
fun categoryColor(name: String): Color = when (name) {
    "Food & Drink" -> RisoOrange
    "Groceries" -> RisoGreen
    "Transport" -> RisoBlue
    "Shopping" -> RisoPink
    "Bills & Utilities" -> RisoYellow
    "Rent & Home" -> RisoViolet
    "Health" -> RisoTeal
    "Transfers" -> RisoSlate
    "Salary" -> RisoIncome
    "Freelance" -> RisoTeal
    "Interest" -> RisoYellow
    else -> RisoSlate
}

fun categoryIcon(name: String): Int = when (name) {
    "Food & Drink" -> R.drawable.ic_sig_food_drink
    "Groceries" -> R.drawable.ic_sig_groceries
    "Transport" -> R.drawable.ic_sig_transport
    "Shopping" -> R.drawable.ic_sig_shopping
    "Bills & Utilities" -> R.drawable.ic_sig_bills_utilities
    "Rent & Home" -> R.drawable.ic_sig_rent_home
    "Health" -> R.drawable.ic_sig_health
    "Transfers" -> R.drawable.ic_sig_transfers
    "Salary" -> R.drawable.ic_sig_salary
    "Freelance" -> R.drawable.ic_sig_freelance
    "Interest" -> R.drawable.ic_sig_interest
    else -> R.drawable.ic_sig_other
}

/** Distinctive vector-free brand badge for Indian merchants & apps. */
data class BrandBadge(
    val mark: String,
    val bg: Color,
    val fg: Color
)

private fun brandFgFor(bg: Color): Color {
    val lum = 0.2126f * bg.red + 0.7152f * bg.green + 0.0722f * bg.blue
    return if (lum > 0.42f) RisoInk else Color.White
}

/** Matches well-known Indian merchants/apps to their iconic color + monogram stamp. */
fun brandBadgeFor(merchant: String): BrandBadge? {
    val m = merchant.lowercase()
    if (m.isBlank()) return null
    val match: Pair<String, Long>? = when {
        "swiggy" in m && "instamart" in m -> "IM" to 0xFFFC8019
        "swiggy" in m -> "S" to 0xFFFC8019
        "zomato" in m -> "Z" to 0xFFE23744
        "blinkit" in m -> "B" to 0xFFF8CB46
        "zepto" in m -> "Z" to 0xFF7C3AED
        "bigbasket" in m -> "bb" to 0xFF689F38
        "dmart" in m -> "D" to 0xFF008C45
        "jiomart" in m -> "JM" to 0xFF0078AD
        "dominos" in m -> "D" to 0xFF006491
        "mcdonald" in m -> "M" to 0xFFFFC72C
        "starbucks" in m -> "S" to 0xFF00704A
        "chaayos" in m -> "C" to 0xFF2E7D32
        "kfc" in m -> "K" to 0xFFE4002B
        "uber" in m -> "U" to 0xFF1A1A1A
        "ola" in m && "chocolate" !in m -> "O" to 0xFF16A34A
        "rapido" in m -> "R" to 0xFFF9C935
        "blusmart" in m -> "BS" to 0xFF00A3C4
        "irctc" in m -> "IR" to 0xFF213D77
        "indigo" in m -> "6E" to 0xFF1A237E
        "fastag" in m -> "FT" to 0xFFF57C00
        "metro" in m -> "M" to 0xFF1565C0
        "shell" in m -> "SH" to 0xFFDD1D21
        "amazon" in m && "prime" in m -> "PV" to 0xFF00A8E1
        "prime video" in m -> "PV" to 0xFF00A8E1
        "amazon" in m -> "a" to 0xFFFF9900
        "flipkart" in m -> "F" to 0xFF2874F0
        "myntra" in m -> "M" to 0xFFFF3F6C
        "ajio" in m -> "AJ" to 0xFF2C4152
        "nykaa" in m -> "N" to 0xFFFC2779
        "meesho" in m -> "M" to 0xFF9F2089
        "croma" in m -> "C" to 0xFF00A99D
        "decathlon" in m -> "D" to 0xFF0082C3
        "wakefit" in m -> "W" to 0xFF5B21B6
        "bookmyshow" in m -> "B" to 0xFFF84464
        "pvr" in m || "inox" in m -> "P" to 0xFFFFB300
        "netflix" in m -> "N" to 0xFFE50914
        "spotify" in m -> "S" to 0xFF1DB954
        "hotstar" in m -> "H" to 0xFF0C2B6E
        "jio" in m -> "J" to 0xFF0A2885
        "airtel" in m -> "A" to 0xFFE40000
        "apollo" in m -> "A" to 0xFF007E7E
        "pharmeasy" in m -> "PE" to 0xFF10847E
        "netmeds" in m -> "N" to 0xFF24AEB1
        "1mg" in m -> "1M" to 0xFFFF6F61
        "practo" in m -> "P" to 0xFF28328C
        "paytm" in m -> "P" to 0xFF00BAF2
        "phonepe" in m -> "Pe" to 0xFF5F259F
        "gpay" in m || "google pay" in m -> "G" to 0xFF4285F4
        "cred" in m -> "C" to 0xFF222222
        "hdfc" in m && "card" in m -> "H" to 0xFF004C8F
        "icici" in m && "card" in m -> "I" to 0xFFB02A30
        "sbi" in m && "card" in m -> "S" to 0xFF22409A
        "axis" in m && "card" in m -> "A" to 0xFF97144D
        "kotak" in m && "card" in m -> "K" to 0xFFED1C24
        else -> null
    } ?: return null
    val bg = Color(match!!.second)
    return BrandBadge(mark = match.first, bg = bg, fg = brandFgFor(bg))
}

private val appIconCache = java.util.concurrent.ConcurrentHashMap<String, androidx.compose.ui.graphics.ImageBitmap?>()
private val missingAppIconSentinel by lazy { androidx.compose.ui.graphics.ImageBitmap(1, 1) }

/** Maps Indian merchant keywords to their official Android package name. */
fun brandPackageFor(merchant: String): String? {
    val m = merchant.lowercase()
    return when {
        "swiggy" in m -> "in.swiggy.android"
        "zomato" in m -> "com.application.zomato"
        "blinkit" in m -> "com.grofers.customerapp"
        "zepto" in m -> "com.zeptoconsumerapp"
        "bigbasket" in m -> "com.bigbasket.mobileapp"
        "dmart" in m -> "in.dmart"
        "jiomart" in m -> "com.jpl.jiomart"
        "uber" in m -> "com.ubercab"
        "ola" in m && "chocolate" !in m -> "com.olacabs.customer"
        "rapido" in m -> "com.rapido.passenger"
        "irctc" in m -> "cris.org.in.prs.ima"
        "indigo" in m -> "in.goindigo.android"
        "prime video" in m || ("amazon" in m && "prime" in m) -> "com.amazon.avod.thirdpartyclient"
        "amazon" in m -> "in.amazon.mShop.android.shopping"
        "flipkart" in m -> "com.flipkart.android"
        "myntra" in m -> "com.myntra.android"
        "ajio" in m -> "com.ril.ajio"
        "nykaa" in m -> "com.fsn.nykaa"
        "meesho" in m -> "com.meesho.supply"
        "bookmyshow" in m -> "com.bt.bms"
        "netflix" in m -> "com.netflix.mediaclient"
        "spotify" in m -> "com.spotify.music"
        "hotstar" in m -> "in.startv.hotstar"
        "jio" in m -> "com.jio.myjio"
        "airtel" in m -> "com.myairtelapp"
        "apollo" in m -> "com.apollo.patientapp"
        "phonepe" in m -> "com.phonepe.app"
        "paytm" in m -> "net.one97.paytm"
        "gpay" in m || "google pay" in m -> "com.google.android.apps.nbu.paisa.user"
        "cred" in m -> "com.dreamplug.androidapp"
        else -> null
    }
}

@Composable
private fun rememberInstalledAppIcon(packageName: String?): androidx.compose.ui.graphics.ImageBitmap? {
    if (packageName == null) return null
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(packageName) {
        val cached = appIconCache[packageName]
        if (cached != null) {
            if (cached === missingAppIconSentinel) null else cached
        } else {
            val loaded = try {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                val sizePx = 128
                val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                drawable.setBounds(0, 0, sizePx, sizePx)
                drawable.draw(canvas)
                bmp.asImageBitmap()
            } catch (_: Exception) {
                null
            }
            appIconCache[packageName] = loaded ?: missingAppIconSentinel
            loaded
        }
    }
}

/**
 * Merchant tile adhering to Riso 4dp squircle stamp styling.
 * Priority: real installed app icon (via PackageManager) -> brand monogram
 * stamp (50+ Indian brands) -> category signature icon.
 */
@Composable
fun MerchantTile(category: String, sizeDp: Int = 40, merchantName: String = "") {
    val pkg = remember(merchantName) { brandPackageFor(merchantName) }
    val appIcon = rememberInstalledAppIcon(pkg)
    val stroke = risoStrokeColor()
    if (appIcon != null) {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CornerRisoChip)
                .border(1.5.dp, stroke.copy(alpha = 0.7f), CornerRisoChip)
        ) {
            androidx.compose.foundation.Image(
                bitmap = appIcon,
                contentDescription = merchantName.ifBlank { category },
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(sizeDp.dp)
            )
        }
        return
    }
    val brand = remember(merchantName) { brandBadgeFor(merchantName) }
    if (brand != null) {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CornerRisoChip)
                .background(brand.bg)
                .border(1.5.dp, stroke.copy(alpha = 0.7f), CornerRisoChip),
            contentAlignment = Alignment.Center
        ) {
            Text(
                brand.mark,
                color = brand.fg,
                fontSize = when {
                    brand.mark.length >= 2 && sizeDp >= 48 -> 16.sp
                    brand.mark.length >= 2 -> 13.sp
                    sizeDp >= 48 -> 20.sp
                    else -> 17.sp
                },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = TextStyle(fontFamily = DisplayFontFamily, letterSpacing = (-0.02).em)
            )
        }
        return
    }
    val c = categoryColor(category)
    val icon = categoryIcon(category)
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CornerRisoChip)
            .background(c.copy(alpha = 0.18f))
            .border(1.5.dp, c.copy(alpha = 0.5f), CornerRisoChip),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = category,
            tint = c,
            modifier = Modifier.size(if (sizeDp >= 48) 24.dp else 22.dp)
        )
    }
}

@Composable
fun AutoBadge(category: String) {
    val c = categoryColor(category)
    Surface(
        color = c.copy(alpha = 0.15f),
        shape = CornerRisoChip,
        border = BorderStroke(1.5.dp, c.copy(alpha = 0.6f))
    ) {
        Text(
            "AUTO",
            color = c,
            style = risoLabelStyle(c),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
// ---- MoneyMoment: single animated rupee readout for the hero ----
// Creative decision (not M3): one shared composable owns count-up, pop, and
// voice for the hero's Left-to-spend + safe-per-day numerals, so every money
// change lands with the same tactile snap-and-settle treatment. It takes the
// amount in minor units, counts up once per new value (650ms FastOutSlowIn),
// pops scale on the product pop spring, and fires one Confirm haptic per
// change — all three collapse to instant state under LocalReducedMotion.
@Composable
fun MoneyMoment(
    amountMinor: Long,
    formatAmount: (Long) -> String,
    amountColor: Color,
    captionText: String,
    captionColor: Color,
    enabled: Boolean = true,
    amountStyle: TextStyle = heroNumeral(),
    captionStyle: TextStyle? = null
) {
    val reducedMotion = LocalReducedMotion.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // Long has no animateLongAsState in this Compose version, so the count-up
    // runs on animateIntAsState over a 0..1000 permille fraction — same 650ms
    // FastOutSlowIn curve, same snap under reduced motion.
    val progressPermille by animateIntAsState(
        targetValue = 1000,
        animationSpec = if (reducedMotion || !enabled) {
            snap()
        } else {
            tween(
                durationMillis = 650,
                easing = FastOutSlowInEasing
            )
        },
        label = "moneyCount"
    )
    val easedMinor = amountMinor * progressPermille / 1000L
    val settled = easedMinor == amountMinor
    val pop by animateFloatAsState(
        targetValue = if (settled) 1f else 0.96f,
        animationSpec = if (reducedMotion) M3SnapFloat else M3PopSpringFloat,
        label = "moneyPop"
    )
    androidx.compose.runtime.LaunchedEffect(amountMinor) {
        if (enabled && !reducedMotion) {
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
        }
    }
    Column {
        Text(
            formatAmount(if (reducedMotion || !enabled) amountMinor else easedMinor),
            color = amountColor,
            style = amountStyle,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                scaleX = pop
                scaleY = pop
            }
        )
        if (captionText.isNotEmpty()) {
            if (captionStyle != null) {
                Text(captionText, color = captionColor, style = captionStyle)
            } else {
                Text(
                    captionText,
                    color = captionColor,
                    fontSize = 13.sp,
                    style = TextStyle(fontFamily = AppFontFamily, fontFeatureSettings = "tnum")
                )
            }
        }
    }
}
// =========================================================================
// Creativeness layer (Sep 2026) — deliberate non-M3 product voice.
// Creative decision (not M3): Fraunces is widened beyond the hero numeral,
// geometry loves rounded-square tiles + full pills, and feedback runs on
// tactile haptics plus springy size/offset motion. M3 supplies the role
// pairs, corner steps, and spring physics underneath all of it. Preserve
// the guards: contrast, touch targets, reduced-motion snaps, both themes.
// =========================================================================

// --- Money voice: tabular Fraunces moments for amounts + section titles ---
// Wherever rupees are the focal point (feed/model amounts, heroes, list
// totals, dialog numerals), Fraunces carries them instead of Inter.
// Creative decision (not M3): M3 would keep amounts in the body font.
fun moneyStyle(): TextStyle = TextStyle(
    fontFamily = DisplayFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 16.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.sp,
    fontFeatureSettings = "tnum"
)

// Section voice: Fraunces medium 13/18 caps-flavored eyebrows live beside
// the tracked Inter eyebrow for decorative section headers.
// Creative decision (not M3): M3 keeps eyebrows in the plain typeface.
fun displayEyebrowStyle(): TextStyle = TextStyle(
    fontFamily = DisplayFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    letterSpacing = 1.1.sp
)

// --- Expressive geometry: cut-corner hero + stadium pills ---
// Cards stay 20dp (`CornerLargeIncreased`); the two shapes below are the
// product's own geometric signatures, mixed with round cards for tension
// (expressive-tactics.md tactic 1) while reusing M3 corner steps.
// Creative decision (not M3): M3 Compose has no cut-corner token here.
val CornerCutHero = RoundedCornerShape(
    topStart = 28.dp,
    topEnd = 8.dp,
    bottomEnd = 28.dp,
    bottomStart = 8.dp
)

// Creative decision (not M3): the full-bleed hero runs to both window edges
// and sits directly under the month row, so only its bottom edge carries the
// cut-corner signature (28dp/8dp) — the top edge is square where it meets the
// page chrome. Same two corner steps, no new values.
val CornerCutHeroBleed = RoundedCornerShape(
    topStart = 0.dp,
    topEnd = 0.dp,
    bottomEnd = 28.dp,
    bottomStart = 8.dp
)

// Stadium pill: corner geometry is M3 Full; press squeezes 8dp square
// via the M3 Small-button pressed shape at the hero CTA call site.
val CornerStadium = CornerFull

// --- Tactile feedback: Compose haptics at the call site ---
// Creative decision (not M3): M3 publishes no haptic language, so the app
// ticks through `LocalHapticFeedback` (platform HapticFeedbackType.*,
// no permission, respects system haptics state):
// tick = HapticFeedbackType.TextHandleMove (light selection step),
// confirm = HapticFeedbackType.Confirm (commit),
// nudge = HapticFeedbackType.Reject (refused input),
// press = HapticFeedbackType.LongPress (touch-down weight on the hero CTAs).

// --- Motion: overshoot tweens live beside the spring tokens ---
// Creative decision (not M3): M3 motion is spring-only and publishes no
// stagger values; these bounded overshoot tweens cover position/alpha/scale
// entrances the springs make floaty. Every one of them must still swap to a
// snap under `LocalReducedMotion` at the call site.
val M3EnterSpringOffset = spring<androidx.compose.ui.unit.IntOffset>(
    dampingRatio = 0.7f,
    stiffness = 500f
)
val M3EnterSpringSize = spring<androidx.compose.ui.unit.IntSize>(
    dampingRatio = 0.85f,
    stiffness = 500f
)
val M3PopSpringFloat = spring<Float>(
    dampingRatio = 0.55f,
    stiffness = 700f
)

// --- Ambient glow: gold aura behind the hero numeral ---
// Creative decision (not M3): a single radial gold wash at ~8% alpha gives
// the hero its editorial light. It sits behind text, never behind body
// copy, and vanishes in reduced-motion-adjacent high-contrast use.
fun heroAura(): androidx.compose.ui.graphics.Brush =
    androidx.compose.ui.graphics.Brush.radialGradient(
        0.0f to M3Primary.copy(alpha = 0.10f),
        0.55f to M3Primary.copy(alpha = 0.04f),
        1.0f to M3Primary.copy(alpha = 0.0f)
    )

fun heroNumeral(): TextStyle = TextStyle(
    // Creative voice (not in M3): Fraunces SemiBold editorial serif for the
    // hero amount. 40sp keeps it a clear step above title large (22sp).
    fontFamily = DisplayFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 40.sp,
    lineHeight = 48.sp,
    letterSpacing = 0.sp,
    // Tabular figures like every other money style: the hero runs a 650ms
    // count-up (MoneyMoment), and proportional figures would make each digit
    // slot change width mid-animation. No-op if a Fraunces cut lacks tnum.
    fontFeatureSettings = "tnum"
)

// Creative voice (not in M3): the stripped hero carries the number alone, so
// it can speak at display scale. 52sp/60sp sits between M3 display medium
// (45/52) and display large (57/64) — same Fraunces SemiBold voice, one clear
// step above heroNumeral(). Used only when the hero holds nothing else.
fun heroNumeralXL(): TextStyle = TextStyle(
    fontFamily = DisplayFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 52.sp,
    lineHeight = 60.sp,
    letterSpacing = 0.sp,
    fontFeatureSettings = "tnum"
)

/**
 * M3 publishes a fixed type scale — there is no fluid/auto-size style, so this
 * is **my design decision (not M3)**: the band numerals size to the window
 * instead of assuming one device width.
 *
 * Why: the owner's phone is 384dp wide while the test emulator is 411dp. A
 * fixed 52sp "₹1,00,000" needs ~302dp and clips on the narrower window, while
 * the same amount looks undersized on a wider one. Sizing from the available
 * width keeps the Fraunces display voice and the "one number fills the band"
 * intent on every device.
 *
 * [glyphCount] should be the rendered character count of the widest expected
 * value (the final amount), and [advanceEm] the font's average digit advance.
 */
fun fittedNumeralSp(
    availableWidthDp: Float,
    glyphCount: Int,
    minSp: Float = 30f,
    maxSp: Float = 56f,
    advanceEm: Float = 0.58f,
    widthFraction: Float = 0.96f
): Float {
    val glyphs = glyphCount.coerceAtLeast(1)
    val fitted = (availableWidthDp * widthFraction) / (glyphs * advanceEm)
    return fitted.coerceIn(minSp, maxSp)
}

/** [heroNumeralXL] geometry at an arbitrary size, for [fittedNumeralSp]. */
fun heroNumeralScaled(sizeSp: Float): TextStyle = TextStyle(
    fontFamily = DisplayFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = sizeSp.sp,
    lineHeight = (sizeSp * 1.15f).sp,
    letterSpacing = 0.sp,
    fontFeatureSettings = "tnum"
)

// Creative voice (not in M3): Fraunces for empty-state headlines —
// "All clear", "No Target Set", ghost titles. Same serif family as the
// hero numeral, one step down (24sp Medium).
fun displayTitle(): TextStyle = TextStyle(
    fontFamily = DisplayFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 24.sp,
    lineHeight = 32.sp,
    letterSpacing = 0.sp
)
// Editorial micro-label (not in M3): wide-tracked 11sp caps voice used for
// eyebrows and section headers across every screen.
fun eyebrowStyle(): TextStyle = TextStyle(
    fontFamily = AppFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 11.sp,
    lineHeight = 16.sp,
    letterSpacing = 1.4.sp
)

// From M3: label large emphasized (14sp / 20sp / 0.1sp tracking, Bold) —
// button labels on primary actions.
fun buttonLabelStyle(): TextStyle = TextStyle(
    fontFamily = AppFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 14.sp,
    lineHeight = 20.sp,
    letterSpacing = 0.1.sp
)

// From M3: title large (22sp / 28sp / 0sp tracking, Regular) + emphasized
// weight (Medium) — dialog headings.
fun dialogTitleStyle(): TextStyle = TextStyle(
    fontFamily = AppFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 22.sp,
    lineHeight = 28.sp,
    letterSpacing = 0.sp
)

@Composable
// ITEM 5: roles resolve per-theme (dark values identical to the old tokens).
fun fieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    // From M3 (color.md): text-field outlines are important boundaries -> `outline`.
    // (Dividers and card borders stay `outline variant`.)
    // The M3Outline token is kept directly: in the dark scheme the outline
    // role carries the tertiary-text value, so borders pin the boundary token.
    unfocusedBorderColor = M3Outline,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
)

fun Transaction.shortTitle(): String =
    note.substringBefore(" · Auto-imported via SMS").trim().ifBlank { category }

// =========================================================================
// Riso Print & Neo-Riso Design System
// Creative decision: Authentic tactile printcraft + futuristic cyber-ledger
// =========================================================================

// --- 1. Riso Spot Inks & Paper Substrates ---
val RisoInk = Color(0xFF1C1A17)             // Deep carbon black ink
val RisoInkSoft = Color(0xFF6B6459)         // Midtone stone ink for micro-labels
val RisoPaper = Color(0xFFF5F1E8)           // Unbleached warm newsprint paper
val RisoCard = Color(0xFFFDFBF6)            // Brightened card stock
val RisoDarkPaper = Color(0xFF0F0E0C)       // Deep charcoal darkroom paper
val RisoDarkCard = Color(0xFF1A1815)        // Inverted print card block

// Fluorescent spot inks
val RisoPink = Color(0xFFFF48B0)            // Fluorescent Pink
val RisoBlue = Color(0xFF2E5BFF)            // Fluorescent Cobalt Blue
val RisoYellow = Color(0xFFFFC800)          // Fluorescent Acid Yellow
val RisoGreen = Color(0xFF00A95C)           // Fluorescent Emerald Green
val RisoOrange = Color(0xFFFF6B35)          // Fluorescent Solar Orange
val RisoViolet = Color(0xFF7B4DFF)          // Fluorescent Violet
val RisoTeal = Color(0xFF00B4A6)            // Fluorescent Cyber Teal
val RisoSlate = Color(0xFF8A8578)           // Fluo Slate

// Semantic print inks
val RisoIncome = Color(0xFF00874A)          // Semantic positive income
val RisoExpense = Color(0xFFD63A1E)         // Semantic expense/alert

// --- 1b. Theme-Aware Riso Helpers (fixes invisible #1C1A17 ink on dark cards!) ---
/**
 * Border ink that adapts to light newsprint (`RisoInk` #1C1A17) and darkroom
 * charcoal (`#7A7265` warm stone — crisp ~4:1 structural contrast on dark cards).
 */
@Composable
fun risoStrokeColor(): Color = MaterialTheme.colorScheme.outline

/** Hard offset plate shadow ink that stays tactile in both light and dark modes. */
@Composable
fun risoShadowColor(): Color = MaterialTheme.colorScheme.outline.copy(
    alpha = if (MaterialTheme.colorScheme.background == RisoDarkPaper) 0.55f else 1f
)

/** Secondary micro-label ink matching the active paper substrate. */
@Composable
fun risoSoftInkColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant

// --- 2. Riso Structural Typography ---
fun risoLabelStyle(color: Color = RisoInkSoft): TextStyle = TextStyle(
    fontFamily = AppFontFamily,
    fontWeight = FontWeight.ExtraBold, // 800-weight chunky
    fontSize = 10.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.14.em,
    color = color
)

fun risoTitleStyle(color: Color = RisoInk): TextStyle = TextStyle(
    fontFamily = AppFontFamily,
    fontWeight = FontWeight.Black,      // 900-weight heavy
    fontSize = 22.sp,
    lineHeight = 26.sp,
    letterSpacing = (-0.03).em,
    color = color
)

fun risoNumStyle(
    sizeSp: Float = 34f,
    color: Color = RisoInk
): TextStyle = TextStyle(
    fontFamily = DisplayFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = sizeSp.sp,
    lineHeight = (sizeSp * 1.1f).sp,
    letterSpacing = (-0.03).em,
    fontFeatureSettings = "tnum",
    color = color
)

fun risoNumStyle(
    size: androidx.compose.ui.unit.TextUnit,
    color: Color = RisoInk
): TextStyle = risoNumStyle(size.value, color)

// --- 3. Riso Geometry & Corner Radii ---
val CornerRisoNone = RoundedCornerShape(0.dp)
val CornerRisoChip = RoundedCornerShape(4.dp)
val CornerRisoCard = RoundedCornerShape(6.dp)   // Print standard: capped at 6dp
val CornerRisoPill = RoundedCornerShape(999.dp)

// --- 4. Riso Modifiers: Hard Shadows, 2px Borders, Misregistration & Halftones ---

/**
 * Solid offset block shadow (Zero blur, ink-based).
 */
fun Modifier.risoHardShadow(
    offset: Dp = 4.dp,
    shadowColor: Color = RisoInk,
    radius: Dp = 6.dp
): Modifier = this.drawBehind {
    val offsetPx = offset.toPx()
    val radiusPx = radius.toPx()
    drawRoundRect(
        color = shadowColor,
        topLeft = Offset(offsetPx, offsetPx),
        size = size,
        cornerRadius = CornerRadius(radiusPx, radiusPx)
    )
}

/**
 * 2px solid ink boundary with sharp radius.
 */
fun Modifier.risoBorder(
    width: Dp = 2.dp,
    color: Color = RisoInk,
    shape: RoundedCornerShape = CornerRisoCard
): Modifier = this.border(BorderStroke(width, color), shape)

fun Modifier.risoBorder(
    width: Dp = 2.dp,
    color: Color = RisoInk,
    radius: Dp = 6.dp
): Modifier = this.border(BorderStroke(width, color), RoundedCornerShape(radius))

/**
 * Riso Misregistration layer offset modifier.
 */
fun Modifier.risoMisregister(
    x: Dp = 2.dp,
    y: Dp = 2.dp
): Modifier = this.offset(x, y)

/**
 * Algorithmic halftone dot screen generator replacing smooth gradients.
 * Dots scale in density based on [progress].
 */
fun Modifier.risoHalftone(
    progress: Float,
    dotColor: Color = RisoInk,
    dotSpacing: Dp = 5.dp,
    maxDotRadius: Dp = 1.4.dp
): Modifier = this.drawBehind {
    val spacingPx = dotSpacing.toPx()
    val maxRadiusPx = maxDotRadius.toPx()
    val columns = (this.size.width / spacingPx).toInt().coerceAtLeast(1)
    val rows = (this.size.height / spacingPx).toInt().coerceAtLeast(1)

    for (col in 0 until columns) {
        val colProgress = col.toFloat() / columns
        if (colProgress > progress) continue

        // Variable dot radius based on progression: fine dots -> dense dots
        val radius = maxRadiusPx * (0.5f + (colProgress * 0.5f))
        for (row in 0 until rows) {
            val cx = col * spacingPx + spacingPx / 2
            val cy = row * spacingPx + spacingPx / 2
            drawCircle(
                color = dotColor,
                radius = radius,
                center = Offset(cx, cy)
            )
        }
    }
}

/**
 * Halftone dot-screen shader background.
 */
fun Modifier.risoHalftone(
    dotColor: Color = RisoInk.copy(alpha = 0.18f),
    dotSpacingDp: Dp = 5.dp,
    dotRadiusDp: Dp = 1.2.dp
): Modifier = this.drawBehind {
    val spacingPx = dotSpacingDp.toPx()
    val rPx = dotRadiusDp.toPx()
    val cols = (this.size.width / spacingPx).toInt() + 2
    val rows = (this.size.height / spacingPx).toInt() + 2

    for (i in 0 until cols) {
        for (j in 0 until rows) {
            val cx = i * spacingPx + (if (j % 2 == 1) spacingPx / 2f else 0f)
            val cy = j * spacingPx
            drawCircle(
                color = dotColor,
                radius = rPx,
                center = Offset(cx, cy)
            )
        }
    }
}

// --- 5. Riso Visual Composables ---

/**
 * Iconic mechanical registration crosshair mark (⊕).
 */
@Composable
fun RisoRegistrationMark(
    modifier: Modifier = Modifier,
    color: Color = risoStrokeColor(),
    size: Dp = 12.dp,
    sizeDp: Dp = size
) {
    androidx.compose.foundation.Canvas(modifier = modifier.size(sizeDp)) {
        val canvasSize = this.size
        val r = canvasSize.minDimension / 2f
        val strokeW = 1.5.dp.toPx()
        val c = Offset(canvasSize.width / 2f, canvasSize.height / 2f)

        // Circle
        drawCircle(
            color = color,
            radius = r * 0.75f,
            center = c,
            style = Stroke(width = strokeW)
        )
        // Crosshairs
        drawLine(
            color = color,
            start = Offset(c.x, 0f),
            end = Offset(c.x, canvasSize.height),
            strokeWidth = strokeW
        )
        drawLine(
            color = color,
            start = Offset(0f, c.y),
            end = Offset(canvasSize.width, c.y),
            strokeWidth = strokeW
        )
    }
}

/**
 * AI auto-captured verification stamp badge.
 */
@Composable
fun RisoStampBadge(
    text: String = "AI · AUTO-TAGGED",
    color: Color = RisoPink,
    angleDegrees: Float = -4f,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .rotate(angleDegrees)
            .border(2.dp, color, CornerRisoChip)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = risoLabelStyle(color = color)
        )
    }
}

/**
 * Halftone progress meter replacing linear progress indicators.
 */
@Composable
fun RisoHalftoneMeter(
    progress: Float,
    modifier: Modifier = Modifier,
    fillColor: Color = RisoPink,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    dotSpacing: Dp = 5.dp,
    borderColor: Color = risoStrokeColor()
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(18.dp)
            .risoBorder(width = 2.dp, color = borderColor, radius = 4.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(trackColor)
            .risoHalftone(
                progress = clampedProgress,
                dotColor = fillColor,
                dotSpacing = dotSpacing,
                maxDotRadius = 2.dp
            )
    )
}

// =========================================================================
// Mintday Expressive Accents, Bento Tokens & Micro-Interaction Motion
// =========================================================================

val MintBentoLight = Color(0xFFD9F3BE)     // Soft lime-mint balance surface
val SkyBentoLight = Color(0xFFD5E6FF)      // Soft periwinkle spending surface
val PeachBentoLight = Color(0xFFFCE0CB)    // Soft apricot receipt/goal surface
val MintPillActive = Color(0xFFD8F0C4)     // Soft mint active indicator pill
val ForestBrand = Color(0xFF112A21)        // Deep forest primary ink/action
val CobaltChart = Color(0xFF2E5BCC)        // Deep cobalt daily-rhythm bar
val CobaltChartSoft = Color(0xFF6295F2)    // Medium cornflower sparkline/fill
val BentoCorner = RoundedCornerShape(22.dp)
val PillCorner = RoundedCornerShape(999.dp)

/**
 * Animated rolling Indian-rupee numeral (mintday Daily Rhythm / transfer roll).
 * Snaps cleanly when reduced motion is enabled.
 */
@Composable
fun RollingRupeeText(
    targetMinor: Long,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = TextStyle(fontFamily = DisplayFontFamily, fontFeatureSettings = "tnum"),
    prefix: String = "",
    durationMs: Int = 360
) {
    val reducedMotion = LocalReducedMotion.current
    val clampedTarget = targetMinor.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
    val animatedMinor by animateIntAsState(
        targetValue = clampedTarget,
        animationSpec = if (reducedMotion) snap() else tween(durationMs, easing = FastOutSlowInEasing),
        label = "rollingRupee"
    )
    val displayValue = if (reducedMotion) targetMinor else animatedMinor.toLong()
    Text(
        text = "$prefix${formatRs(displayValue)}",
        color = color,
        style = style,
        modifier = modifier,
        maxLines = 1
    )
}

/**
 * 10-segment vertical pill-block meter (mintday Monthly Plan style).
 * Fills filled blocks smoothly and celebrates completion cleanly.
 */
@Composable
fun SegmentedPillProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    segments: Int = 10,
    filledColor: Color = ForestBrand,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    height: Dp = 20.dp
) {
    val reducedMotion = LocalReducedMotion.current
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = if (reducedMotion) M3SnapFloat else spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "segmentedPill"
    )
    Row(
        modifier = modifier.fillMaxWidth().height(height),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(segments) { idx ->
            val threshold = (idx + 0.5f) / segments
            val active = animatedProgress >= threshold
            val fillFrac = when {
                animatedProgress >= (idx + 1f) / segments -> 1f
                animatedProgress <= idx.toFloat() / segments -> 0f
                else -> ((animatedProgress - idx.toFloat() / segments) * segments).coerceIn(0f, 1f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .clip(PillCorner)
                    .background(if (active) filledColor else trackColor.copy(alpha = 0.45f + 0.35f * fillFrac))
            )
        }
    }
}

/**
 * Lightweight multi-color confetti micro-celebration burst (Canvas only, zero deps).
 * Fires once each time [triggerKey] changes to a non-null/non-zero value.
 */
@Composable
fun ConfettiBurst(
    triggerKey: Any,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    if (reducedMotion) return
    val progress = remember { Animatable(1f) }
    val palette = remember {
        listOf(
            Color(0xFF2E5BCC),
            Color(0xFF55B981),
            Color(0xFFEBBC55),
            Color(0xFFFF8A7A),
            Color(0xFF6295F2)
        )
    }
    LaunchedEffect(triggerKey) {
        if (triggerKey == 0 || triggerKey == false) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(720, easing = FastOutSlowInEasing))
    }
    if (progress.value >= 0.99f) return
    Canvas(modifier = modifier.fillMaxWidth().height(56.dp)) {
        val t = progress.value
        val origin = Offset(size.width / 2f, size.height * 0.65f)
        val count = 18
        for (i in 0 until count) {
            val angle = -PI * (0.12 + 0.76 * i / (count - 1).toDouble())
            val radius = (24f + (i % 4) * 14f) * (1f - (1f - t) * (1f - t)) * 2.1f
            val gravity = 28f * t * t
            val cx = origin.x + (cos(angle) * radius).toFloat()
            val cy = origin.y + (sin(angle) * radius).toFloat() + gravity
            val alpha = (1f - t).coerceIn(0f, 1f)
            drawCircle(
                color = palette[i % palette.size].copy(alpha = alpha),
                radius = 3.2.dp.toPx() * (1f - 0.35f * t),
                center = Offset(cx, cy)
            )
        }
    }
}

/**
 * Perforated / scalloped paper-receipt bottom edge (mintday Transaction detail card).
 */
@Composable
fun PerforatedReceiptEdge(
    fillColor: Color,
    modifier: Modifier = Modifier,
    toothRadius: Dp = 6.dp
) {
    Canvas(modifier = modifier.fillMaxWidth().height(toothRadius * 2)) {
        val r = toothRadius.toPx()
        val count = (size.width / (r * 2)).toInt().coerceAtLeast(1)
        val step = size.width / count
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, r)
            for (i in count - 1 downTo 0) {
                val cx = i * step + step / 2f
                quadraticTo(cx, r * 2.1f, i * step, r)
            }
            close()
        }
        drawPath(path = path, color = fillColor)
    }
}

