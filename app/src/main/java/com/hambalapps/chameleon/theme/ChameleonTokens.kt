package com.hambalapps.chameleon.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hambalapps.chameleon.vpn.CensorshipDiagnosticResult

/**
 * Harmonized semantic status colors that adapt cleanly to both Light and Dark
 * Material 3 Expressive themes without clashing with Dynamic Monet or AMOLED black.
 */
@Immutable
data class ChameleonStatusColors(
    val pingGood: Color,
    val pingMedium: Color,
    val pingBad: Color,
    val logInfo: Color,
    val logWarn: Color,
    val logError: Color,
    val logDebug: Color
)

val LightChameleonStatusColors = ChameleonStatusColors(
    pingGood = Color(0xFF1B873F),
    pingMedium = Color(0xFFB45309),
    pingBad = Color(0xFFC62828),
    logInfo = Color(0xFF1B873F),
    logWarn = Color(0xFFB45309),
    logError = Color(0xFFC62828),
    logDebug = Color(0xFF475569)
)

val DarkChameleonStatusColors = ChameleonStatusColors(
    pingGood = Color(0xFF4ADE80),
    pingMedium = Color(0xFFFBBF24),
    pingBad = Color(0xFFF87171),
    logInfo = Color(0xFF4ADE80),
    logWarn = Color(0xFFFBBF24),
    logError = Color(0xFFF87171),
    logDebug = Color(0xFF94A3B8)
)

val LocalChameleonStatusColors = staticCompositionLocalOf { DarkChameleonStatusColors }

/**
 * Shared latency & censorship diagnostic pill badge used across Servers,
 * Quick Nodes popup, and CDN Fronting clean IP lists.
 */
@Composable
fun PingBadge(
    pingMs: Int?,
    diagnosticStatus: CensorshipDiagnosticResult? = null,
    modifier: Modifier = Modifier
) {
    if (pingMs == null) return
    val statusColors = LocalChameleonStatusColors.current
    val isTimeout = pingMs < 0
    val badgeColor = when {
        isTimeout -> statusColors.pingBad
        pingMs < 150 -> statusColors.pingGood
        pingMs < 350 -> statusColors.pingMedium
        else -> statusColors.pingBad
    }
    val statusText = if (isTimeout) {
        when (diagnosticStatus) {
            CensorshipDiagnosticResult.DNS_POISONED -> "DNS Block"
            CensorshipDiagnosticResult.DPI_SNI_BLOCKED -> "SNI Block"
            CensorshipDiagnosticResult.IP_BLACKBOXED -> "IP Block"
            CensorshipDiagnosticResult.SERVER_DOWN -> "Offline"
            CensorshipDiagnosticResult.LOCAL_OFFLINE -> "No Net"
            else -> "IP Block"
        }
    } else {
        "${pingMs} ms"
    }

    Text(
        text = statusText,
        color = badgeColor,
        style = ChameleonMonoTypography.labelMedium.copy(fontWeight = FontWeight.Bold),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(badgeColor.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}
