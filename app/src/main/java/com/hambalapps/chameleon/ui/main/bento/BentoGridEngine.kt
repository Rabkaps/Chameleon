package com.hambalapps.chameleon.ui.main.bento

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.hambalapps.chameleon.theme.M3ExpressiveShape
import kotlin.math.max
import kotlin.math.roundToInt

val BentoCellHeight: Dp = 96.dp
val BentoGridGap: Dp = 12.dp

/**
 * Mathematically aligned 2-column Bento grid dimensions.
 * Every multi-row height equals `(heightSlots * BentoCellHeight) + ((heightSlots - 1) * BentoGridGap)`
 * so stacked 1x1 cards align flush beside 1x2 / 2x2 cards.
 */
enum class BentoGridSize(
    val key: String,
    val widthSlots: Int,
    val heightSlots: Int,
    val heightDp: Dp
) {
    SIZE_1X1("1x1", 1, 1, 96.dp),
    SIZE_2X1("2x1", 2, 1, 96.dp),
    SIZE_1X2("1x2", 1, 2, 204.dp),
    SIZE_2X2("2x2", 2, 2, 204.dp),
    SIZE_2X3("2x3", 2, 3, 312.dp);

    companion object {
        fun parse(str: String): BentoGridSize = when (str) {
            "1x1", "half", "compact" -> SIZE_1X1
            "2x1" -> SIZE_2X1
            "1x2" -> SIZE_1X2
            "2x2" -> SIZE_2X2
            "2x3" -> SIZE_2X3
            else -> SIZE_2X1
        }

        /**
         * Clamps arbitrary (widthSlots, heightSlots) drag targets to a valid BentoGridSize,
         * preventing invalid combinations like 1x3 from snapping back to 2x1.
         */
        fun clamp(widthSlots: Int, heightSlots: Int): BentoGridSize {
            val w = widthSlots.coerceIn(1, 2)
            val h = heightSlots.coerceIn(1, 3)
            return when {
                w == 1 && h == 1 -> SIZE_1X1
                w == 1 && h >= 2 -> SIZE_1X2
                w == 2 && h == 1 -> SIZE_2X1
                w == 2 && h == 2 -> SIZE_2X2
                else -> SIZE_2X3
            }
        }
    }
}

fun getBentoCardTitle(cardId: String): String = when (cardId) {
    "connect_button" -> "Main Connection"
    "selected_server" -> "Active Server"
    "traffic" -> "Live Traffic"
    "current_ip" -> "IP & Location"
    "cdn_fronting" -> "CDN Fronting"
    "live_logs" -> "Live Logs"
    "mode_selector" -> "Routing Mode"
    "warp_status" -> "WARP Bypass"
    "telegram_proxy" -> "Telegram Proxy"
    "auto_connect" -> "Fastest Server"
    else -> cardId
}

@Immutable
data class BentoGridItemSpec(
    val cardId: String,
    val size: BentoGridSize
)

private data class BentoPlacement(
    val col: Int,
    val row: Int,
    val size: BentoGridSize
)

/**
 * True 2-column Bento grid layout using an occupancy matrix so a 1x2 tall card
 * packs cleanly beside two stacked 1x1 cards with zero dead vertical gaps.
 */
