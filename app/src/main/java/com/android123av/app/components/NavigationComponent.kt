package com.android123av.app.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android123av.app.AppDestinations
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCapsule

/** 悬浮玻璃胶囊底部导航（iOS 26 Liquid Glass 风格）。 */
@Composable
fun AppNavigationBar(
    currentDestination: AppDestinations,
    onNavigateTo: (AppDestinations) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .glassCapsule()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                AppDestinations.HOME,
                AppDestinations.SEARCH,
                AppDestinations.FAVORITES,
                AppDestinations.PROFILE
            ).forEach { destination ->
                val selected = destination == currentDestination
                Column(
                    modifier = Modifier
                        .glassCapsule(selected = selected)
                        .clickable { onNavigateTo(destination) }
                        .padding(horizontal = 18.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        destination.icon,
                        contentDescription = destination.label,
                        tint = if (selected) Color.White
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        destination.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White
                            else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
