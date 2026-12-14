package dev.pocketagent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.pocketagent.data.AuditEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AuditScreen(
    entries: List<AuditEntry>,
    modifier: Modifier = Modifier,
) {
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    LiquidWorkspace(modifier, header = { backdrop ->
        WorkspaceToolbar("审计日志", "${entries.size} 条 · Agent、权限、文件与命令", backdrop = backdrop)
    }) { chrome ->
        if (entries.isEmpty()) {
            Text(
                "还没有审计记录",
                modifier = Modifier.padding(chrome).padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@LiquidWorkspace
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = chrome.calculateTopPadding() + 10.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(entries.asReversed(), key = { it.id }) { entry ->
                AuditCard(entry, formatter.format(Date(entry.timestamp)))
            }
        }
    }
}

@Composable
private fun AuditCard(entry: AuditEntry, time: String) {
    WorkspaceGroup {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "${entry.category} · ${entry.action}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    time,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SelectionContainer {
                Text(
                    entry.detail,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
            entry.result?.let {
                Text(
                    "结果：$it",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
