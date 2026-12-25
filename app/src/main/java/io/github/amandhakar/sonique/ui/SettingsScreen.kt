package io.github.amandhakar.sonique.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.amandhakar.agenttools.AgentAccess
import io.github.amandhakar.agenttools.AgentTools
import io.github.amandhakar.sonique.BuildConfig
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.agent.AgentPrefs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { AgentPrefs(context) }
    val appPrefs = remember { (context.applicationContext as SoniqueApplication).graph.prefs }
    val wallpaper by appPrefs.wallpaperColors.collectAsState()
    var agents by remember { mutableStateOf(prefs.enabled) }
    var explaining by remember { mutableStateOf(false) }
    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val scroll = rememberTitleScroll()

    fun setAgents(on: Boolean) {
        agents = on
        prefs.enabled = on
        if (on && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            explaining = true
        }
    }

    // One line on why, before Android asks.
    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false },
            title = { Text("Allow notifications") },
            text = { Text("Sonique uses them to tell you when an agent app asks to use it.") },
            confirmButton = {
                TextButton(onClick = {
                    explaining = false
                    if (Build.VERSION.SDK_INT >= 33) notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { explaining = false }) { Text("Not now") } },
        )
    }

    Column(Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection)) {
        ScreenTopBar("Settings", scroll, onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Group("Appearance") {
                    SwitchRow(
                        "Wallpaper colours",
                        "Use your phone's colours instead of Sonique's violet.",
                        wallpaper,
                        appPrefs::setWallpaperColors,
                    )
                }
            }
            Group("AI agents") {
                SwitchRow(
                    "Let AI agents use Sonique",
                    "Agent apps like Agent Bridge can search, play, pause and skip, see what's playing, " +
                        "change your liked songs, make and change playlists, see the songs on your phone, download from Jamendo and cut clips. " +
                        "Setting a clip as your ringtone asks you first. Each agent app needs your OK once.",
                    agents,
                    ::setAgents,
                )
                if (agents) {
                    var batteryLimited by remember { mutableStateOf(false) }
                    LifecycleResumeEffect(Unit) {
                        val power = context.getSystemService(PowerManager::class.java)
                        batteryLimited = power?.isIgnoringBatteryOptimizations(context.packageName) == false
                        onPauseOrDispose { }
                    }
                    if (batteryLimited) {
                        HorizontalDivider()
                        LinkRow(
                            "Let Sonique run in the background",
                            "Android limits Sonique's battery use, so agent apps may time out while Sonique is closed. " +
                                "In App info > Battery, choose Unrestricted.",
                        ) {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                    HorizontalDivider()
                    var allowed by remember { mutableStateOf(0) }
                    LifecycleResumeEffect(Unit) {
                        allowed = AgentAccess.list(context).count { it.allowed }
                        onPauseOrDispose { }
                    }
                    LinkRow(
                        "Agent apps and activity",
                        "See which agent apps may use Sonique and what they did.",
                        value = if (allowed == 0) "None" else "$allowed allowed",
                        onClick = { AgentTools.openAccessSettings(context) },
                    )
                }
            }
            Group("About") {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Version", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(BuildConfig.VERSION_NAME, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    GroupTitle(title, Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp))
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) { Column { content() } }
}

/** The whole row is the switch, and TalkBack reads it as one. */
@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** A short heading over a group. TalkBack can jump between them. */
@Composable
internal fun GroupTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.semantics { heading() },
    )
}

/** A row that opens something: the current [value], if there is one, sits before the arrow. */
@Composable
private fun LinkRow(title: String, detail: String, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (value != null) {
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Symbols.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
