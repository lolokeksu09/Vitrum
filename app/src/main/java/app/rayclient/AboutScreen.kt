package app.rayclient

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Compact identity first; technical and legal evidence remains available on demand. */
@Composable
internal fun MainActivity.SettingsAbout() {
    var open by remember { mutableStateOf<Component?>(null) }
    var fullText by remember { mutableStateOf<Component?>(null) }
    var report by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val ver = remember { appVersion(this) ?: "" }
    val sig = remember { Integrity.signer(this) }
    val scheme = MaterialTheme.colorScheme
    val signatureLabel = when {
        sig == null -> "Не удалось проверить подпись"
        Integrity.matches(sig) -> "Авторская подпись"
        else -> "Подпись отличается от авторской"
    }
    val signatureColor = if (Integrity.matches(sig)) scheme.onSurfaceVariant else Pal.Amber

    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(72.dp))
        Text(BRAND, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        if (ver.isNotBlank()) Text(I18n.tr("Версия: $ver"), style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant)
        Text("© 2026 Lolokeksu", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        Text(I18n.tr("Без рекламы и аналитики"), style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }

    Panel {
        AboutRow(RayIcons.Journal, "Составить отчёт о проблеме", onClick = { report = true })
        AboutDivider()
        AboutRow(RayIcons.Globe, "Исходный код", subtitle = "GitHub", onClick = { source = true })
    }
    Spacer(Modifier.height(VitrumVisualTokens.SECTION_GAP.dp))
    Panel {
        AboutDisclosure(RayIcons.Info, "Лицензии и благодарности", "licenses", expanded,
            onExpanded = { expanded = it }) {
            Text("GPL-3.0-only", style = MaterialTheme.typography.titleSmall)
            TextButton({
                fullText = Component(BRAND, ver, "GPL-3.0-only", "gpl3",
                    "https://github.com/lolokeksu09/Vitrum", Licenses.APP_NOTE)
            }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Лицензия приложения")) }
            Text(I18n.tr(Licenses.APP_NOTE), style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant)
            GroupTitle("Компоненты и лицензии")
            Licenses.components.forEachIndexed { index, c ->
                AboutRow(RayIcons.Info, c.name, subtitle = I18n.tr(c.version) + " · " + I18n.tr(c.license),
                    onClick = { open = c })
                if (index < Licenses.components.lastIndex) AboutDivider()
            }
            GroupTitle("Благодарности")
            Text(I18n.tr(Licenses.thanks), style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant)
        }
        AboutDivider()
        AboutDisclosure(RayIcons.Lock, "Конфиденциальность", "privacy", expanded,
            onExpanded = { expanded = it }) {
            Text(I18n.tr("Аналитики и рекламы в приложении нет."), style = MaterialTheme.typography.bodyMedium)
            GroupTitle("Какие службы использует приложение")
            Licenses.services.forEach {
                Text("• " + I18n.tr(it), style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant)
            }
        }
        AboutDivider()
        AboutDisclosure(RayIcons.ShieldCheck, "Подпись приложения", "signature", expanded,
            subtitle = I18n.tr(signatureLabel), subtitleColor = signatureColor,
            onExpanded = { expanded = it }) {
            val src = remember { Integrity.installer(this@SettingsAbout) }
            Text(I18n.tr("SHA-256 сертификата"), style = MaterialTheme.typography.titleSmall)
            Text(sig?.let { Integrity.fmt(it) } ?: I18n.tr("не удалось получить"),
                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            Text(I18n.tr("Источник установки: ") + (src ?: I18n.tr("не определён")),
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Text(I18n.tr("Сверьте отпечаток с тем, что указан у автора. Копия с другой подписью не является вашей сборкой. Обновление с другим ключом Android всё равно не установит."),
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            if (sig != null) TextButton({ copy(Integrity.fmt(sig), sensitive = false) },
                Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Скопировать отпечаток")) }
        }
    }

    if (source) RayConfirmDialog(
        title = "Открыть GitHub?",
        message = "Репозиторий Vitrum откроется в браузере.",
        confirmLabel = "Открыть",
        onConfirm = {
            source = false
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/lolokeksu09/Vitrum"))) }
                .onFailure { AppState.message = I18n.tr("Ошибка") }
        },
        onDismiss = { source = false }
    )

    if (report) {
        var note by remember { mutableStateOf("") }
        // отчёт собирается в фоне и с задержкой после ввода: чтение журнала и очистка текста не должны тормозить интерфейс
        var text by remember { mutableStateOf("") }
        val self = this@SettingsAbout
        LaunchedEffect(note) { if (text.isNotEmpty()) kotlinx.coroutines.delay(300); text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ProblemReport.build(self, note) } }
        AlertDialog(onDismissRequest = { report = false }, title = { Text(I18n.tr("Отчёт о проблеме")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(I18n.tr("Приложение составит отчёт: версия, система, состояние, настройки и конец журнала Xray. Ссылки, адреса, ключи и UUID заменяются. Отчёт никуда не отправляется сам: вы увидите его целиком и сами решите, куда его передать."), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(note, { note = it.take(2000) }, Modifier.fillMaxWidth(), minLines = 2, label = { Text(I18n.tr("Что случилось?")) })
                // отчёт показывается ровно в том виде, в каком его передадут (по-русски), без перевода интерфейса
                androidx.compose.material3.Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
            } },
            confirmButton = { TextButton({ shareReport(text) }, enabled = text.isNotEmpty()) { Text(I18n.tr("Поделиться")) } },
            dismissButton = { Row {
                TextButton({ copy(text, sensitive = false) }, enabled = text.isNotEmpty()) { Text(I18n.tr("Скопировать")) }
                TextButton({ report = false }) { Text(I18n.tr("Закрыть")) }
            } })
    }
    open?.let { c ->
        AlertDialog(onDismissRequest = { open = null }, title = { Text(I18n.tr(c.name)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(I18n.tr("Версия: ${I18n.tr(c.version)}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(I18n.tr("Лицензия: ${I18n.tr(c.license)}"), style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr(c.note), style = MaterialTheme.typography.bodyMedium)
                Text(c.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            } },
            confirmButton = { if (c.text != null) TextButton({ fullText = c; open = null }) { Text(I18n.tr("Полный текст")) } else TextButton({ open = null }) { Text(I18n.tr("Закрыть")) } },
            dismissButton = { Row {
                TextButton({ copy(c.url, sensitive = false) }) { Text(I18n.tr("Копировать адрес")) }
                if (c.text != null) TextButton({ open = null }) { Text(I18n.tr("Закрыть")) }
            } })
    }
    fullText?.let { c ->
        AlertDialog(onDismissRequest = { fullText = null }, title = { Text(I18n.tr(c.license)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(Licenses.text(this@SettingsAbout, c.text ?: ""), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } },
            confirmButton = { TextButton({ fullText = null }) { Text(I18n.tr("Закрыть")) } })
    }
}

@Composable
private fun AboutDivider() {
    HorizontalDivider(Modifier.padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp),
        color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun AboutRow(icon: ImageVector, title: String, onClick: () -> Unit,
                     subtitle: String? = null, subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
                     isExpanded: Boolean? = null) {
    val modifier = if (isExpanded == null) Modifier else Modifier.semantics {
        stateDescription = I18n.tr(if (isExpanded) "Развёрнуто" else "Свёрнуто")
    }
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor)
        }
        Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (isExpanded == true) 90f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AboutDisclosure(icon: ImageVector, title: String, key: String, expanded: String?,
                            onExpanded: (String?) -> Unit, subtitle: String? = null,
                            subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
                            content: @Composable ColumnScope.() -> Unit) {
    val isExpanded = expanded == key
    AboutRow(icon, title, { onExpanded(if (isExpanded) null else key) }, subtitle, subtitleColor, isExpanded)
    if (isExpanded) Column(Modifier.fillMaxWidth().padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp)
        .padding(bottom = VitrumVisualTokens.CONTENT_PADDING.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** Передаёт готовый отчёт через системное меню «Поделиться»: приложение само его никуда не отправляет, адресата выбирает пользователь. */
private fun MainActivity.shareReport(text: String) {
    val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, text); putExtra(android.content.Intent.EXTRA_SUBJECT, ProblemReport.SUBJECT)
    }
    runCatching { startActivity(android.content.Intent.createChooser(i, null)) }
}
