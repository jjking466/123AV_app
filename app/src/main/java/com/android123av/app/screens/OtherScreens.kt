package com.android123av.app.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCard
import com.android123av.app.ui.glassPressClickable
/** 其他页点击分类后，首页原生列表消费待打开的分类路径。 */
object ExtCategoryTrigger {
    private var pending: Pair<String, String>? = null // siteId to path
    fun request(siteId: String, path: String) { pending = siteId to path }
    fun consume(siteId: String): String? {
        val p = pending
        pending = null
        return if (p?.first == siteId) p.second else null
    }
}


data class CategoryGroup(val title: String, val items: List<Pair<String, String>>)

@Composable
private fun CategoryGroups(
    groups: List<CategoryGroup>,
    onOpen: (String, String) -> Unit
) {
    var expanded by remember { mutableStateOf(groups.firstOrNull()?.title) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEach { group ->
            Column(
                modifier = Modifier.fillMaxWidth().glassCard(20.dp).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .glassPressClickable(RoundedCornerShape(14.dp)) {
                            expanded = if (expanded == group.title) null else group.title
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (expanded == group.title) Icons.Default.ExpandLess
                        else Icons.Default.ExpandMore,
                        contentDescription = if (expanded == group.title) "收起" else "展开",
                        tint = GlassColors.AccentDeep
                    )
                }
                if (expanded == group.title) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        group.items.forEach { (name, path) ->
                            GlassChip(text = name, onClick = { onOpen(name, path) })
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExternalOtherScreen(config: ExtSiteConfig, onOpenCategory: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "${config.titleMain}${config.titleAccent} 分类",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        CategoryGroups(
            groups = listOf(
                CategoryGroup(
                    "全部分类",
                    extDisplayCategories(config).map { it.name to it.path }
                )
            ),
            onOpen = { _, path -> onOpenCategory(path) }
        )
        Spacer(modifier = Modifier.height(72.dp))
    }
}
