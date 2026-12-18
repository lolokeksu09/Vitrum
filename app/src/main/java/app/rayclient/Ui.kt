@file:OptIn(ExperimentalTextApi::class, ExperimentalMaterial3Api::class)

package app.rayclient

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Смысловые цвета. Для светлой темы взяты более тёмные оттенки: контраст не ниже 4,5:1 (WCAG AA) и на фоне, и на собственных метках. */
object Pal {
    @Volatile var dark = true     // выставляется в RayTheme
    val Violet get() = if (dark) Color(0xFFA78BFA) else Color(0xFF5B3FD6)
    val Green get() = if (dark) Color(VitrumPalette.DARK_ACCENT) else Color(VitrumPalette.LIGHT_ACCENT)     // «подключено» и «хорошо»: мятный, бирюзовый край логотипа
    val Amber get() = if (dark) Color(0xFFFFC857) else Color(0xFF8A5700)
    val Red get() = if (dark) Color(0xFFFF6B6B) else Color(0xFFB3261E)
    val Blue get() = if (dark) Color(0xFF6CB6FF) else Color(0xFF1F5FC4)
    val Teal get() = if (dark) Color(0xFF5FD4C4) else Color(0xFF0B6B63)
    val Orange get() = if (dark) Color(0xFFFFA45C) else Color(0xFF9A4A00)
    val Gray get() = if (dark) Color(0xFF9AA0B5) else Color(0xFF5A6072)
}

