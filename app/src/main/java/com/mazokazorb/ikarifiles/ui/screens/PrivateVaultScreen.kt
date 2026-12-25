package com.mazokazorb.ikarifiles.ui.screens

import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.data.PrefsStore
import com.mazokazorb.ikarifiles.model.*
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

// === PRIVATE VAULT (PIN-protected hidden folder) ===
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateVaultScreen(
    prefs: PrefsStore,
    isPt: Boolean,
    onBack: () -> Unit,
    onNavigate: (AppRoute) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vaultDir = remember { File(context.filesDir, "vault").apply { mkdirs() } }
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var vaultFiles by remember { mutableStateOf<List<File>>(emptyList()) }

    fun hashPin(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest(pin.toByteArray()).joinToString("") { "%02x".format(it) }

    fun reload() {
        vaultFiles = vaultDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    LaunchedEffect(unlocked) {
        if (unlocked) reload()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Cofre Privado" else "Private Vault", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        if (!unlocked) {
            val isSetup = prefs.vaultPinHash == null
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.Lock, null, tint = Color(0xFFFF5A5F), modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(14.dp))
                Text(
                    if (isSetup) (if (isPt) "Crie uma senha (PIN) para o Cofre" else "Create a Vault PIN")
                    else (if (isPt) "Digite a senha do Cofre" else "Enter Vault PIN"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (isPt) "Arquivos no cofre ficam ocultos da galeria e de outros apps."
                    else "Files inside the vault stay hidden from gallery and other apps.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it; pinError = null },
                    label = { Text("PIN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                pinError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                Spacer(Modifier.height(14.dp))
                Button(onClick = {
                        if (pinInput.length < 4) {
                            pinError = if (isPt) "Mínimo 4 dígitos/caracteres" else "Minimum 4 chars"
                        } else if (isSetup) {
                            prefs.vaultPinHash = hashPin(pinInput)
                            unlocked = true
                        } else if (hashPin(pinInput) == prefs.vaultPinHash) {
                            unlocked = true
                        } else {
                            pinError = if (isPt) "PIN incorreto" else "Wrong PIN"
                        }
                    },
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth().height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IkariTeal, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text(if (isSetup) (if (isPt) "Criar e Abrir" else "Create & Open") else (if (isPt) "Desbloquear" else "Unlock"), fontWeight = FontWeight.Bold)
                }
            }
        } else if (vaultFiles.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (isPt) "Cofre vazio!\nNo Explorador de Arquivos, toque nos 3 pontos de qualquer arquivo e escolha \"Mover p/ Cofre\"."
                    else "Vault is empty!\nIn File Explorer, tap the 3 dots on any file and select \"Move to Vault\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vaultFiles, key = { it.absolutePath }) { f ->
                    Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))) {
                        Row(
                            modifier = Modifier.fillMaxWidth().tvFocusHighlight(RoundedCornerShape(12.dp), focusScale = 1.02f).clickable {
                                when (classifyExtension(f.extension)) {
                                    FileCategory.VIDEO -> onNavigate(AppRoute.VideoPlayer(f.absolutePath))
                                    FileCategory.AUDIO -> onNavigate(AppRoute.MusicPlayer(f.absolutePath))
                                    FileCategory.IMAGE -> onNavigate(AppRoute.ImageEditor(f.absolutePath))
                                    FileCategory.PDF -> onNavigate(AppRoute.PdfViewer(f.absolutePath))
                                    FileCategory.DOCUMENT -> if (f.extension.equals("epub", true)) onNavigate(AppRoute.EpubReader(f.absolutePath)) else FormatUtils.openExternal(context, f)
                                    FileCategory.TEXT -> onNavigate(AppRoute.TextEditor(f.absolutePath))
                                    else -> FormatUtils.openExternal(context, f)
                                }
                            }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Lock, null, tint = Color(0xFFFF5A5F))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                Text(FormatUtils.formatBytes(f.length()), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = {
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val restoreDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                                            val dst = File(restoreDir, f.name)
                                            f.copyTo(dst, overwrite = true)
                                            f.delete()
                                        }.isSuccess
                                    }
                                    if (ok) {
                                        reload()
                                        Toast.makeText(context, if (isPt) "Restaurado para Downloads!" else "Restored to Downloads!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }) {
                                Icon(Icons.Rounded.Restore, contentDescription = "Restore", tint = IkariTeal)
                            }
                            IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = { scope.launch { withContext(Dispatchers.IO) { runCatching { f.delete() } }; reload() } }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

