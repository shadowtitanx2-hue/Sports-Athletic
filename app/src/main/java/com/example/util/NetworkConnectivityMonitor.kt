package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.SignalCellularConnectedNoInternet0Bar
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusInfoBg
import com.example.ui.theme.StatusInfoFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningFg
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

data class ConnectivitySnapshot(
    val isOnline: Boolean = true,
    val isMetered: Boolean = false,
    val isSlowConnection: Boolean = false,
    val lastCheckedLabel: String = ""
)

/**
 * Observes Android network connectivity via ConnectivityManager.registerDefaultNetworkCallback.
 * Uses ACCESS_NETWORK_STATE (normal install-time permission, already declared in manifest).
 */
class NetworkConnectivityMonitor(context: Context) {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    fun currentSnapshot(): ConnectivitySnapshot {
        val manager = cm ?: return ConnectivitySnapshot(isOnline = true, lastCheckedLabel = LimaTime.todayDateStr())
        return runCatching {
            val active = manager.activeNetwork ?: return ConnectivitySnapshot(
                isOnline = false,
                isMetered = false,
                isSlowConnection = false,
                lastCheckedLabel = LimaTime.todayDateStr()
            )
            val caps = manager.getNetworkCapabilities(active)
            val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val online = hasInternet && validated
            val metered = manager.isActiveNetworkMetered
            val downstreamKbps = caps?.linkDownstreamBandwidthKbps ?: 0
            val slow = online && downstreamKbps in 1..SLOW_LINK_KBPS_THRESHOLD
            ConnectivitySnapshot(
                isOnline = online,
                isMetered = metered,
                isSlowConnection = slow,
                lastCheckedLabel = LimaTime.todayDateStr()
            )
        }.getOrDefault(ConnectivitySnapshot(isOnline = true, lastCheckedLabel = LimaTime.todayDateStr()))
    }

    fun observe(): Flow<ConnectivitySnapshot> = callbackFlow {
        val manager = cm
        trySend(currentSnapshot())
        if (manager == null) {
            awaitClose {}
            return@callbackFlow
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(currentSnapshot())
            }

            override fun onLost(network: Network) {
                trySend(currentSnapshot())
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val validated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val online = hasInternet && validated
                val metered = !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                val downstreamKbps = networkCapabilities.linkDownstreamBandwidthKbps
                val slow = online && downstreamKbps in 1..SLOW_LINK_KBPS_THRESHOLD
                trySend(
                    ConnectivitySnapshot(
                        isOnline = online,
                        isMetered = metered,
                        isSlowConnection = slow,
                        lastCheckedLabel = LimaTime.todayDateStr()
                    )
                )
            }
        }
        val registered = runCatching {
            manager.registerDefaultNetworkCallback(callback)
            true
        }.getOrDefault(false)

        awaitClose {
            if (registered) {
                runCatching { manager.unregisterNetworkCallback(callback) }
            }
        }
    }.distinctUntilChanged()

    companion object {
        const val SLOW_LINK_KBPS_THRESHOLD = 499
    }
}

@Composable
fun ConnectivityStatusBanner(
    isOnline: Boolean,
    hasPendingSync: Boolean = false,
    onRetry: (() -> Unit)? = null,
    applyStatusBarsPadding: Boolean = false,
    modifier: Modifier = Modifier,
    isSlowConnection: Boolean = false,
    reducedMotion: Boolean = false
) {
    val visible = !isOnline || hasPendingSync || isSlowConnection
    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + expandVertically(tween(200)),
        exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(140)) + shrinkVertically(tween(160)),
        modifier = modifier
    ) {
        val (containerColor, contentColor, bannerTag) = when {
            !isOnline -> Triple(StatusErrorBg, StatusErrorFg, "connectivity_offline_banner")
            hasPendingSync -> Triple(StatusInfoBg, StatusInfoFg, "connectivity_syncing_banner")
            else -> Triple(StatusWarningBg, StatusWarningFg, "connectivity_slow_banner")
        }
        val icon = when {
            !isOnline -> Icons.Default.CloudOff
            hasPendingSync -> Icons.Default.CloudSync
            else -> Icons.Default.SignalCellularConnectedNoInternet0Bar
        }
        val iconCd = when {
            !isOnline -> "Sin conexión"
            hasPendingSync -> "Sincronizando cambios"
            else -> "Conexión lenta"
        }
        val title = when {
            !isOnline -> "Sin conexión — modo lectura en caché"
            hasPendingSync -> "Sincronización pendiente con el servidor"
            else -> "Conexión lenta detectada"
        }
        val subtitle = when {
            !isOnline -> "Los cambios aún no están confirmados. Pagos, permisos y aprobaciones requieren conexión."
            hasPendingSync -> "Esperando confirmación de Firestore antes de cerrar la sesión."
            else -> "Algunas cargas, vídeos o sincronizaciones pueden tardar más de lo habitual."
        }
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag(bannerTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (applyStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = iconCd,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("connectivity_retry_button")
                    ) {
                        Text("Reintentar", color = contentColor, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