private val Manrope = FontFamily(listOf(300, 400, 500, 600, 700, 800).map { w ->
    Font(R.font.manrope, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
})

private fun rayTypography(): Typography {
    val t = Typography(); val f = Manrope
    return Typography(
        displayLarge = t.displayLarge.copy(fontFamily = f), displayMedium = t.displayMedium.copy(fontFamily = f), displaySmall = t.displaySmall.copy(fontFamily = f),
        // корни вкладок 32, страницы и окна 24, строки 16/15, пояснения 13: одна шкала на всё приложение
        headlineLarge = t.headlineLarge.copy(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
        headlineMedium = t.headlineMedium.copy(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 28.sp),
        headlineSmall = t.headlineSmall.copy(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
        titleLarge = t.titleLarge.copy(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 20.sp),
        titleMedium = t.titleMedium.copy(fontFamily = f, fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        bodyLarge = t.bodyLarge.copy(fontFamily = f, fontWeight = FontWeight.Medium),
        bodyMedium = t.bodyMedium.copy(fontFamily = f),
        bodySmall = t.bodySmall.copy(fontFamily = f, fontSize = 13.sp, lineHeight = 18.sp), labelLarge = t.labelLarge.copy(fontFamily = f, fontWeight = FontWeight.SemiBold),
        labelMedium = t.labelMedium.copy(fontFamily = f, fontWeight = FontWeight.SemiBold), labelSmall = t.labelSmall.copy(fontFamily = f))
}

private val Dark = darkColorScheme(
    primary = Color(VitrumPalette.DARK_ACCENT), onPrimary = Color(VitrumPalette.DARK_ON_ACCENT),
    background = Color(VitrumPalette.DARK_BG), onBackground = Color(VitrumPalette.DARK_TEXT),
    surface = Color(VitrumPalette.DARK_SURFACE), onSurface = Color(VitrumPalette.DARK_TEXT),
    surfaceVariant = Color(0xFF202429), onSurfaceVariant = Color(VitrumPalette.DARK_MUTED),
    outline = Color(0xFF656D72), outlineVariant = Color(0xFF30363A), error = Color(VitrumPalette.DARK_ERROR),
    primaryContainer = Color(VitrumPalette.DARK_SELECTED), onPrimaryContainer = Color(VitrumPalette.DARK_ACCENT),
    secondary = Color(0xFF9FB5B0), secondaryContainer = Color(VitrumPalette.DARK_SELECTED), onSecondaryContainer = Color(VitrumPalette.DARK_ACCENT),
    surfaceContainerLowest = Color(VitrumPalette.DARK_BG), surfaceContainerLow = Color(VitrumPalette.DARK_SURFACE),
    surfaceContainer = Color(0xFF191C20), surfaceContainerHigh = Color(0xFF202429), surfaceContainerHighest = Color(0xFF292E32))
private val Light = lightColorScheme(
    primary = Color(VitrumPalette.LIGHT_ACCENT), onPrimary = Color(VitrumPalette.LIGHT_ON_ACCENT),
    background = Color(VitrumPalette.LIGHT_BG), onBackground = Color(VitrumPalette.LIGHT_TEXT),
    surface = Color(VitrumPalette.LIGHT_SURFACE), onSurface = Color(VitrumPalette.LIGHT_TEXT),
    surfaceVariant = Color(0xFFE7ECE9), onSurfaceVariant = Color(VitrumPalette.LIGHT_MUTED),
    outline = Color(0xFF68786F), outlineVariant = Color(0xFFD3DDD6), error = Color(VitrumPalette.LIGHT_ERROR),
    primaryContainer = Color(VitrumPalette.LIGHT_SELECTED), onPrimaryContainer = Color(VitrumPalette.LIGHT_ACCENT),
    secondary = Color(0xFF476459), secondaryContainer = Color(VitrumPalette.LIGHT_SELECTED), onSecondaryContainer = Color(VitrumPalette.LIGHT_ACCENT),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFEFF3F0),
    surfaceContainerHigh = Color(0xFFE7ECE9), surfaceContainerHighest = Color(0xFFDDE5DF))

private val RayShapes = Shapes(extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(VitrumVisualTokens.PANEL_RADIUS.dp), extraLarge = RoundedCornerShape(24.dp))

@Composable
fun RayTheme(dark: Boolean, content: @Composable () -> Unit) {
    Pal.dark = dark
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = rayTypography(), shapes = RayShapes, content = content)
}

/** Плашка-кнопка: видимая часть компактная, а зона нажатия не меньше 48 dp. */
@Composable
fun Pill(onClick: () -> Unit, background: Color, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val scale = pressScale(interaction)
    Box(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
        .clickable(interactionSource = interaction, indication = LocalIndication.current,
            role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Row(Modifier.motionScale(scale).clip(RoundedCornerShape(20.dp)).background(background)
            .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
fun Tag(text: String, color: Color) = Box(Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.16f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}

/** Заголовок группы. Если задан help, рядом появляется значок «?» с объяснением простыми словами. */
@Composable
fun GroupTitle(text: String, help: String? = null) {
    var show by remember { mutableStateOf(false) }
    // Text-first section header: hierarchy from typography, not all-caps decoration.
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp, bottom = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(I18n.tr(text), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (help != null) IconButton({ show = true }, Modifier.size(48.dp)) { Icon(RayIcons.Info, I18n.tr("Справка") + ": " + I18n.tr(text), Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (show && help != null) RayInfoDialog(
        title = I18n.tr(text),
        message = I18n.tr(help),
        onDismiss = { show = false }
    )
}

/** Quiet, opaque Android surface with a shared restrained outline. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    Column(modifier.fillMaxWidth().clip(shape)
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f), shape), content = content)
}

/** Переключатель с понятным выключенным состоянием (раньше серый на сером почти не был виден). */
@Composable
fun RaySwitch(value: Boolean, onChange: ((Boolean) -> Unit)?) = Switch(value, onChange, colors = SwitchDefaults.colors(
    checkedTrackColor = Tone.accentFill, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent,
    uncheckedTrackColor = Tone.fillStrong, uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)))

/** Строка-переключатель. Длинное пояснение свёрнуто до трёх строк, «Подробнее» раскрывает его. Для экранного диктора строка — переключатель. */
@Composable
fun SwitchRow(title: String, desc: String, value: Boolean, onChange: (Boolean) -> Unit) {
    var expanded by remember(title, desc) { mutableStateOf(false) }
    var overflow by remember(title, desc) { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value, role = Role.Switch, onValueChange = { haptic.tap(HapticFeedbackType.TextHandleMove); onChange(it) }).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(I18n.tr(title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                if (desc.isNotEmpty()) Text(I18n.tr(desc), Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow })
            }
            RaySwitch(value, null)
        }
        // Separate semantic and touch target: expanding text never toggles a setting.
        if (desc.isNotEmpty() && (overflow || expanded)) TextButton({ expanded = !expanded }, Modifier.padding(start = 8.dp).heightIn(min = 48.dp)) {
            Text(I18n.tr(if (expanded) "Свернуть" else "Подробнее"))
        }
    }
}

/** Выбор одного варианта. Длинные подписи могут переноситься. */
@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(10.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        if (VitrumAdaptiveLayout.stackOptions(maxWidth.value, scale, options.size)) {
            Column(Modifier.fillMaxWidth().selectableGroup().clip(shape).background(scheme.surfaceContainerLow).padding(4.dp)) {
                options.forEachIndexed { index, label ->
                    val checked = index == selected
                    val fill = selectionFill(checked, scheme.secondaryContainer)
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).motionFill(fill)
                        .selectable(checked, role = Role.RadioButton) {
                            if (!checked) haptic.tap(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = if (checked) scheme.onSecondaryContainer else scheme.onSurfaceVariant)
                        if (checked) Icon(RayIcons.Check, null, Modifier.size(18.dp), tint = scheme.onSecondaryContainer)
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min)
                .clip(shape).background(scheme.surfaceContainerLow).padding(4.dp)) {
                options.forEachIndexed { i, title ->
                    val selectedOption = i == selected
                    val fill = selectionFill(selectedOption, scheme.secondaryContainer)
                    Box(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(shape)
                            .motionFill(fill)
                            .selectable(selectedOption, role = Role.RadioButton) {
                                if (!selectedOption) haptic.tap(HapticFeedbackType.TextHandleMove)
                                onSelect(i)
                            }.padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(title, style = MaterialTheme.typography.labelMedium,
                            color = if (selectedOption) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** Native Android navigation; deterministic and readable at increased font scale. */
@Composable
fun FloatingNav(tab: Int, onTab: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val select: (Int) -> Unit = { index ->
        if (VitrumMotionPolicy.selectionFeedback(tab, index)) {
            haptic.tap(HapticFeedbackType.TextHandleMove)
            onTab(index)
        }
    }
    val destinations = listOf(
        Triple("Главная", RayIcons.Home, RootTabs.HOME),
        Triple("Серверы", RayIcons.Globe, RootTabs.SERVERS),
        Triple("Маршруты", RayIcons.Route, RootTabs.ROUTING),
        Triple("Настройки", RayIcons.Sliders, RootTabs.SETTINGS)
    )
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        if (VitrumAdaptiveLayout.twoRowNavigation(maxWidth.value, scale)) {
            Column(Modifier.fillMaxWidth().background(scheme.surface).navigationBarsPadding()
                .selectableGroup().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                destinations.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pair.forEach { (label, image, index) ->
                            val active = tab == index
                            val fill = selectionFill(active, scheme.secondaryContainer)
                            val tint = if (active) scheme.onSecondaryContainer else scheme.onSurfaceVariant
                            Row(Modifier.weight(1f).heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .motionFill(fill)
                                .selectable(active, role = Role.Tab) { select(index) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(image, contentDescription = null, modifier = Modifier.size(20.dp), tint = tint)
                                Text(I18n.tr(label), Modifier.weight(1f), color = tint,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().background(scheme.surface)) {
            HorizontalDivider(color = scheme.outlineVariant)
            NavigationBar(containerColor = scheme.surface, contentColor = scheme.onSurface,
                tonalElevation = 0.dp, modifier = Modifier.fillMaxWidth()) {
                destinations.forEach { (label, image, index) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { select(index) },
                        icon = { Icon(image, contentDescription = null, modifier = Modifier.size(22.dp)) },
                        label = { Text(I18n.tr(label), maxLines = 2,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Medium) },
                        alwaysShowLabel = true,
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = scheme.onSecondaryContainer,
                            selectedTextColor = scheme.onSurface,
                            indicatorColor = scheme.secondaryContainer,
                            unselectedIconColor = scheme.onSurfaceVariant,
                            unselectedTextColor = scheme.onSurfaceVariant
                        )
                    )
                }
            }
            }
        }
    }
}

