package app.rayclient

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** Home presentation components accept state and callbacks; they do not own service actions. */
@Composable
internal fun HomeDashboardHeader(onOpenShield: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = VitrumVisualTokens.INLINE_GAP.dp)) {
        if (VitrumAdaptiveLayout.stackActions(maxWidth.value, LocalDensity.current.fontScale)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HomeBrand(Modifier.fillMaxWidth())
                HomeShieldShortcut(onOpenShield)
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
                HomeBrand(Modifier.weight(1f))
                HomeShieldShortcut(onOpenShield)
            }
        }
    }
}

@Composable
private fun HomeBrand(modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(32.dp))
        Text(BRAND, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp)
    }
}

@Composable
private fun HomeShieldShortcut(onClick: () -> Unit) {
    Pill(onClick, Tone.fill) {
        Icon(painterResource(R.drawable.ic_shield), null, Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        // Visible text owns the accessible name; the decorative icon does not duplicate it.
        Text(I18n.tr("Щит"), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun HomeSectionHeading(title: String, modifier: Modifier = Modifier) {
    Text(I18n.tr(title), modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun HomeServerCard(server: Server?, uptime: Double?, onOpenServers: () -> Unit) {
    Panel {
        Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
            .clickable(role = Role.Button, onClick = onOpenServers)
            .padding(VitrumVisualTokens.CONTENT_PADDING.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
            val (flag, name) = splitFlag(server?.name ?: "")
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(VitrumVisualTokens.ACTION_RADIUS.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (server == null || flag.isBlank()) Icon(
                    if (server == null) RayIcons.Plus else RayIcons.Globe, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                else Text(flag, fontSize = 20.sp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val lines = UiValuePolicy.detailLines(LocalDensity.current.fontScale, 2)
                Text(I18n.tr("Сервер"), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (server == null) I18n.tr("Нужно выбрать сервер") else name,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = lines, overflow = TextOverflow.Ellipsis)
                Text(if (server == null) I18n.tr("Откройте список серверов")
                    else chipsOf(server.link).joinToString(" · ") { I18n.tr(it.first) },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = lines, overflow = TextOverflow.Ellipsis)
                uptime?.let {
                    Text(I18n.tr("Стабильность за сутки: ${(it * 100).roundToInt()}%"),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(RayIcons.Chevron, null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HomeQuickAction(modifier: Modifier, text: String, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = enabled,
        modifier = modifier.heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp),
        shape = RoundedCornerShape(VitrumVisualTokens.ACTION_RADIUS.dp),
        contentPadding = PaddingValues(horizontal = 10.dp)) {
        Text(I18n.tr(text), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun HomeToolsPanel(source: HomeChrome, onToggleKillSwitch: () -> Unit,
                            onSmartConnect: () -> Unit, onCheckIp: () -> Unit,
                            onJournal: () -> Unit, onGame: () -> Unit) {
    val connection = source.connection
    val connected = connection.connected
    val busy = connection.busy || connection.selecting
    Panel {
        HomeSectionHeading("Инструменты", Modifier.padding(start = VitrumVisualTokens.CONTENT_PADDING.dp,
            end = VitrumVisualTokens.CONTENT_PADDING.dp, top = 10.dp))
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onGame)
            .padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
            Icon(painterResource(R.drawable.ic_gamepad), null, Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(I18n.tr("Игровой режим"), style = MaterialTheme.typography.titleSmall)
                val gamePing = source.gamePing
                Text(I18n.tr(if (!source.gameMode) "выкл"
                    else if (gamePing != null && gamePing >= 0) "$gamePing мс" else "вкл"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (source.gameMode) Pal.Green else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(RayIcons.Chevron, null, Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(color = Tone.divider)
        AdaptiveActionPair(
            modifier = Modifier.padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 8.dp),
            first = { actionModifier ->
                if (connected) HomeQuickAction(actionModifier, "Мой IP",
                    enabled = !busy && !connection.switching && !source.ipBusy, onClick = onCheckIp)
                else HomeQuickAction(actionModifier, "Smart Connect",
                    enabled = connection.idle && source.hasServers, onClick = onSmartConnect)
            },
            second = { HomeQuickAction(it, "Журнал", onClick = onJournal) }
        )
        if (connected && source.myIp.isNotBlank()) Text(source.myIp, Modifier.fillMaxWidth()
            .padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center)
        HorizontalDivider(color = Tone.divider)
        SwitchRow("Kill switch", "", source.killSwitch) { onToggleKillSwitch() }
    }
}
