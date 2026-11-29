package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OrangePrimary
import com.example.ui.theme.RedAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun BackupDialog(
    onExportBackup: suspend () -> String,
    onRestoreBackup: (String) -> Unit,
    onDismiss: () -> Unit,
    onPrepareBackupFile: (suspend () -> java.io.File?)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRestoreMode by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var jsonInput by remember { mutableStateOf("") }
    var showErrorDialog by remember { mutableStateOf(false) }

    suspend fun resolveReadyFile(): java.io.File? {
        val provided = onPrepareBackupFile?.invoke()
        if (provided != null && provided.exists() && provided.length() > 0L) return provided
        val json = onExportBackup()
        return withContext(Dispatchers.IO) {
            try {
                val fallback = java.io.File(context.cacheDir, "citra_ready_backup.json")
                fallback.writeText(json, Charsets.UTF_8)
                fallback
            } catch (_: Exception) {
                null
            }
        }
    }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isBusy = true
                val savedOk = withContext(Dispatchers.IO) {
                    try {
                        val readyFile = resolveReadyFile()
                        if (readyFile != null && readyFile.exists()) {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                readyFile.inputStream().use { input ->
                                    input.copyTo(out)
                                }
                            }
                            true
                        } else {
                            false
                        }
                    } catch (_: Exception) {
                        false
                    }
                }
                isBusy = false
                if (savedOk) {
                    Toast.makeText(context, "Backup salvo no telefone com sucesso!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Não foi possível salvar o arquivo de backup.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isBusy = true
                val content = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            stream.bufferedReader(Charsets.UTF_8).readText()
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
                val valid = if (content != null) {
                    withContext(Dispatchers.Default) { isValidCitraBackup(content) }
                } else {
                    false
                }
                isBusy = false
                if (content != null && valid) {
                    onRestoreBackup(content)
                    Toast.makeText(context, "Backup restaurado com sucesso!", Toast.LENGTH_SHORT).show()
                    onDismiss()
                } else {
                    showErrorDialog = true
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isRestoreMode) "Restaurar Backup Local" else "Backup Local do App",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isRestoreMode) {
                    Text(
                        text = "Exporte todos os seus dados (Tarefas, Hábitos, Sessões de Foco/Estatísticas, Calendário, Notas normais/arquivadas/lixeira e versões, Finanças e notas vinculadas, Categorias, Conquistas, Nome de Usuário e Configurações) em um arquivo JSON pronto e completo.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Onde ficam salvas as suas notas?",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "As anotações são arquivos Markdown (.md) independentes gravados em 'Documentos/Citra Docs/' no armazenamento do seu aparelho. O backup completo fica pré-preparado em arquivo local para exportação instantânea.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }

                    if (isBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = OrangePrimary
                        )
                    }

                    // Button 1: Carregar Arquivo de Backup do Armazenamento (.txt / .json)
                    Button(
                        onClick = {
                            filePickerLauncher.launch(arrayOf("text/plain", "application/json", "*/*"))
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = OrangePrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Carregar Arquivo de Backup (.txt / .json)")
                    }

                    // Button 2: Salvar Arquivo Direto no Telefone (.json)
                    Button(
                        onClick = {
                            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US)
                                .format(java.util.Date())
                            saveFileLauncher.launch("Citra_Backup_$stamp.json")
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Salvar Arquivo no Telefone (.json)")
                    }

                    // Button 3: Exportar e Compartilhar via arquivo (sem gargalo de texto em memória)
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isBusy = true
                                val readyFile = withContext(Dispatchers.IO) { resolveReadyFile() }
                                isBusy = false
                                if (readyFile != null && readyFile.exists()) {
                                    try {
                                        val uri = androidx.core.content.FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            readyFile
                                        )
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_SUBJECT, "Citra_Backup.json")
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Compartilhar Arquivo de Backup"))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Erro ao abrir compartilhamento do arquivo.", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, "Erro ao preparar arquivo de backup.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Compartilhar Arquivo de Backup")
                    }

                    // Button 4: Copiar JSON
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isBusy = true
                                val readyFile = withContext(Dispatchers.IO) { resolveReadyFile() }
                                val json = withContext(Dispatchers.IO) {
                                    try {
                                        readyFile?.readText(Charsets.UTF_8) ?: onExportBackup()
                                    } catch (_: Exception) {
                                        onExportBackup()
                                    }
                                }
                                isBusy = false
                                if (json.length > 450_000) {
                                    Toast.makeText(context, "Backup muito grande para copiar na área de transferência. Use 'Salvar Arquivo no Telefone'.", Toast.LENGTH_LONG).show()
                                } else {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Citra Backup", json))
                                    Toast.makeText(context, "Backup copiado para a área de transferência!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copiar JSON do Backup")
                    }

                    // Button 5: Colar JSON manualmente
                    OutlinedButton(
                        onClick = { isRestoreMode = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Colar Texto JSON Manualmente")
                    }
                } else {
                    Text(
                        text = "Você pode abrir um arquivo de backup do seu armazenamento ou colar o conteúdo JSON abaixo:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = {
                            filePickerLauncher.launch(arrayOf("text/plain", "application/json", "*/*"))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OrangePrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Procurar Arquivo (.txt / .json)")
                    }

                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it },
                        placeholder = { Text("{\"version\": 1, \"tasks\": ...}") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            if (isRestoreMode) {
                Button(
                    onClick = {
                        if (isValidCitraBackup(jsonInput)) {
                            onRestoreBackup(jsonInput)
                            onDismiss()
                        } else {
                            showErrorDialog = true
                        }
                    },
                    enabled = jsonInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = RedAction)
                ) {
                    Text("Restaurar Dados")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (isRestoreMode) isRestoreMode = false else onDismiss()
            }) {
                Text(if (isRestoreMode) "Voltar" else "Fechar")
            }
        }
    )

    if (showErrorDialog) {
        AlertDialog(
            onDismissRequest = { showErrorDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = RedAction,
                        modifier = Modifier.size(24.dp)
                    )
                    Text("Backup Não Reconhecido", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    text = "Os dados do arquivo selecionado não foram reconhecidos pelo Citra. Certifique-se de escolher um arquivo .txt ou .json válido gerado pelo backup do aplicativo.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = { showErrorDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = RedAction)
                ) {
                    Text("Entendi")
                }
            }
        )
    }
}

/**
 * Validates whether the given string represents a valid Citra backup format.
 */
private fun isValidCitraBackup(content: String): Boolean {
    val trimmed = content.trim()
    if (trimmed.isBlank() || (!trimmed.startsWith("{") && !trimmed.startsWith("["))) {
        return false
    }
    return try {
        if (trimmed.startsWith("{")) {
            val root = JSONObject(trimmed)
            root.has("version") || root.has("tasks") || root.has("habits") ||
                root.has("notes") || root.has("focusSessions") || root.has("categories") ||
                root.has("financeEntries") || root.has("financeCategories") ||
                root.has("achievements") || root.has("preferences")
        } else {
            // Might be an array of notes or entities
            val arr = org.json.JSONArray(trimmed)
            arr.length() > 0
        }
    } catch (_: Exception) {
        false
    }
}
