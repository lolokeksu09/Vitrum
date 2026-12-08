@file:OptIn(ExperimentalMaterial3Api::class)

package app.rayclient

import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

/** First-run assistant. Use the Activity viewport, not a separate full-screen Dialog.
 *  Some Android 16 window configurations measured the dialog beyond the visible screen.
 */
@Composable
internal fun MainActivity.OnboardingDialog() {
    val act = this
    var page by rememberSaveable { mutableIntStateOf(0) }
    var notifGranted by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(act, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifGranted = it
    }
    val model = onboardingViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    val check by model.checkState.collectAsStateWithLifecycle()
    // Page is non-sensitive, saveable presentation state. A diagnostic belongs to
    // this page visit, not to a destroyed Activity or a later visit.
    DisposableEffect(model, page) {
        val ownsCheck = page == 2
        onDispose { if (ownsCheck) model.cancelCheck() }
    }
    fun changePage(next: Int) {
        if (page == 2 && next != 2) model.cancelCheck()
        page = next
    }

    BackHandler(enabled = page > 0) { changePage(page - 1) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .imePadding()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            I18n.tr("ЗНАКОМСТВО · {0}/3".replace("{0}", (page + 1).toString())),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { model.finish(false) }, modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 88.dp)) { Text(I18n.tr("Пропустить"), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    }

                    // The scroll viewport is bounded by the real Activity, with a
                    // distinct fixed footer. Short pages start above the visual center.
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val topSpace = (maxHeight * 0.08f).coerceAtMost(64.dp)
                        key(page) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = topSpace, bottom = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                when (page) {
                                    0 -> {
                                        Surface(
                                            modifier = Modifier.size(124.dp),
                                            shape = RoundedCornerShape(32.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            tonalElevation = 1.dp
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    painterResource(R.drawable.ic_logo),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(78.dp),
                                                    tint = androidx.compose.ui.graphics.Color.Unspecified
                                                )
                                            }
                                        }
                                        Text(
                                            act.getString(R.string.app_name),
                                            Modifier.padding(top = 14.dp),
                                            style = MaterialTheme.typography.headlineLarge,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            I18n.tr("Добавьте сервер или подписку, чтобы подключить VPN."),
                                            Modifier.padding(top = 8.dp),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        Panel(Modifier.fillMaxWidth().padding(top = 22.dp)) {
                                            Column(
                                                Modifier.fillMaxWidth().padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(14.dp)
                                            ) {
                                                OnboardingFeature(
                                                    RayIcons.Route,
                                                    "Раздельное туннелирование",
                                                    "Часть трафика идёт через VPN, часть напрямую: по приложениям, по доменам и адресам или режимом «Все, кроме РФ»."
                                                )
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                                OnboardingFeature(
                                                    RayIcons.ShieldCheck,
                                                    "Щит приватности",
                                                    I18n.tr("Оценка защиты по вашим настройкам и по проверке сети, с советами. Показывает, что можно усилить.")
                                                )
                                            }
                                        }
                                    }

                                    1 -> {
                                        Text(
                                            I18n.tr("Добавьте сервер"),
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            I18n.tr("Скопируйте ссылку на подписку или сервер из своего VPN-сервиса. Также можно отсканировать QR-код."),
                                            Modifier.padding(top = 8.dp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(Modifier.height(24.dp))
                                        Button(
                                            onClick = {
                                                val text = act.clipboardText()
                                                if (text.isBlank()) model.notify(I18n.tr("В буфере обмена пусто"))
                                                else act.serverCatalogViewModel.addInput(text)
                                            },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                            shape = RoundedCornerShape(14.dp)
                                        ) { Text(I18n.tr("Вставить из буфера")) }
                                        Row(
                                            Modifier.fillMaxWidth().padding(top = 10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilledTonalButton(
                                                onClick = { act.scanCamera() },
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                                shape = RoundedCornerShape(14.dp)
                                            ) { Text(I18n.tr("QR камерой")) }
                                            FilledTonalButton(
                                                onClick = { act.scanImage() },
                                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                                shape = RoundedCornerShape(14.dp)
                                            ) { Text(I18n.tr("QR из фото")) }
                                        }
                                        TextButton(onClick = { act.serverCatalogViewModel.requestAdd() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Ввести самому")) }
                                        Spacer(Modifier.height(16.dp))
                                        val count = ui.serverCount
                                        Panel(Modifier.fillMaxWidth()) {
                                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                                when {
                                                    count > 0 -> {
                                                        Text(I18n.tr("Серверов добавлено: {0}".replace("{0}", count.toString())), color = Pal.Green, fontWeight = FontWeight.SemiBold)
                                                        Text(
                                                            I18n.tr("Можно перейти к подключению."),
                                                            Modifier.padding(top = 6.dp),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        if (!ui.hasServer) {
                                                            TextButton(onClick = model::selectFirst, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Выбрать первый сервер")) }
                                                        }
                                                    }
                                                    ui.refreshing -> {
                                                        LinearProgressIndicator(Modifier.fillMaxWidth())
                                                        Text(
                                                            I18n.tr("Получаем список серверов…"),
                                                            Modifier.padding(top = 12.dp),
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                    }
                                                    ui.hasSubscriptions -> {
                                                        Text(I18n.tr("Подписка добавлена, но серверов пока нет."))
                                                        Text(
                                                            I18n.tr("Проверьте сообщение об обновлении или попробуйте другую ссылку."),
                                                            Modifier.padding(top = 6.dp),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    else -> {
                                                        Text(I18n.tr("Сервер пока не добавлен"))
                                                        Text(
                                                            I18n.tr("Приложение не создаёт VPN-сервер. Нужна ваша подписка или ссылка."),
                                                            Modifier.padding(top = 6.dp),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    else -> {
                                        Text(
                                            I18n.tr("Готовность к подключению"),
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            I18n.tr("Проверьте основные условия. Разрешение Android на VPN будет запрошено при первом подключении."),
                                            Modifier.padding(top = 8.dp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(Modifier.height(16.dp))
                                        val status = ui.readiness(VpnService.prepare(act) == null, notifGranted)
                                        Panel(Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                ReadinessRow("Сервер", ui.selectedName ?: I18n.tr("Не выбран"), status.hasServer)
                                                ReadinessRow(
                                                    "Разрешение VPN",
                                                    if (status.vpnGranted) I18n.tr("Выдано") else I18n.tr("Спросим при подключении"),
                                                    status.vpnGranted
                                                )
                                                ReadinessRow(
                                                    "Уведомления",
                                                    if (status.notificationsGranted) I18n.tr("Разрешены") else I18n.tr("Не разрешены"),
                                                    status.notificationsGranted
                                                )
                                                if (!status.notificationsGranted) {
                                                    FilledTonalButton(
                                                        onClick = { notif.launch(android.Manifest.permission.POST_NOTIFICATIONS) },
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) { Text(I18n.tr("Разрешить уведомления")) }
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Panel(Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(16.dp)) {
                                                SwitchRow(
                                                    "Kill switch (внутри VPN)",
                                                    "При сбое закрывает трафик, пока служба VPN работает.",
                                                    ui.killSwitch
                                                ) { model.setKillSwitch(it) }
                                                Text(
                                                    I18n.tr("Для блокировки интернета даже после остановки службы включите в Android «Постоянный VPN» и «Блокировать соединения без VPN»."),
                                                    Modifier.padding(top = 10.dp),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                TextButton(onClick = {
                                                    runCatching { act.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
                                                        .onFailure { model.notify(I18n.tr("Не удалось открыть настройки VPN")) }
                                                }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Настройки VPN Android")) }
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Panel(Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(16.dp)) {
                                                Text(I18n.tr("Проверка перед подключением"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    I18n.tr("Проверяет сеть, DNS и доступность сервера. Результат не подтверждает работу VPN-туннеля."),
                                                    Modifier.padding(top = 6.dp),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                FilledTonalButton(
                                                    onClick = model::checkNetwork,
                                                    enabled = !check.busy,
                                                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp)
                                                ) { Text(if (check.busy) I18n.tr("Проверяем…") else I18n.tr("Проверить сеть и сервер")) }
                                                if (check.busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                                                check.report?.let { result ->
                                                    Text(
                                                        result,
                                                        Modifier.fillMaxWidth().padding(top = 12.dp),
                                                        style = MaterialTheme.typography.bodySmall
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        if (!status.hasServer) {
                                            TextButton(onClick = { changePage(1) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Вернуться к добавлению сервера")) }
                                        }
                                        TextButton(onClick = {
                                            runCatching { act.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                                                .onFailure { model.notify(I18n.tr("Не удалось открыть настройки батареи")) }
                                        }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Настройки работы в фоне")) }
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            repeat(3) { i ->
                                Box(
                                    Modifier.width(if (i == page) 34.dp else 18.dp)
                                        .height(5.dp)
                                        .clip(CircleShape)
                                        .background(if (i == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (page > 0) OutlinedButton(
                                onClick = { changePage(page - 1) },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text(I18n.tr("Назад")) }
                            val canConnect = ui.hasServer
                            Button(
                                onClick = {
                                    if (page < 2) changePage(page + 1)
                                    else model.finish(canConnect)
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text(when {
                                page < 2 -> I18n.tr("Далее")
                                canConnect -> I18n.tr("Подключиться")
                                else -> I18n.tr("Завершить позже")
                            }) }
                        }
                    }
                }
            }
    }
}

@Composable
private fun OnboardingFeature(icon: ImageVector, title: String, description: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                I18n.tr(description),
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ReadinessRow(title: String, detail: String, ready: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (ready) "✓" else "•",
            color = if (ready) Pal.Green else MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(I18n.tr(title), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
