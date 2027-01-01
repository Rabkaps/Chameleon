package com.hambalapps.chameleon.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hambalapps.chameleon.data.SettingsManager
import com.hambalapps.chameleon.theme.ChameleonMonoTypography
import com.hambalapps.chameleon.theme.LocalChameleonStatusColors
import com.hambalapps.chameleon.vpn.privilege.DeepDiagnosticReport
import com.hambalapps.chameleon.vpn.privilege.DeepNetworkDiagnostics
import com.hambalapps.chameleon.vpn.privilege.DiagnosticCheck
import com.hambalapps.chameleon.vpn.privilege.DiagnosticSeverity
import com.hambalapps.chameleon.vpn.privilege.GlobalProxyController
import com.hambalapps.chameleon.vpn.privilege.PrivateDnsController
import com.hambalapps.chameleon.vpn.privilege.RemediationAction
import com.hambalapps.chameleon.vpn.privilege.SheveryBridge
import com.hambalapps.chameleon.vpn.privilege.SheveryStatus
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkDiagnosticsSheet(
    settingsManager: SettingsManager,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statusColors = LocalChameleonStatusColors.current

    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<DeepDiagnosticReport?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    fun runDiagnostics() {
        if (isRunning) return
        scope.launch {
            isRunning = true
            try {
                report = DeepNetworkDiagnostics.run(context)
            } finally {
                isRunning = false
            }
        }
    }

    LaunchedEffect(Unit) {
        runDiagnostics()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Network Diagnostics",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val subtitle = when (val st = report?.sheveryStatus) {
                        is SheveryStatus.Ready -> if (st.uid == 0) "Shevery connected (Root)" else "Shevery connected (ADB)"
                        SheveryStatus.PermissionRequired -> "Shevery permission required"
                        SheveryStatus.MissingShellCapability -> "Shevery missing shell capability"
                        SheveryStatus.Disconnected -> "Shevery not running (limited checks)"
                        SheveryStatus.NotInstalled -> "Shevery not installed (limited checks)"
                        null -> if (isRunning) "Running checks..." else "Ready"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (report != null) {
                        IconButton(onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val text = report!!.toPlainTextReport()
                            cb.setPrimaryClip(ClipData.newPlainText("Chameleon Diagnostics", text))
                            Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy report")
                        }
                    }
                    IconButton(onClick = { runDiagnostics() }, enabled = !isRunning) {
                        if (isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Re-run diagnostics")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            val currentReport = report
            if (currentReport == null && isRunning) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Inspecting network state...", style = MaterialTheme.typography.bodyMedium)
                }
            } else if (currentReport != null) {
                currentReport.checks.forEachIndexed { index, check ->
                    DiagnosticCheckRow(
                        check = check,
                        expanded = expandedId == check.id,
                        statusColors = statusColors,
                        onToggleExpand = {
                            expandedId = if (expandedId == check.id) null else check.id
                        },
                        onRemediate = { action ->
                            scope.launch {
                                when (action) {
                                    RemediationAction.CLEAR_STALE_PROXY -> {
                                        val ok = GlobalProxyController.clearIfManaged(context, forceClear = true)
                                        Toast.makeText(
                                            context,
                                            if (ok) "System proxy cleared" else "Failed to clear proxy — check Shevery",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        runDiagnostics()
                                    }
                                    RemediationAction.RESTORE_PRIVATE_DNS -> {
                                        val ok = PrivateDnsController.restoreIfManaged(context)
                                        Toast.makeText(
                                            context,
                                            if (ok) "Private DNS restored" else "Failed to restore Private DNS — check Shevery",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        runDiagnostics()
                                    }
                                    RemediationAction.ENABLE_PRIVATE_DNS_MITIGATION -> {
                                        settingsManager.setAutoPrivateDnsMitigation(true)
                                        Toast.makeText(context, "Auto Private DNS mitigation enabled", Toast.LENGTH_SHORT).show()
                                        runDiagnostics()
                                    }
                                    RemediationAction.CONNECT_SHEVERY -> {
                                        val st = SheveryBridge.connectAndRefresh(context)
                                        if (st is SheveryStatus.PermissionRequired) {
                                            SheveryBridge.requestPermission()
                                        } else {
                                            runDiagnostics()
                                        }
                                    }
                                    RemediationAction.NONE -> Unit
                                }
                            }
                        }
                    )
                    if (index < currentReport.checks.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticCheckRow(
    check: DiagnosticCheck,
    expanded: Boolean,
    statusColors: com.hambalapps.chameleon.theme.ChameleonStatusColors,
    onToggleExpand: () -> Unit,
    onRemediate: (RemediationAction) -> Unit
) {
    val icon = when (check.severity) {
        DiagnosticSeverity.OK -> Icons.Default.CheckCircle
        DiagnosticSeverity.WARN -> Icons.Default.Warning
        DiagnosticSeverity.ERROR -> Icons.Default.Error
        DiagnosticSeverity.REQUIRES_SHEVERY -> Icons.Default.Lock
    }
    val iconTint = when (check.severity) {
        DiagnosticSeverity.OK -> statusColors.pingGood
        DiagnosticSeverity.WARN -> statusColors.logWarn
        DiagnosticSeverity.ERROR -> MaterialTheme.colorScheme.error
        DiagnosticSeverity.REQUIRES_SHEVERY -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = check.rawOutput.isNotBlank()) { onToggleExpand() }
            .padding(vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = check.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = check.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (check.remediation != RemediationAction.NONE) {
                    val label = when (check.remediation) {
                        RemediationAction.CLEAR_STALE_PROXY -> "Clear stale proxy"
                        RemediationAction.RESTORE_PRIVATE_DNS -> "Restore Private DNS"
                        RemediationAction.ENABLE_PRIVATE_DNS_MITIGATION -> "Enable auto-mitigation"
                        RemediationAction.CONNECT_SHEVERY -> "Connect Shevery"
                        RemediationAction.NONE -> ""
                    }
                    TextButton(
                        onClick = { onRemediate(check.remediation) },
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Text(label, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        AnimatedVisibility(visible = expanded && check.rawOutput.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = ExpressiveButtonShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 32.dp, top = 8.dp)
            ) {
                Text(
                    text = check.rawOutput.take(3500),
                    style = ChameleonMonoTypography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}
