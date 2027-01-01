package com.hambalapps.chameleon.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hambalapps.chameleon.R
import com.hambalapps.chameleon.theme.ChameleonMonoTypography
import com.hambalapps.chameleon.theme.LocalChameleonStatusColors
import com.hambalapps.chameleon.vpn.VpnServiceWrapper
import kotlinx.coroutines.launch

@Composable
fun LogsConsole(
    isActive: Boolean,
    context: Context,
    cardStyle: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onOpenDiagnostics: (() -> Unit)? = null
) {
    val rawVpnLogs by VpnServiceWrapper.vpnLogs.collectAsStateWithLifecycle()
    val vpnLogs = if (isActive) rawVpnLogs else ""
    val logLines = remember(vpnLogs) {
        if (vpnLogs.isEmpty()) emptyList() else vpnLogs.split("\n")
    }

    var selectedFilter by remember { mutableStateOf("ALL") }
    var isSearchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isAutoScrollEnabled by remember { mutableStateOf(true) }

    val filteredLogLines = remember(logLines, selectedFilter, searchQuery) {
        logLines.filter { line ->
            val matchesLevel = when (selectedFilter) {
                "ALL" -> true
                "INFO" -> line.contains("INFO", ignoreCase = true)
                "WARN" -> line.contains("WARN", ignoreCase = true)
                "ERROR" -> line.contains("ERROR", ignoreCase = true) || line.contains("FATAL", ignoreCase = true)
                "DEBUG" -> line.contains("DEBUG", ignoreCase = true)
                else -> true
            }
            val matchesQuery = searchQuery.isBlank() || line.contains(searchQuery, ignoreCase = true)
            matchesLevel && matchesQuery
        }
    }

    val statusColors = LocalChameleonStatusColors.current
    val containerColor = when (cardStyle) {
        "solid" -> MaterialTheme.colorScheme.surfaceContainerHigh
        "glass" -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (isDark) 0.72f else 0.88f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val terminalBgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems == 0) true
            else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= totalItems - 2
            }
        }
    }

    // Pause auto-scroll automatically if user scrolls up manually
    LaunchedEffect(listState.isScrollInProgress, isAtBottom) {
        if (listState.isScrollInProgress && !isAtBottom) {
            isAutoScrollEnabled = false
        }
    }

    LaunchedEffect(filteredLogLines.size, isAutoScrollEnabled) {
        if (isAutoScrollEnabled && filteredLogLines.isNotEmpty()) {
            listState.scrollToItem(filteredLogLines.size - 1)
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = borderColor, shape = ExpressiveCardShape),
        shape = ExpressiveCardShape,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.engine_logs),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onOpenDiagnostics != null) {
                        IconButton(
                            onClick = onOpenDiagnostics,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Troubleshoot,
                                contentDescription = "Network Diagnostics",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            isSearchVisible = !isSearchVisible
                            if (!isSearchVisible) searchQuery = ""
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (isSearchVisible) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = "Search Logs",
                            tint = if (isSearchVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            isAutoScrollEnabled = !isAutoScrollEnabled
                            if (isAutoScrollEnabled && filteredLogLines.isNotEmpty()) {
                                scope.launch { listState.animateScrollToItem(filteredLogLines.size - 1) }
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (isAutoScrollEnabled) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isAutoScrollEnabled) "Pause auto-scroll" else "Resume auto-scroll",
                            tint = if (isAutoScrollEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    TextButton(
                        onClick = {
                            val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val logsToCopy = filteredLogLines.joinToString("\n")
                            val clip = ClipData.newPlainText("VPN Logs", logsToCopy)
                            clipboardManager.setPrimaryClip(clip)
                            Toast.makeText(context, "Copied to Clipboard", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.pressScaleEffect(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.copy), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    TextButton(
                        onClick = { VpnServiceWrapper.clearLogs() },
                        modifier = Modifier.pressScaleEffect(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(imageVector = Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.clear), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }

            AnimatedVisibility(visible = isSearchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter log lines...") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    shape = ExpressiveButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Spacer(modifier = Modifier.height(8.dp))

            // Log level filter chips
            val filterLevels = listOf("ALL", "INFO", "WARN", "ERROR", "DEBUG")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filterLevels.forEach { level ->
                    val isSelected = selectedFilter == level
                    val chipBg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                    val chipText = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    val chipBorder = if (isSelected) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    }

                    Surface(
                        shape = ExpressiveChipShape,
                        color = chipBg,
                        border = chipBorder,
                        modifier = Modifier
                            .padding(vertical = 2.dp)
                            .clip(ExpressiveChipShape)
                            .clickable { selectedFilter = level }
                    ) {
                        Text(
                            text = level,
                            color = chipText,
                            style = ChameleonMonoTypography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f)
                    .background(terminalBgColor, shape = RoundedCornerShape(18.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (filteredLogLines.isEmpty()) {
                        item {
                            Text(
                                text = if (logLines.isEmpty()) stringResource(R.string.logs_placeholder) else "No logs match this filter",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = ChameleonMonoTypography.bodySmall
                            )
                        }
                    } else {
                        itemsIndexed(filteredLogLines) { _, line ->
                            val textColor = when {
                                line.contains("WARN", ignoreCase = true) -> statusColors.logWarn
                                line.contains("ERROR", ignoreCase = true) || line.contains("FATAL", ignoreCase = true) -> statusColors.logError
                                line.contains("INFO", ignoreCase = true) -> statusColors.logInfo
                                line.contains("DEBUG", ignoreCase = true) -> statusColors.logDebug
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Text(
                                text = line,
                                color = textColor,
                                style = ChameleonMonoTypography.bodySmall
                            )
                        }
                    }
                }

                // Floating Jump-to-Latest pill when paused or scrolled up
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isAutoScrollEnabled && filteredLogLines.isNotEmpty() && !isAtBottom,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp)
                ) {
                    Surface(
                        onClick = {
                            isAutoScrollEnabled = true
                            scope.launch {
                                if (filteredLogLines.isNotEmpty()) {
                                    listState.animateScrollToItem(filteredLogLines.size - 1)
                                }
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        tonalElevation = 6.dp,
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Jump to latest",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}