@Composable
fun BentoGridLayout(
    items: List<BentoGridItemSpec>,
    modifier: Modifier = Modifier,
    cellHeight: Dp = BentoCellHeight,
    spacing: Dp = BentoGridGap,
    content: @Composable () -> Unit
) {
    Layout(
        content = content,
        modifier = modifier
    ) { measurables, constraints ->
        val gapPx = spacing.roundToPx()
        val cellHeightPx = cellHeight.roundToPx()
        val maxWidth = constraints.maxWidth
        val colWidthPx = ((maxWidth - gapPx) / 2).coerceAtLeast(0)
        val fullWidthPx = maxWidth.coerceAtLeast(0)

        // 2-column occupancy matrix
        val occupied = mutableListOf<BooleanArray>()
        fun ensureRows(rowsNeeded: Int) {
            while (occupied.size < rowsNeeded) {
                occupied.add(booleanArrayOf(false, false))
            }
        }

        fun canPlace(row: Int, col: Int, w: Int, h: Int): Boolean {
            if (col + w > 2) return false
            ensureRows(row + h)
            for (r in row until row + h) {
                for (c in col until col + w) {
                    if (occupied[r][c]) return false
                }
            }
            return true
        }

        fun markPlaced(row: Int, col: Int, w: Int, h: Int) {
            ensureRows(row + h)
            for (r in row until row + h) {
                for (c in col until col + w) {
                    occupied[r][c] = true
                }
            }
        }

        val placements = ArrayList<BentoPlacement>(measurables.size)
        for (i in measurables.indices) {
            val size = items.getOrNull(i)?.size ?: BentoGridSize.SIZE_2X1
            var placed = false
            var r = 0
            while (!placed) {
                for (c in 0 until 2) {
                    if (canPlace(r, c, size.widthSlots, size.heightSlots)) {
                        markPlaced(r, c, size.widthSlots, size.heightSlots)
                        placements.add(BentoPlacement(c, r, size))
                        placed = true
                        break
                    }
                }
                r++
            }
        }

        val placeables = measurables.mapIndexed { index, measurable ->
            val p = placements[index]
            val itemWidthPx = if (p.size.widthSlots == 2) fullWidthPx else colWidthPx
            val itemHeightPx = (p.size.heightSlots * cellHeightPx) + ((p.size.heightSlots - 1) * gapPx)
            measurable.measure(
                Constraints.fixed(
                    width = itemWidthPx.coerceAtLeast(0),
                    height = itemHeightPx.coerceAtLeast(0)
                )
            )
        }

        val totalRows = occupied.size
        val totalHeightPx = if (totalRows == 0) {
            0
        } else {
            (totalRows * cellHeightPx) + ((totalRows - 1) * gapPx)
        }

        layout(width = fullWidthPx, height = max(constraints.minHeight, totalHeightPx)) {
            placeables.forEachIndexed { index, placeable ->
                val p = placements[index]
                val x = if (p.col == 0) 0 else colWidthPx + gapPx
                val y = p.row * (cellHeightPx + gapPx)
                placeable.placeRelative(x = x, y = y)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BentoSizeSelectorSheet(
    cardId: String,
    currentSizeStr: String,
    onSetSize: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = M3ExpressiveShape.ExtraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AspectRatio,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Resize ${getBentoCardTitle(cardId)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Select a Bento grid dimension for this card",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val sizeOptions = listOf(
                BentoGridSize.SIZE_1X1 to ("1×1 Compact Tile" to "Half width, 1 row (96 dp)"),
                BentoGridSize.SIZE_2X1 to ("2×1 Wide Banner" to "Full width, 1 row (96 dp)"),
                BentoGridSize.SIZE_1X2 to ("1×2 Tall Module" to "Half width, 2 rows (204 dp)"),
                BentoGridSize.SIZE_2X2 to ("2×2 Large Hub" to "Full width, 2 rows (204 dp)"),
                BentoGridSize.SIZE_2X3 to ("2×3 Feature Module" to "Full width, 3 rows (312 dp)")
            )

            sizeOptions.forEach { (gridSize, info) ->
                val isSelected = BentoGridSize.parse(currentSizeStr) == gridSize
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSetSize(gridSize.key)
                            onDismiss()
                        },
                    shape = M3ExpressiveShape.Large,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        }
                    ),
                    border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            BentoSizePreviewIcon(size = gridSize, isSelected = isSelected)
                            Column {
                                Text(
                                    text = info.first,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = info.second,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun BentoSizePreviewIcon(size: BentoGridSize, isSelected: Boolean) {
    val activeColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.5f))
            .padding(4.dp)
    ) {
        for (r in 0 until 3) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                for (c in 0 until 2) {
                    val filled = r < size.heightSlots && c < size.widthSlots
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (filled) activeColor else inactiveColor)
                    )
                }
            }
        }
    }
}

/**
 * Wraps each Bento card with clean Edit Mode controls:
 * - Keys pointerInput on (cardId, cardSize) and (cardId, index, totalCards) to avoid stale closures.
 * - Uses density-independent dp drag thresholds and haptic feedback on snap.
 * - Uses compact floating pills instead of a heavy top bar so 1x1 tiles stay legible.
 */
