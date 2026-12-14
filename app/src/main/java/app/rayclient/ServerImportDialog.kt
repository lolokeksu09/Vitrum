@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.rotate
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri

@Composable
internal fun MainActivity.AddDialog(onClose: () -> Unit) {
    // Import links may contain credentials; do not write drafts to saved instance state.
    var text by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    RayDialogFrame(
        title = I18n.tr("Добавить"),
        onDismiss = onClose,
        content = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(I18n.tr("Адрес подписки, выданный панелью или ботом, либо ссылки серверов: vless://, vmess://, trojan://, ss://, hy2://. Можно сразу несколько, по одной в строке."),
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Название, если нужно")) })
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 6, label = { Text(I18n.tr("Ссылка")) })
                TextButton({ text = clipboardText() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(I18n.tr("Взять из буфера")) }
                AdaptiveActionPair(
                    first = { FilledTonalButton({ onClose(); scanCamera() }, it.heightIn(min = 48.dp)) { Text(I18n.tr("QR камерой")) } },
                    second = { FilledTonalButton({ onClose(); scanImage() }, it.heightIn(min = 48.dp)) { Text(I18n.tr("QR из фото")) } }
                )
            }
        },
        confirmButton = { TextButton({ serverCatalogViewModel.addInput(text, name); onClose() }, modifier = Modifier.heightIn(min = 48.dp), enabled = text.isNotBlank()) { Text(I18n.tr("Добавить")) } },
        dismissButton = { TextButton(onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) } }
    )

}
