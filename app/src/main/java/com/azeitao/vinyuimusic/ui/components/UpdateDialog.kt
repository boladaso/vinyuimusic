package com.azeitao.vinyuimusic.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.azeitao.vinyuimusic.data.update.UpdateChecker
import com.azeitao.vinyuimusic.data.update.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Diálogo de atualização: consulta o version.json do site uma vez por abertura
 * e só aparece quando há uma versão mais nova que a instalada.
 */
@Composable
fun UpdateDialog() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        info = withContext(Dispatchers.IO) { UpdateChecker.check() }
    }

    val update = info ?: return
    if (dismissed) return

    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text("Atualização ${update.versionName} disponível") },
        text = {
            Column {
                if (update.notes.isNotBlank()) Text(update.notes)
                if (status.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        status,
                        color = if (status.startsWith("Falhou")) Color(0xFFE22134) else Color.Unspecified,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = status != "Baixando…",
                onClick = {
                    status = "Baixando…"
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { UpdateChecker.download(context, update) }
                        }
                        result
                            .onSuccess { apk ->
                                status = ""
                                dismissed = true
                                UpdateChecker.install(context, apk)
                            }
                            .onFailure { status = "Falhou: ${it.message}" }
                    }
                },
            ) { Text("Baixar e instalar") }
        },
        dismissButton = {
            TextButton(onClick = { dismissed = true }) { Text("Agora não") }
        },
    )
}
