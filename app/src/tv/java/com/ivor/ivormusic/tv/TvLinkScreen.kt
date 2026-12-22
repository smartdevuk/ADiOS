package com.ivor.ivormusic.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ivor.ivormusic.remote.TvLinkState

@Composable
internal fun TvLinkScreen(state: TvLinkState, focused: Int, onAction: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val online = state.address.isNotBlank()
    val expired = !state.linked && state.code.isEmpty()
    val instructions = when {
        state.linked -> listOf(
            if (online) "Open TV remote in ADiOS on your phone to control this TV."
            else "Reconnect this TV and your phone to the same Wi-Fi network.",
            "You can also send videos and searches while ADiOS is open here.",
            "To link a different phone, unlink the current one first.",
        )
        !online && !expired -> listOf(
            "Connect this TV and your phone to the same Wi-Fi network.",
            "Choose Try again once both devices are connected.",
        )
        else -> listOf(
            "Connect your phone to the same Wi-Fi as this TV.",
            "Open ADiOS on your phone and tap TV remote.",
            "Choose this TV or enter its address, then type the six-digit code.",
        )
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            Column(Modifier.weight(1.08f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                instructions.forEachIndexed { index, text ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("${index + 1}", color = colors.primary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(text, color = colors.onSurface, fontSize = 18.sp, lineHeight = 24.sp)
                    }
                }
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(colors.surface).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (state.linked) {
                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(46.dp), tint = colors.secondary)
                    Text("Phone linked", color = colors.onSurface, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                } else if (online && state.code.isNotBlank()) {
                    Text("Pairing code", color = colors.onSurfaceVariant, fontSize = 16.sp)
                    Text(
                        state.code.chunked(3).joinToString(" "), maxLines = 1,
                        fontWeight = FontWeight.Bold, fontSize = 48.sp, letterSpacing = 2.sp, color = colors.primary,
                    )
                } else {
                    Text(
                        if (expired) "Request a new code" else "Waiting for Wi-Fi",
                        color = colors.onSurface, fontSize = 21.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                if (online) {
                    Spacer(Modifier.height(5.dp))
                    Text("TV address", color = colors.onSurfaceVariant, fontSize = 15.sp)
                    Text(state.address, color = colors.onSurface, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Text(
            state.message, color = colors.onSurfaceVariant, fontSize = 16.sp, lineHeight = 21.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val action = when {
                state.linked -> "Unlink phone"
                !online && !expired -> "Try again"
                else -> "New code"
            }
            listOf("Done", action).forEachIndexed { index, text ->
                val selected = focused == index
                Text(
                    text, modifier = Modifier.clip(CircleShape)
                        .background(if (selected) colors.primary else colors.surfaceVariant)
                        .remoteTarget(selected) { onAction(index) }.padding(horizontal = 24.dp, vertical = 12.dp),
                    color = if (selected) colors.onPrimary else colors.onSurface, fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
