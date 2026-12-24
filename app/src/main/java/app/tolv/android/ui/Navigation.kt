package app.tolv.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class MainTab {
    BIOMETRICS,
    WORKOUTS
}

@Composable
fun TolvBottomBar(
    currentTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    hasActiveGymWorkout: Boolean = false
) {
    NavigationBar(
        containerColor = BgCard,
        contentColor = TextMain,
        tonalElevation = 6.dp
    ) {
        NavigationBarItem(
            selected = currentTab == MainTab.BIOMETRICS,
            onClick = { onTabSelected(MainTab.BIOMETRICS) },
            icon = {
                Icon(
                    imageVector = Icons.Default.MonitorWeight,
                    contentDescription = "Biometrics"
                )
            },
            label = {
                Text(
                    text = "Biometrics",
                    fontSize = 11.sp,
                    fontWeight = if (currentTab == MainTab.BIOMETRICS) FontWeight.Bold else FontWeight.Normal
                )
            },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = AccentBlue,
                selectedTextColor = AccentBlue,
                indicatorColor = AccentBlueSubtle,
                unselectedIconColor = TextMuted,
                unselectedTextColor = TextMuted
            )
        )

        NavigationBarItem(
            selected = currentTab == MainTab.WORKOUTS,
            onClick = { onTabSelected(MainTab.WORKOUTS) },
            icon = {
                Box {
                    Icon(
                        imageVector = Icons.Default.FitnessCenter,
                        contentDescription = "Workouts"
                    )
                    if (hasActiveGymWorkout) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 3.dp, y = (-2).dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(AccentGreen)
                        )
                    }
                }
            },
            label = {
                Text(
                    text = "Workouts",
                    fontSize = 11.sp,
                    fontWeight = if (currentTab == MainTab.WORKOUTS) FontWeight.Bold else FontWeight.Normal
                )
            },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = AccentBlue,
                selectedTextColor = AccentBlue,
                indicatorColor = AccentBlueSubtle,
                unselectedIconColor = TextMuted,
                unselectedTextColor = TextMuted
            )
        )
    }
}
