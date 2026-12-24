package io.github.amandhakar.sonique.ui

import android.content.Context
import android.content.pm.PackageManager
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.amandhakar.agenttools.AgentAccess
import io.github.amandhakar.agenttools.AgentActivityLog
import io.github.amandhakar.sonique.R
import io.github.amandhakar.sonique.ui.theme.Motion
import java.util.Date

/**
 * Which agent apps may use Sonique, and what they did. The Agent Tools SDK keeps both lists and ships a plain
 * screen for them; this is the same screen in Sonique's design, with the same words and actions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentAccessScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var agents by remember { mutableStateOf(AgentAccess.list(context)) }
    var log by remember { mutableStateOf(AgentActivityLog.all(context).take(100)) }
    val scroll = rememberTitleScroll()

    LifecycleResumeEffect(Unit) {
        agents = AgentAccess.list(context)
        log = AgentActivityLog.all(context).take(100)
        onPauseOrDispose { }
    }

    Column(Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection)) {
        ScreenTopBar("Agent access", scroll, onBack = onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "intro") {
                Text(
                    "AI agent apps that asked to use ${context.getString(R.string.app_name)}'s tools. " +
                        "Remove one and it has to ask you again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            item(key = "agents-title") {
                GroupTitle("Agent apps", Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp))
            }
            if (agents.isEmpty()) {
                item(key = "no-agents") { CardRow(first = true, last = true) { Empty("No agent app has asked yet.") } }
            }
            itemsIndexed(agents, key = { _, agent -> "agent:" + agent.key }) { index, agent ->
                CardRow(first = index == 0, last = index == agents.lastIndex) {
                    val name = remember(agent.packageName) { appName(context, agent.packageName, agent.label) }
                    val since = remember(agent.since) { DateFormat.getMediumDateFormat(context).format(Date(agent.since)) }
                    AgentRow(
                        packageName = agent.packageName,
                        name = name,
                        detail = (if (agent.allowed) "Allowed" else "Not allowed") + " since " + since,
                        onRemove = {
                            AgentAccess.remove(context, agent.key)
                            agents = AgentAccess.list(context)
                        },
                    )
                }
            }

            item(key = "activity-title") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GroupTitle("Activity", Modifier.weight(1f))
                    if (log.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                AgentActivityLog.clear(context)
                                log = emptyList()
                            },
                            modifier = Modifier.semantics { contentDescription = "Clear activity" },
                        ) { Text("Clear", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (log.isEmpty()) {
                item(key = "no-activity") {
                    CardRow(first = true, last = true) {
                        Empty("No calls yet. Each call an agent app makes shows here: which tool, when and why.")
                    }
                }
            }
            itemsIndexed(log) { index, entry ->
                CardRow(first = index == 0, last = index == log.lastIndex) {
                    val name = remember(entry.agentPackage) { appName(context, entry.agentPackage, entry.agentLabel) }
                    Column(Modifier.fillMaxWidth().padding(16.dp).semantics(mergeDescendants = true) { }) {
                        Text("${entry.tool} · ${entry.outcome}", style = MaterialTheme.typography.titleSmall)
                        if (entry.reason.isNotEmpty()) {
                            Text("“${entry.reason}”", style = MaterialTheme.typography.bodyMedium)
                        }
                        val time =
                            DateUtils.getRelativeDateTimeString(
                                context,
                                entry.time,
                                DateUtils.MINUTE_IN_MILLIS,
                                DateUtils.WEEK_IN_MILLIS,
                                0,
                            )
                        Text(
                            "$name · $time · ${entry.durationMs} ms",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (entry.arguments.length > 2) {
                            Text(
                                entry.arguments,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (entry.message.isNotEmpty()) {
                            Text(
                                entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One row of a card that is split into list items, so rows can move and fade on their own. */
@Composable
private fun LazyItemScope.CardRow(first: Boolean, last: Boolean, content: @Composable () -> Unit) {
    val top = if (first) 16.dp else 0.dp
    val bottom = if (last) 16.dp else 0.dp
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        modifier = Modifier.animateItem(placementSpec = Motion.slow<IntOffset>()).fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column {
            content()
            if (!last) HorizontalDivider()
        }
    }
}

@Composable
private fun AgentRow(packageName: String, name: String, detail: String, onRemove: () -> Unit) {
    val context = LocalContext.current
    val size = with(LocalDensity.current) { 40.dp.roundToPx() }
    val icon =
        remember(packageName, size) {
            val drawable =
                try {
                    context.packageManager.getApplicationIcon(packageName)
                } catch (e: PackageManager.NameNotFoundException) {
                    context.packageManager.defaultActivityIcon
                }
            drawable.toBitmap(size, size).asImageBitmap()
        }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(icon, contentDescription = null, modifier = Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onRemove, modifier = Modifier.semantics { contentDescription = "Remove $name" }) {
            Text("Remove", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun Empty(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    )
}

/** The app's name as the phone shows it, else the name it gave when it asked, else its package. */
private fun appName(context: Context, packageName: String, given: String): String =
    try {
        val pm = context.packageManager
        pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        given.ifEmpty { packageName }
    }
