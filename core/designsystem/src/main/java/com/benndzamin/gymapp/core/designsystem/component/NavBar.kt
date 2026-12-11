package com.benndzamin.gymapp.core.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.benndzamin.gymapp.core.designsystem.theme.GymColors

data class NavItem(val label: String, @DrawableRes val icon: Int)

@Composable
fun GymNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit) {
    NavigationBar(containerColor = GymColors.Surface) {
        items.forEachIndexed { index, item ->
            NavigationBarItem(
                selected = index == selected,
                onClick = { onSelect(index) },
                icon = { GymIcon(item.icon, null, tint = if (index == selected) GymColors.OnLime else GymColors.OnSurfaceVariant) },
                label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = GymColors.Lime,
                    selectedTextColor = GymColors.OnSurface,
                    unselectedTextColor = GymColors.OnSurfaceVariant,
                ),
            )
        }
    }
}