@Composable
fun EditableBentoCardWrapper(
    cardId: String,
    index: Int,
    totalCards: Int,
    cardSize: String,
    isEditMode: Boolean,
    onMoveToIndex: (Int) -> Unit,
    onSetSize: (String) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (!isEditMode) {
        Box(modifier = modifier.fillMaxSize()) {
            content()
        }
        return
    }

    val bentoSize = remember(cardSize) { BentoGridSize.parse(cardSize) }
    val currentGridLabel = "${bentoSize.widthSlots}×${bentoSize.heightSlots}"
    var showSizeSheet by remember { mutableStateOf(false) }

    if (showSizeSheet) {
        BentoSizeSelectorSheet(
            cardId = cardId,
            currentSizeStr = bentoSize.key,
            onSetSize = onSetSize,
            onDismiss = { showSizeSheet = false }
        )
    }

    var isResizing by remember { mutableStateOf(false) }
    var totalDragX by remember { mutableStateOf(0f) }
    var totalDragY by remember { mutableStateOf(0f) }
    var prospectiveSize by remember(bentoSize) { mutableStateOf(bentoSize) }

    var isReorderDragging by remember { mutableStateOf(false) }
    var reorderDragY by remember { mutableStateOf(0f) }

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val resizeStepPx = with(density) { 48.dp.toPx() }
    val reorderStepPx = with(density) { 84.dp.toPx() }

    val prospectiveShift = if (isReorderDragging) (reorderDragY / reorderStepPx).roundToInt() else 0
    val prospectiveTargetIndex = (index + prospectiveShift).coerceIn(0, (totalCards - 1).coerceAtLeast(0))

    // Haptic tick when snapping to a new size or drop index
    LaunchedEffect(prospectiveSize) {
        if (isResizing) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    LaunchedEffect(prospectiveTargetIndex) {
        if (isReorderDragging) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val animatedHeightDp by animateDpAsState(
        targetValue = if (isResizing) {
            (bentoSize.heightDp + (totalDragY / density.density / 2f).dp).coerceIn(88.dp, 360.dp)
        } else {
            bentoSize.heightDp
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "bentoHeight"
    )

    val liveScale by animateFloatAsState(
        targetValue = if (isReorderDragging) 1.03f else if (isResizing) 0.99f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "bentoScale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(animatedHeightDp)
            .zIndex(if (isReorderDragging || isResizing) 10f else 0f)
            .offset { IntOffset(0, if (isReorderDragging) reorderDragY.roundToInt() else 0) }
            .graphicsLayer {
                scaleX = liveScale
                scaleY = liveScale
            }
            .animateContentSize(animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow))
            .clip(M3ExpressiveShape.ExtraLarge)
            .border(
                width = if (isResizing || isReorderDragging) 2.dp else 1.5.dp,
                color = when {
                    isResizing -> MaterialTheme.colorScheme.tertiary
                    isReorderDragging -> MaterialTheme.colorScheme.secondary
                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                },
                shape = M3ExpressiveShape.ExtraLarge
            )
    ) {
        // Card content underneath with slight dim in edit mode
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 0.85f }
        ) {
            content()
        }

        // Top floating drag-reorder pill (top-start)
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .pointerInput(cardId, index, totalCards) {
                    detectDragGestures(
                        onDragStart = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            isReorderDragging = true
                            reorderDragY = 0f
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            reorderDragY += dragAmount.y
                        },
                        onDragEnd = {
                            val shift = (reorderDragY / reorderStepPx).roundToInt()
                            val targetIdx = (index + shift).coerceIn(0, (totalCards - 1).coerceAtLeast(0))
                            isReorderDragging = false
                            reorderDragY = 0f
                            if (targetIdx != index) {
                                onMoveToIndex(targetIdx)
                            }
                        },
                        onDragCancel = {
                            isReorderDragging = false
                            reorderDragY = 0f
                        }
                    )
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
            tonalElevation = 4.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DragIndicator,
                    contentDescription = "Drag to reorder",
                    tint = if (isReorderDragging) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (isReorderDragging) "#${prospectiveTargetIndex + 1}" else getBentoCardTitle(cardId),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Top-end floating size pill + remove button
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.clickable { showSizeSheet = true },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                tonalElevation = 4.dp
            ) {
                Text(
                    text = "$currentGridLabel ▾",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Surface(
                modifier = Modifier
                    .size(24.dp)
                    .clickable { onRemove() },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                tonalElevation = 4.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove Card",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        // Center live snap preview badge while resizing
        AnimatedVisibility(
            visible = isResizing,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AspectRatio,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${prospectiveSize.widthSlots}×${prospectiveSize.heightSlots}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        // Bottom-right drag-to-resize grip
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .size(28.dp)
                .pointerInput(cardId, bentoSize) {
                    detectDragGestures(
                        onDragStart = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            isResizing = true
                            totalDragX = 0f
                            totalDragY = 0f
                            prospectiveSize = bentoSize
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            totalDragX += dragAmount.x
                            totalDragY += dragAmount.y

                            val targetW = when {
                                totalDragX > resizeStepPx -> 2
                                totalDragX < -resizeStepPx -> 1
                                else -> bentoSize.widthSlots
                            }
                            val deltaRows = (totalDragY / resizeStepPx).roundToInt()
                            val targetH = (bentoSize.heightSlots + deltaRows).coerceIn(1, 3)
                            prospectiveSize = BentoGridSize.clamp(targetW, targetH)
                        },
                        onDragEnd = {
                            val finalSize = prospectiveSize
                            isResizing = false
                            totalDragX = 0f
                            totalDragY = 0f
                            if (finalSize != bentoSize) {
                                onSetSize(finalSize.key)
                            }
                        },
                        onDragCancel = {
                            isResizing = false
                            prospectiveSize = bentoSize
                            totalDragX = 0f
                            totalDragY = 0f
                        }
                    )
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
            tonalElevation = 6.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.OpenInFull,
                    contentDescription = "Drag to resize card",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
