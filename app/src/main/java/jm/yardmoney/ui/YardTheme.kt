package jm.yardmoney.ui

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jm.yardmoney.Prefs
import jm.yardmoney.appearancePrefs
import jm.yardmoney.core.ColorContrast

internal data class ThemePreset(val background: Long, val surface: Long, val accent: Long)

internal val themePresets =
    linkedMapOf(
        "Dracula" to ThemePreset(0xFF282A36, 0xFF343746, 0xFFBD93F9),
        "One Dark Pro" to ThemePreset(0xFF282C34, 0xFF333842, 0xFF61AFEF),
        "Midnight Dark" to ThemePreset(0xFF080E1D, 0xFF15223A, 0xFF8BAAFF),
        "Nord" to ThemePreset(0xFF2E3440, 0xFF3B4252, 0xFF88C0D0),
        "Tokyo Night" to ThemePreset(0xFF1A1B26, 0xFF24283B, 0xFFBB9AF7),
        "Rose Pine" to ThemePreset(0xFF191724, 0xFF26233A, 0xFFEBBCBA),
        // The deep green look Home used to force on dark mode, now a theme you can pick.
        "YardMoney Classic" to ThemePreset(0xFF0C1411, 0xFF1C2B24, 0xFF31D998),
    )
internal val appearanceModes = listOf("System", "Light", "Dark", "AMOLED") + themePresets.keys

private fun SharedPreferences.appearance() =
    Appearance(
        getString(Prefs.THEME, "System") ?: "System",
        getBoolean(Prefs.DYNAMIC, false),
        getInt(Prefs.ACCENT, 0xFF145D4D.toInt()),
        runCatching { MotionStyle.valueOf(getString(Prefs.MOTION, "Calm") ?: "Calm") }
            .getOrDefault(MotionStyle.Calm),
        runCatching { ControlCorners.valueOf(getString(Prefs.CORNERS, "Soft") ?: "Soft") }
            .getOrDefault(ControlCorners.Soft),
        runCatching {
                LayoutSpacing.valueOf(getString(Prefs.SPACING, "Comfortable") ?: "Comfortable")
            }
            .getOrDefault(LayoutSpacing.Comfortable),
    )

