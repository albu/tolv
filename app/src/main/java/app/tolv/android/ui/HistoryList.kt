package app.tolv.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.util.Locale

@Composable
fun RecentWeighInCard(
    history: List<JSONObject>,
    onManualClick: () -> Unit,
    onDeleteClick: ((Long) -> Unit)? = null
) {
    var itemToDelete by remember { mutableStateOf<Triple<Long, String, Double>?>(null) }

    TolvCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "RECENT WEIGH-INS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                color = TextSub
            )
            TextButton(
                onClick = onManualClick,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(text = "+ Manual Log", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentBlue)
            }
        }

        if (history.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "No weigh-in records yet.", fontSize = 12.sp, color = TextSub)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                history.take(8).forEach { r ->
                    HistoryRowItem(
                        r = r,
                        onDeleteClick = { id, ts, mass -> itemToDelete = Triple(id, ts, mass) }
                    )
                }
            }
        }
    }

    itemToDelete?.let { (id, ts, mass) ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = {
                Text(
                    text = "Delete Weigh-in?",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain
                )
            },
            text = {
                Text(
                    text = "Remove ${String.format(Locale.US, "%.1f", mass)} kg from ${formatShortTimestamp(ts)}? Trend and stats will recalculate automatically.",
                    fontSize = 13.sp,
                    color = TextSub
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        itemToDelete = null
                        onDeleteClick?.invoke(id)
                    }
                ) {
                    Text(text = "Delete", color = AccentRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text(text = "Cancel", color = TextSub)
                }
            },
            containerColor = BgCard
        )
    }
}

@Composable
fun HistoryRowItem(
    r: JSONObject,
    onDeleteClick: ((Long, String, Double) -> Unit)? = null
) {
    val id = r.optLong("id", -1L)
    val ts = r.optString("timestamp", "Recent")
    val mass = r.optDouble("mass_kg", 0.0)
    val fat = r.optDouble("body_fat_pct", 0.0)
    val hasRealImp = r.optInt("has_real_impedance", 1) == 1 && fat > 0.0
    val isFasted = r.optBoolean("is_fasted", false)
    val rawLabel = r.optString("period_label", if (isFasted) "Morning ☀️" else "Evening 🌙")
    val periodLabel = if (rawLabel == "Fasted ☀️") "Morning ☀️" else rawLabel
    val isCanonical = r.optBoolean("is_canonical", false)

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = BgSubtle,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = formatShortTimestamp(ts), fontSize = 11.sp, color = TextMain, fontWeight = FontWeight.Medium)
                StatusBadge(
                    text = periodLabel,
                    bgColor = if (isFasted) AccentGreenSubtle else Color(0xFFF1F5F9),
                    textColor = if (isFasted) AccentGreen else TextSub
                )
                if (isCanonical) {
                    Text(text = "●", fontSize = 10.sp, color = AccentGreen)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val readingText = if (hasRealImp) {
                    "${String.format(Locale.US, "%.1f", mass)} kg • ${String.format(Locale.US, "%.1f", fat)}%"
                } else {
                    "${String.format(Locale.US, "%.1f", mass)} kg"
                }
                Text(
                    text = readingText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextMain
                )
                if (onDeleteClick != null && id > 0) {
                    IconButton(
                        onClick = { onDeleteClick(id, ts, mass) },
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Delete weigh-in",
                            tint = TextSub.copy(alpha = 0.4f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatShortTimestamp(ts: String): String {
    return try {
        if (ts.length >= 16 && ts.contains("-") && ts.contains(" ")) {
            val datePart = ts.substring(5, 10)
            val timePart = ts.substring(11, 16)
            "$datePart $timePart"
        } else ts
    } catch (e: Exception) { ts }
}
