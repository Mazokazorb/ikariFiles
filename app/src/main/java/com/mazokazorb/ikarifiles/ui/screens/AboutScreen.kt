package com.mazokazorb.ikarifiles.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.BuildConfig
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import com.mazokazorb.ikarifiles.util.FormatUtils


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    isPt: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var showBugDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(modifier = Modifier.tvFocusHighlight(CircleShape), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
                title = { Text(if (isPt) "Sobre" else "About", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(Icons.Rounded.FolderCopy, null, tint = IkariTeal, modifier = Modifier.size(64.dp))
            Text("IkariFiles", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • ${if (BuildConfig.IS_PLAY_STORE) "Play Store" else "Direct"}",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                if (isPt) "Desenvolvido por Mazokazorb\n100% offline, sem anúncios, sem rastreamento."
                else "Built by Mazokazorb\n100% offline, no ads, no tracking.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(8.dp))

            Button(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ko-fi.com/mazokazorb")))
                    }
                },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF72A4F2), contentColor = Color.Black)
            ) {
                Icon(Icons.Rounded.Favorite, null)
                Spacer(Modifier.width(8.dp))
                Text(if (isPt) "Apoiar no Ko-fi" else "Support on Ko-fi", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(onClick = {
                    FormatUtils.copyToClipboard(
                        context, "Diagnostics", FormatUtils.diagnosticsText(),
                        if (isPt) "Diagnóstico copiado!" else "Diagnostics copied!"
                    )
                },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth()
            ) {
                Icon(Icons.Rounded.ContentCopy, null)
                Spacer(Modifier.width(8.dp))
                Text(if (isPt) "Copiar diagnóstico" else "Copy diagnostics")
            }

            OutlinedButton(onClick = { showBugDialog = true },
                modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)).fillMaxWidth()
            ) {
                Icon(Icons.Rounded.BugReport, null)
                Spacer(Modifier.width(8.dp))
                Text(if (isPt) "Relatar problema" else "Report issue")
            }
        }
    }

    if (showBugDialog) {
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            shape = RoundedCornerShape(16.dp),
            onDismissRequest = { showBugDialog = false },
            title = { Text(if (isPt) "Relatar problema" else "Report issue") },
            text = {
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text(if (isPt) "Descreva o que aconteceu" else "Describe the issue") },
                    modifier = Modifier.fillMaxWidth().height(120.dp)
                )
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = {
                    showBugDialog = false
                    activity?.let { FormatUtils.sendBugReport(it, desc) }
                }) { Text(if (isPt) "Enviar" else "Send") }
            },
            dismissButton = { TextButton(modifier = Modifier.tvFocusHighlight(RoundedCornerShape(12.dp)), onClick = { showBugDialog = false }) { Text(if (isPt) "Cancelar" else "Cancel") } }
        )
    }
}