@Composable
internal fun rememberAppearance(): State<Appearance> {
    val context = LocalContext.current
    val prefs = remember(context) { context.appearancePrefs() }
    val state = remember(prefs) { mutableStateOf(prefs.appearance()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            state.value = prefs.appearance()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

internal fun Appearance.isDark(system: Boolean) =
    mode in themePresets || mode == "Dark" || mode == "AMOLED" || mode == "System" && system

internal fun customColors(appearance: Appearance, dark: Boolean): ColorScheme {
    themePresets[appearance.mode]?.let { preset ->
        val bg = Color(preset.background)
        val panel = Color(preset.surface)
        val highest = Color(ColorContrast.blend(panel.toArgb(), 0xFFFFFFFF.toInt(), .08))
        val seed =
            customColors(appearance.copy(mode = "Dark", accent = preset.accent.toInt()), true)
        return accessibleColors(
            seed.copy(
                primary = readable(Color(preset.accent), highest),
                background = bg,
                surface = bg,
                surfaceDim = bg,
                surfaceContainerLowest = bg,
                surfaceContainerLow = Color(ColorContrast.blend(bg.toArgb(), panel.toArgb(), .5)),
                surfaceContainer = panel,
                surfaceContainerHigh = panel,
                surfaceContainerHighest = highest,
                surfaceVariant = panel,
                surfaceBright = highest,
                secondary = readable(seed.secondary, highest),
                tertiary = readable(seed.tertiary, highest),
                outlineVariant =
                    Color(ColorContrast.blend(panel.toArgb(), 0xFFFFFFFF.toInt(), .20)),
            )
        )
    }
    val black = appearance.mode == "AMOLED"
    val surface = Color(if (black) 0xFF000000 else if (dark) 0xFF121318 else 0xFFF4F7F5)
    fun tint(f: Double) = Color(ColorContrast.blend(surface.toArgb(), appearance.accent, f))
    val contrastSurface = if (dark) 0xFF30323B.toInt() else 0xFFE3E4EC.toInt()
    val primary = Color(ColorContrast.readable(appearance.accent, contrastSurface))
    val secondarySeed = ColorContrast.blend(appearance.accent, 0xFF535C93.toInt(), .55)
    val tertiarySeed = ColorContrast.blend(appearance.accent, 0xFF9C4B16.toInt(), .75)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base
        .copy(
            primary = primary,
            onPrimary = readable(Color.White, primary),
            primaryContainer = tint(if (dark) .23 else .12),
            onPrimaryContainer = readable(primary, tint(if (dark) .23 else .12)),
            secondary = Color(ColorContrast.readable(secondarySeed, contrastSurface)),
            secondaryContainer = tint(if (dark) .18 else .08),
            onSecondaryContainer =
                readable(if (dark) Color.White else Color.Black, tint(if (dark) .18 else .08)),
            tertiary = Color(ColorContrast.readable(tertiarySeed, contrastSurface)),
            tertiaryContainer = tint(if (dark) .15 else .06),
            onTertiaryContainer =
                readable(if (dark) Color.White else Color.Black, tint(if (dark) .15 else .06)),
            background = surface,
            onBackground = if (dark) Color(0xFFF3F3F8) else Color(0xFF191B22),
            surface = surface,
            onSurface = if (dark) Color(0xFFF3F3F8) else Color(0xFF191B22),
            surfaceVariant = if (dark) Color(0xFF282A32) else Color(0xFFE7E8EE),
            onSurfaceVariant = if (dark) Color(0xFFD0D2DC) else Color(0xFF444752),
            surfaceDim =
                if (black) Color.Black else if (dark) Color(0xFF121318) else Color(0xFFDFE0E7),
            surfaceBright = if (dark) Color(0xFF34363E) else Color.White,
            surfaceContainerLowest = if (dark) Color.Black else Color.White,
            surfaceContainerLow = if (dark) Color(0xFF19231F) else Color(0xFFFFFFFF),
            surfaceContainer = if (dark) Color(0xFF202229) else Color(0xFFF0F0F5),
            surfaceContainerHigh = if (dark) Color(0xFF282A32) else Color(0xFFEAEAF1),
            surfaceContainerHighest = if (dark) Color(0xFF30323B) else Color(0xFFE3E4EC),
            outline = if (dark) Color(0xFF9699A6) else Color(0xFF727582),
            outlineVariant = if (dark) Color(0xFF555864) else Color(0xFFC2C4CE),
            surfaceTint = primary,
        )
        .let(::accessibleColors)
}

private fun readable(foreground: Color, background: Color, minimum: Double = 4.5) =
    Color(ColorContrast.readable(foreground.toArgb(), background.toArgb(), minimum))

private fun accessibleColors(c: ColorScheme) =
    c.copy(
        onPrimary = readable(c.onPrimary, c.primary),
        onSecondary = readable(c.onSecondary, c.secondary),
        onTertiary = readable(c.onTertiary, c.tertiary),
        onPrimaryContainer = readable(c.onPrimaryContainer, c.primaryContainer),
        onSecondaryContainer = readable(c.onSecondaryContainer, c.secondaryContainer),
        onTertiaryContainer = readable(c.onTertiaryContainer, c.tertiaryContainer),
        onSurface = readable(c.onSurface, c.surface, 7.0),
        onSurfaceVariant = readable(c.onSurfaceVariant, c.surface),
        onBackground = readable(c.onBackground, c.background, 7.0),
        onError = readable(c.onError, c.error),
        onErrorContainer = readable(c.onErrorContainer, c.errorContainer),
        outline = readable(c.outline, c.surface, 3.0),
    )

private val YardTypography =
    Typography(
        displaySmall =
            TextStyle(fontSize = 38.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold),
        headlineLarge =
            TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
        headlineSmall =
            TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
        titleLarge =
            TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
        titleMedium =
            TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 26.sp),
        bodyMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
        bodySmall = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
        labelLarge =
            TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
        labelMedium =
            TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
        labelSmall =
            TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    )

@Composable
internal fun YardTheme(content: @Composable () -> Unit) {
    val appearance by rememberAppearance()
    val dark = appearance.isDark(isSystemInDarkTheme())
    val context = LocalContext.current
    val colors =
        if (appearance.dynamic && appearance.mode !in themePresets && Build.VERSION.SDK_INT >= 31) {
            val dynamic =
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            accessibleColors(
                if (appearance.mode == "AMOLED")
                    dynamic.copy(
                        background = Color.Black,
                        surface = Color.Black,
                        surfaceContainerLowest = Color.Black,
                    )
                else dynamic
            )
        } else customColors(appearance, dark)
    ConfigureSystemBars(dark)
    MaterialTheme(
        colorScheme = colors,
        typography = YardTypography,
        shapes =
            Shapes(
                extraSmall = RoundedCornerShape(appearance.corners.radius.dp),
                small = RoundedCornerShape(appearance.corners.radius.dp),
                medium = RoundedCornerShape((appearance.corners.radius + 8).dp),
                large = RoundedCornerShape((appearance.corners.radius + 16).dp),
                extraLarge = RoundedCornerShape((appearance.corners.radius + 20).dp),
            ),
        content = {
            CompositionLocalProvider(
                LocalMotion provides appearance.motion,
                LocalLayoutSpacing provides appearance.spacing.gap.dp,
                content = content,
            )
        },
    )
}

@Composable
internal fun AppearancePanel() {
    val context = LocalContext.current
    val prefs = remember { context.appearancePrefs() }
    val appearance by rememberAppearance()
    AppearancePreview()
    Choice("Control corners", appearance.corners.name, ControlCorners.entries.map { it.name }) {
        prefs.edit().putString(Prefs.CORNERS, it).apply()
    }
    Choice("Layout spacing", appearance.spacing.name, LayoutSpacing.entries.map { it.name }) {
        prefs.edit().putString(Prefs.SPACING, it).apply()
    }
    Text(
        "Soft uses gentle corners without pill-shaped buttons. Square is sharper; Rounded is softer. Compact reduces space between sections without shrinking touch targets.",
        style = MaterialTheme.typography.bodySmall,
    )
    Choice("Animation style", appearance.motion.name, MotionStyle.entries.map { it.name }) {
        prefs.edit().putString(Prefs.MOTION, it).apply()
    }
    Text(
        "Calm softly fades between menus. Slide adds a small upward glide, and Expressive adds a gentle zoom and smooths charts. Off switches views immediately. Android’s animation setting is respected.",
        style = MaterialTheme.typography.bodySmall,
    )
    Choice("Appearance", appearance.mode, appearanceModes) {
        prefs
            .edit()
            .putString(Prefs.THEME, it)
            .apply { if (it in themePresets) putBoolean(Prefs.DYNAMIC, false) }
            .apply()
    }
    Text(
        "System follows your phone. AMOLED uses true black. Named themes, YardMoney Classic among them, include their own background and accent palette. Every screen follows what you pick here.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (Build.VERSION.SDK_INT >= 31)
        Tick("Use Android wallpaper colors", appearance.dynamic) {
            prefs
                .edit()
                .putBoolean(Prefs.DYNAMIC, it)
                .apply { if (it && appearance.mode in themePresets) putString(Prefs.THEME, "Dark") }
                .apply()
        }
    else
        Text(
            "Wallpaper colors require Android 12 or later. Custom colors work on this device.",
            style = MaterialTheme.typography.bodySmall,
        )
    val accents =
        mapOf(
            "Palm" to 0xFF145D4D,
            "Ocean" to 0xFF2357B5,
            "Plum" to 0xFF7436A0,
            "Terracotta" to 0xFFAD4324,
            "Gold" to 0xFF9C6B00,
            "Rose" to 0xFFAD2857,
        )
    Choice(
        "Accent",
        accents.entries.firstOrNull { it.value.toInt() == appearance.accent }?.key ?: "Custom",
        accents.keys.toList(),
    ) {
        prefs
            .edit()
            .putInt(Prefs.ACCENT, accents.getValue(it).toInt())
            .putBoolean(Prefs.DYNAMIC, false)
            .apply { if (appearance.mode in themePresets) putString(Prefs.THEME, "Dark") }
            .apply()
    }
    var custom by
        rememberSaveable(appearance.accent) {
            mutableStateOf("#%06X".format(appearance.accent and 0xFFFFFF))
        }
    Field("Custom accent (#RRGGBB)", custom) { custom = it }
    val valid = Regex("#[0-9a-fA-F]{6}").matches(custom)
    OutlinedButton(
        enabled = valid && !LocalSaving.current,
        onClick = {
            prefs
                .edit()
                .putInt(Prefs.ACCENT, (0xFF000000L or custom.drop(1).toLong(16)).toInt())
                .putBoolean(Prefs.DYNAMIC, false)
                .apply { if (appearance.mode in themePresets) putString(Prefs.THEME, "Dark") }
                .apply()
        },
        shape = MaterialTheme.shapes.small,
    ) {
        Text("Apply custom color")
    }
    Text(
        "Accent tones adjust for readable text. Choosing an accent turns off wallpaper colors. Custom accents and wallpaper colors switch named themes to Dark.",
        style = MaterialTheme.typography.bodySmall,
    )
}

/**
 * The app's type: the rounder body face and the condensed display face for titles. Started on
 * Plan, now applied to every tab so headings and figures read the same everywhere.
 */
@Composable
internal fun AppTypeTheme(content: @Composable () -> Unit) {
    val t = MaterialTheme.typography
    MaterialTheme(
        typography =
            t.copy(
                bodyLarge = t.bodyLarge.copy(fontFamily = PlanBodyFont),
                bodyMedium = t.bodyMedium.copy(fontFamily = PlanBodyFont),
                bodySmall = t.bodySmall.copy(fontFamily = PlanBodyFont),
                labelLarge = t.labelLarge.copy(fontFamily = PlanBodyFont),
                labelMedium = t.labelMedium.copy(fontFamily = PlanBodyFont),
                labelSmall = t.labelSmall.copy(fontFamily = PlanBodyFont),
                titleLarge = t.titleLarge.copy(fontFamily = PlanDisplayFont),
                titleMedium = t.titleMedium.copy(fontFamily = PlanDisplayFont),
                titleSmall = t.titleSmall.copy(fontFamily = PlanBodyFont),
                headlineLarge = t.headlineLarge.copy(fontFamily = PlanDisplayFont),
                headlineMedium = t.headlineMedium.copy(fontFamily = PlanDisplayFont),
                headlineSmall = t.headlineSmall.copy(fontFamily = PlanDisplayFont),
                displaySmall = t.displaySmall.copy(fontFamily = PlanDisplayFont),
                displayMedium = t.displayMedium.copy(fontFamily = PlanDisplayFont),
            ),
        content = content,
    )
}

/**
 * A small live sample of the app at the top of Appearance: every change below shows here at once,
 * drawn with exactly the colours, corners and type the rest of the app will use.
 */
@Composable
internal fun AppearancePreview() {
    val tokens = yardColors()
    val c = MaterialTheme.colorScheme
    Surface(
        color = c.background,
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(1.dp, c.outlineVariant),
        modifier =
            Modifier.fillMaxWidth().testTag("appearance-preview").semantics(
                mergeDescendants = true
            ) {
                contentDescription = "Preview of the current appearance"
            },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Preview", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            Surface(shape = MaterialTheme.shapes.medium, color = c.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        "Safe to spend today",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.onPrimaryContainer,
                    )
                    Text(
                        "J$4,850",
                        style = MaterialTheme.typography.headlineSmall,
                        color = c.onPrimaryContainer,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("CURRENT" to "Bank", "CREDIT_CARD" to "Card", "PARDNA" to "Pardna", "SAVINGS" to "Savings")
                    .forEach { (kind, name) ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = tokens.accountContainer(kind),
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    accountKindIcon(kind),
                                    null,
                                    Modifier.size(14.dp),
                                    tint = tokens.account(kind),
                                )
                                Text(
                                    name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.onAccountContainer(kind),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("+J$96,000", style = MaterialTheme.typography.labelLarge, color = tokens.moneyIn)
                Text("Due Monday", style = MaterialTheme.typography.labelLarge, color = tokens.warning)
                Text("Overdue", style = MaterialTheme.typography.labelLarge, color = tokens.overdue)
            }
            Row(
                Modifier.fillMaxWidth().height(8.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                listOf(5f, 3f, 2f).forEachIndexed { i, w ->
                    Surface(
                        Modifier.weight(w).fillMaxHeight(),
                        shape = MaterialTheme.shapes.extraSmall,
                        color = tokens.groups[i],
                    ) {}
                }
            }
        }
    }
}
