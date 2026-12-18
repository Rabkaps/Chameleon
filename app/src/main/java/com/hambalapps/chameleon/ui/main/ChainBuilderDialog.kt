package com.hambalapps.chameleon.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hambalapps.chameleon.R
import com.hambalapps.chameleon.data.deserializeProxyChains
import com.hambalapps.chameleon.theme.M3ExpressiveShape
import com.hambalapps.chameleon.vpn.ProxyNameResolver

private enum class ChainHopTarget { RELAY, EXIT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChainBuilderDialog(
    editingChainLink: String?,
    proxyChainsStr: String,
    serverList: List<String>,
    onDismiss: () -> Unit,
    onSave: (name: String, relay: String, exit: String) -> Unit
) {
    val context = LocalContext.current

    // Exclude chains to prevent circular dependencies
    val poolNodes = remember(serverList) {
        serverList.filter { !it.startsWith("chain://") }
    }

    var chainName by remember { mutableStateOf("") }
    var selectedRelay by remember { mutableStateOf("") }
    var selectedExit by remember { mutableStateOf("") }
    var activePickerTarget by remember { mutableStateOf<ChainHopTarget?>(null) }

    LaunchedEffect(editingChainLink) {
        if (editingChainLink != null && editingChainLink.startsWith("chain://")) {
            val chainId = editingChainLink.substringAfter("chain://").substringBefore("#")
            val chains = deserializeProxyChains(proxyChainsStr)
            val existing = chains.find { it.id == chainId }
            if (existing != null) {
                chainName = existing.name
                selectedRelay = existing.relayLink
                selectedExit = existing.exitLink
            }
        } else {
            chainName = "Custom Chain"
            selectedRelay = poolNodes.firstOrNull() ?: ""
            selectedExit = poolNodes.getOrNull(1) ?: poolNodes.firstOrNull() ?: ""
        }
    }

    val isSameHopError = selectedRelay.isNotEmpty() && selectedRelay == selectedExit
    val isValid = chainName.trim().isNotEmpty() &&
        selectedRelay.isNotEmpty() &&
        selectedExit.isNotEmpty() &&
        !isSameHopError

    if (activePickerTarget != null) {
        var searchQuery by remember { mutableStateOf("") }
        val currentSelection = if (activePickerTarget == ChainHopTarget.RELAY) selectedRelay else selectedExit
        val filteredNodes = remember(poolNodes, searchQuery) {
            if (searchQuery.isBlank()) poolNodes
            else poolNodes.filter { link ->
                ProxyNameResolver.getProxyName(link, context).contains(searchQuery, ignoreCase = true) ||
                    link.contains(searchQuery, ignoreCase = true)
            }
        }

        ModalBottomSheet(
            onDismissRequest = { activePickerTarget = null },
            shape = M3ExpressiveShape.ExtraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (activePickerTarget == ChainHopTarget.RELAY) {
                        stringResource(R.string.relay_node)
                    } else {
                        stringResource(R.string.exit_node)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search nodes...") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    shape = ExpressiveButtonShape,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredNodes) { node ->
                        val nodeName = ProxyNameResolver.getProxyName(node, context)
                        val isNodeSelected = node == currentSelection
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(M3ExpressiveShape.Large)
                                .clickable {
                                    if (activePickerTarget == ChainHopTarget.RELAY) {
                                        selectedRelay = node
                                    } else {
                                        selectedExit = node
                                    }
                                    activePickerTarget = null
                                },
                            shape = M3ExpressiveShape.Large,
                            color = if (isNodeSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Hub,
                                        contentDescription = null,
                                        tint = if (isNodeSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = nodeName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isNodeSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isNodeSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isNodeSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (editingChainLink == null || editingChainLink == "new_chain")
                    stringResource(R.string.build_chain) else stringResource(R.string.edit_node_config),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Visual hop diagram
                Surface(
                    shape = M3ExpressiveShape.Large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Text("Device", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (selectedRelay.isNotEmpty()) ProxyNameResolver.getProxyName(selectedRelay, context) else "Relay",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (selectedExit.isNotEmpty()) ProxyNameResolver.getProxyName(selectedExit, context) else "Exit",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }

                OutlinedTextField(
                    value = chainName,
                    onValueChange = { chainName = it },
                    label = { Text("Chain Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = ExpressiveButtonShape
                )

                ChainHopSelectorCard(
                    label = stringResource(R.string.relay_node),
                    selectedName = if (selectedRelay.isNotEmpty()) ProxyNameResolver.getProxyName(selectedRelay, context) else "Select Server",
                    accentColor = MaterialTheme.colorScheme.primary,
                    onClick = { activePickerTarget = ChainHopTarget.RELAY }
                )

                ChainHopSelectorCard(
                    label = stringResource(R.string.exit_node),
                    selectedName = if (selectedExit.isNotEmpty()) ProxyNameResolver.getProxyName(selectedExit, context) else "Select Server",
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    isError = isSameHopError,
                    onClick = { activePickerTarget = ChainHopTarget.EXIT }
                )

                if (isSameHopError) {
                    Text(
                        text = "Relay and Exit nodes must be different to avoid a routing loop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isValid) {
                        onSave(chainName.trim(), selectedRelay, selectedExit)
                    }
                },
                enabled = isValid,
                modifier = Modifier.pressScaleEffect(),
                shape = ExpressiveButtonShape
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.pressScaleEffect()
            ) {
                Text(stringResource(R.string.cancel))
            }
        },
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
private fun ChainHopSelectorCard(
    label: String,
    selectedName: String,
    accentColor: androidx.compose.ui.graphics.Color,
    isError: Boolean = false,
    onClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (isError) MaterialTheme.colorScheme.error else accentColor
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(M3ExpressiveShape.Large)
                .clickable(onClick = onClick),
            shape = M3ExpressiveShape.Large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(
                width = 1.dp,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = selectedName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Choose node",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
