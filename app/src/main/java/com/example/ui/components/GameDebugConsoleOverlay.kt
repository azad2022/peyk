package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.games.GameConsoleEntry
import com.example.games.GameTelemetrySnapshot
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.WarningContentDark

@Composable
fun GameDebugConsoleOverlay(
    telemetry: GameTelemetrySnapshot,
    rttMs: Int,
    logs: List<GameConsoleEntry>,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(10.dp)
            .testTag("game_debug_console_overlay"),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xE810141B),
        contentColor = Color(0xFFE6EDF5),
        tonalElevation = 8.dp
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "کنسول توسعه‌دهنده بازی (V2)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val backend = telemetry.rendererBackend.ifBlank { "در حال شناسایی" }
                    val fpsColor = when {
                        telemetry.fps >= 50 -> OnlineGreen
                        telemetry.fps >= 30 -> WarningContentDark
                        else -> Color(0xFFFF6B6B)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${telemetry.fps} FPS",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = fpsColor
                        )
                        Text(
                            text = backend,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF9AC6FF)
                        )
                        if (rttMs >= 0) {
                            Text(
                                text = "${rttMs}ms",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFB8C4D4)
                            )
                        }
                        Text(
                            text = "S:${telemetry.statePacketsPerSec}/s A:${telemetry.actionPacketsPerSec}/s",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFFB8C4D4)
                        )
                    }
                }
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("game_debug_clear_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "پاک کردن لاگ", tint = Color(0xFFB8C4D4), modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("game_debug_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "بستن کنسول", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }

            if (telemetry.webglContextLost) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0x55FF3B30),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = "هشدار: WebGL Context Lost رخ داده است!",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFB4AB),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (logs.isEmpty()) {
                Text(
                    text = "هنوز خطا یا پیامی از موتور بازی ثبت نشده است.",
                    fontSize = 11.sp,
                    color = Color(0xFF93A1B4),
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(logs.asReversed(), key = { it.id }) { entry ->
                        val color = when (entry.level) {
                            "ERROR" -> Color(0xFFFF7A7A)
                            "WARN" -> WarningContentDark
                            "SYS" -> Color(0xFF7CD4FD)
                            else -> Color(0xFFD6DEE8)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x22FFFFFF), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "[${entry.level}]",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = color
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${entry.source}: ${entry.message}",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFE6EDF5),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
