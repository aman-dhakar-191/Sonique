package io.github.amandhakar.sonique.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.amandhakar.sonique.clips.Clip
import io.github.amandhakar.sonique.clips.ClipMath
import io.github.amandhakar.sonique.clips.PhoneSong
import io.github.amandhakar.sonique.clips.PhoneSongs
import io.github.amandhakar.sonique.clips.Ringtones
import io.github.amandhakar.sonique.clips.SoundUse
import io.github.amandhakar.sonique.clips.Waveform
import io.github.amandhakar.sonique.source.formatDuration
import io.github.amandhakar.sonique.ui.theme.Motion

internal fun clipSummary(clip: Clip): String {
    val seconds = "${(clip.lengthMs + 500) / 1000} s"
    return if (clip.fadeIn || clip.fadeOut) "$seconds · faded" else seconds
}

/** The full-screen clip flow: choose a song, trim it, use the clip. */
@Composable
internal fun ClipFlow(vm: ClipViewModel) {
    val step = vm.step
    // Held on to so the screen can still draw while it leaves.
    var shown by remember { mutableStateOf(step) }
    if (step != null) shown = step
    BackHandler(enabled = step != null) { vm.back() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.preview.stop() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(
            targetState = shown,
            transitionSpec = {
                if (depth(targetState) > depth(initialState)) Motion.open() else Motion.back()
            },
            label = "clip",
        ) { target ->
            when (target) {
                ClipStep.Pick -> PickScreen(vm)
                ClipStep.Edit -> EditScreen(vm)
                is ClipStep.Use -> UseScreen(vm, target.clipId)
                null -> Unit
            }
        }
    }
}

private fun depth(step: ClipStep?) =
    when (step) {
        null -> 0
        ClipStep.Pick -> 1
        ClipStep.Edit -> 2
        is ClipStep.Use -> 3
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Symbols.ArrowBack, contentDescription = "Back") } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
internal fun SoundTile(modifier: Modifier = Modifier) {
    Box(
        modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(Symbols.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
}

// ------------------------------------------------------------------------------------------ Choose a song

@Composable
private fun PickScreen(vm: ClipViewModel) {
    Column(Modifier.fillMaxSize()) {
        ClipBar("Choose a song", vm::back)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(vm.source == PickSource.PHONE, { vm.choose(PickSource.PHONE) }, { Text("On this phone") })
            FilterChip(vm.source == PickSource.JAMENDO, { vm.choose(PickSource.JAMENDO) }, { Text("Jamendo") })
        }
        if (vm.source == PickSource.PHONE) PhonePane(vm) else JamendoPane(vm)
    }
}

@Composable
private fun PhonePane(vm: ClipViewModel) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(PhoneSongs.allowed(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val ask =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            asked = true
            allowed = it
            vm.loadSongs()
        }
    // The answer may also change in Android's settings.
    LifecycleResumeEffect(Unit) {
        val now = PhoneSongs.allowed(context)
        if (now != allowed) {
            allowed = now
            vm.loadSongs()
        }
        onPauseOrDispose { }
    }

    Column(Modifier.fillMaxSize()) {
        val songs = vm.songs
        when {
            !allowed && !asked ->
                EmptyState(Symbols.MusicNote, "Allow audio access to clip the songs on your phone.", button = "Allow") {
                    ask.launch(PhoneSongs.permission)
                }
            !allowed ->
                EmptyState(Symbols.MusicNote, "Sonique can't see the songs on your phone. Allow it in App info > Permissions.", button = "Open settings") {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            songs == null -> LoadingSkeleton()
            songs.isEmpty() -> EmptyState(Symbols.MusicNote, "No songs found on this phone.")
            else -> SongList(vm, songs)
        }
    }
}

@Composable
private fun SongList(vm: ClipViewModel, songs: List<PhoneSong>) {
    val query = vm.query.trim()
    val found =
        remember(songs, query) {
            songs.filter { query.isEmpty() || it.title.contains(query, true) || it.artist.contains(query, true) }
        }
    OutlinedTextField(
        value = vm.query,
        onValueChange = { vm.query = it },
        placeholder = { Text("Search your songs") },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
    LazyColumn(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        items(found, key = { it.id }) { song ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { vm.edit(song) }
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SoundTile()
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${song.artist} · ${formatDuration(song.durationMs)}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ Jamendo

@Composable
private fun JamendoPane(vm: ClipViewModel) {
    val key by vm.jamendoKey.collectAsState()
    var changing by rememberSaveable { mutableStateOf(false) }
    if (!Ringtones.supported) {
        EmptyState(Symbols.CloudOff, "Downloading needs Android 10 or newer.")
        return
    }
    if (key.isEmpty() || changing) {
        KeyForm(
            current = key,
            onSave = {
                changing = false
                vm.saveJamendoKey(it)
            },
        )
        return
    }
    val state = vm.jamendo
    val context = LocalContext.current
    OutlinedTextField(
        value = vm.jamendoQuery,
        onValueChange = vm::searchFor,
        placeholder = { Text("Search Jamendo") },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
    LazyColumn(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
        if (state.loading) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        }
        state.error?.let { error ->
            item {
                EmptyState(Symbols.CloudOff, error, button = if (state.badKey) "Change Client ID" else "Try again") {
                    if (state.badKey) changing = true else vm.search()
                }
            }
        }
        if (!state.loading && state.error == null && state.tracks.isEmpty()) {
            item { EmptyState(Symbols.MusicNote, "Nothing found.") }
        }
        items(state.tracks, key = { it.id }) { track ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Jamendo asks apps to credit the artist and link back to the song's page.
                Column(
                    Modifier.weight(1f).clickable(enabled = track.pageUrl.startsWith("https://"), onClickLabel = "Open on Jamendo") {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(track.pageUrl)))
                    },
                ) {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${track.artist} · ${formatDuration(track.durationMs)}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        listOfNotNull(
                            track.licence,
                            when {
                                !track.canDownload -> "download off"
                                !track.editable -> "no edits allowed"
                                else -> null
                            },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    state.downloading == track.id -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    track.canClip ->
                        FilledTonalButton(onClick = { vm.take(track) }, enabled = state.downloading == null) {
                            Text(if (track.id in state.saved) "Clip" else "Download")
                        }
                }
            }
        }
        // A refused ID already has its own button above.
        if (!state.badKey) {
            item {
                TextButton(onClick = { changing = true }, modifier = Modifier.padding(8.dp)) { Text("Change Client ID") }
            }
        }
    }
}

/** Jamendo only answers apps that send a Client ID, so the user brings their own. */
@Composable
private fun KeyForm(current: String, onSave: (String) -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf(current) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(16.dp)) {
        Text("Add your Jamendo Client ID", style = MaterialTheme.typography.titleMedium)
        Text(
            "Make an account on Jamendo's developer site, create an app there, and paste its Client ID here. " +
                "It stays on this phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        TextButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://devportal.jamendo.com")))
        }) { Text("Open the developer site") }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Client ID") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { onSave(text) },
            enabled = text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp),
        ) { Text("Save") }
    }
}

// ------------------------------------------------------------------------------------------ Trim and fade

@Composable
private fun EditScreen(vm: ClipViewModel) {
    val e = vm.editor ?: return
    val at by vm.preview.position.collectAsState()
    val view = LocalView.current
    Column(Modifier.fillMaxSize()) {
        ClipBar(e.song.title, vm::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Overview(e, vm::centreOn)
            Text(
                "Whole song · ${formatDuration(e.song.durationMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Trimmer(e, at, vm::setStart, vm::setEnd, vm::reframe)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(ClipMath.timeLabel(e.startMs), style = MaterialTheme.typography.labelLarge)
                Text(
                    "${ClipMath.timeLabel(e.endMs - e.startMs)} clip",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(ClipMath.timeLabel(e.endMs), style = MaterialTheme.typography.labelLarge)
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Nudge("Start", e.startMs, Modifier.weight(1f), vm::nudgeStart)
                Nudge("End", e.endMs, Modifier.weight(1f), vm::nudgeEnd)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                FilterChip(e.fadeIn, vm::toggleFadeIn, { Text("Fade in 2 s") })
                FilterChip(e.fadeOut, vm::toggleFadeOut, { Text("Fade out 2 s") })
            }
            FilledTonalIconButton(
                onClick = vm::togglePreview,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp).size(56.dp),
            ) {
                Icon(
                    if (at != null) Symbols.PauseFilled else Symbols.PlayArrowFilled,
                    contentDescription = if (at != null) "Stop" else "Play the clip",
                )
            }
        }
        Button(
            onClick = {
                view.confirmHaptic()
                vm.save()
            },
            enabled = !e.saving,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).heightIn(min = 48.dp),
        ) {
            if (e.saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Save clip")
        }
    }
}

/** The whole song, small. A tap or a drag moves the selection there. */
@Composable
private fun Overview(e: EditorState, onMove: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val move by rememberUpdatedState(onMove)
    val duration = e.song.durationMs
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics { contentDescription = "Whole song. Tap to move the clip." }
            .pointerInput(duration) { detectTapGestures { move((it.x / size.width * duration).toLong()) } }
            .pointerInput(duration) {
                detectHorizontalDragGestures { change, _ -> move((change.position.x / size.width * duration).toLong()) }
            },
    ) {
        val bars = 80
        val step = size.width / bars
        for (i in 0 until bars) {
            val from = duration * i / bars
            val to = duration * (i + 1) / bars
            val h = maxOf(2.dp.toPx(), loudest(e.peaks, from, to) * size.height * 0.8f)
            val inside = (from + to) / 2 in e.startMs..e.endMs
            drawRoundRect(
                if (inside) colors.primary else colors.outlineVariant,
                topLeft = Offset(i * step, (size.height - h) / 2),
                size = Size(step * 0.6f, h),
                cornerRadius = CornerRadius(step),
            )
        }
    }
}

/** The large waveform with a handle at each end of the clip and the fades drawn over it. */
@Composable
private fun Trimmer(
    e: EditorState,
    playheadMs: Long?,
    onStart: (Long) -> Unit,
    onEnd: (Long) -> Unit,
    onDragDone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val state by rememberUpdatedState(e)
    val setStart by rememberUpdatedState(onStart)
    val setEnd by rememberUpdatedState(onEnd)
    val done by rememberUpdatedState(onDragDone)
    Box(Modifier.fillMaxWidth().padding(top = 16.dp).height(150.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = "Waveform. Drag the ends of the clip, or use the Start and End buttons." }
                .pointerInput(Unit) {
                    // 0: nothing held, 1: the start handle, 2: the end handle.
                    var held = 0

                    fun msAt(x: Float) = state.viewFromMs + (x / size.width * (state.viewToMs - state.viewFromMs)).toLong()

                    fun xOf(ms: Long) = (ms - state.viewFromMs).toFloat() / (state.viewToMs - state.viewFromMs) * size.width

                    detectHorizontalDragGestures(
                        onDragStart = { touch ->
                            val toStart = kotlin.math.abs(touch.x - xOf(state.startMs))
                            val toEnd = kotlin.math.abs(touch.x - xOf(state.endMs))
                            held =
                                when {
                                    minOf(toStart, toEnd) > 48.dp.toPx() -> 0
                                    toStart <= toEnd -> 1
                                    else -> 2
                                }
                        },
                        onDragEnd = { done() },
                        onDragCancel = { done() },
                    ) { change, _ ->
                        if (held == 1) setStart(msAt(change.position.x))
                        if (held == 2) setEnd(msAt(change.position.x))
                    }
                },
        ) {
            val span = (e.viewToMs - e.viewFromMs).coerceAtLeast(1)
            fun x(ms: Long) = (ms - e.viewFromMs).toFloat() / span * size.width

            val bars = 56
            val step = size.width / bars
            for (i in 0 until bars) {
                val from = e.viewFromMs + span * i / bars
                val to = e.viewFromMs + span * (i + 1) / bars
                val h = maxOf(4.dp.toPx(), loudest(e.peaks, from, to) * size.height * 0.85f)
                val inside = (from + to) / 2 in e.startMs..e.endMs
                drawRoundRect(
                    if (inside) colors.primary else colors.outlineVariant,
                    topLeft = Offset(i * step, (size.height - h) / 2),
                    size = Size(step * 0.6f, h),
                    cornerRadius = CornerRadius(step),
                )
            }

            val left = x(e.startMs)
            val right = x(e.endMs)
            drawRoundRect(
                colors.primary,
                topLeft = Offset(left, 0f),
                size = Size(right - left, size.height),
                cornerRadius = CornerRadius(12.dp.toPx()),
                style = Stroke(2.dp.toPx()),
            )
            val fade = minOf(ClipMath.FADE_MS, (e.endMs - e.startMs) / 2).toFloat() / span * size.width
            if (e.fadeIn) drawLine(colors.onBackground, Offset(left, size.height), Offset(left + fade, 0f), 2.dp.toPx())
            if (e.fadeOut) drawLine(colors.onBackground, Offset(right - fade, 0f), Offset(right, size.height), 2.dp.toPx())
            playheadMs?.let { drawLine(colors.onBackground, Offset(x(it), 8.dp.toPx()), Offset(x(it), size.height - 8.dp.toPx()), 2.dp.toPx()) }
            listOf(left, right).forEach { at ->
                drawRoundRect(
                    colors.primary,
                    topLeft = Offset(at - 6.dp.toPx(), size.height / 2 - 22.dp.toPx()),
                    size = Size(12.dp.toPx(), 44.dp.toPx()),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                )
            }
        }
        if (e.peaks == null) CircularProgressIndicator()
    }
}

private fun loudest(peaks: FloatArray?, fromMs: Long, toMs: Long): Float {
    if (peaks == null || peaks.isEmpty()) return 0f
    val from = (fromMs / Waveform.BUCKET_MS).toInt().coerceIn(0, peaks.lastIndex)
    val to = (toMs / Waveform.BUCKET_MS).toInt().coerceIn(from, peaks.lastIndex)
    var loudest = 0f
    for (i in from..to) loudest = maxOf(loudest, peaks[i])
    return loudest
}

/** Moves one end of the clip a tenth of a second at a time. */
@Composable
private fun Nudge(name: String, ms: Long, modifier: Modifier, onNudge: (Long) -> Unit) {
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onNudge(-ClipMath.NUDGE_MS) }) {
                Text("−", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { contentDescription = "$name earlier" })
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(ClipMath.timeLabel(ms), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            IconButton(onClick = { onNudge(ClipMath.NUDGE_MS) }) {
                Text("+", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { contentDescription = "$name later" })
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ Use the clip

@Composable
private fun UseScreen(vm: ClipViewModel, clipId: String) {
    val clips by vm.clips.collectAsState()
    val clip = clips.firstOrNull { it.id == clipId } ?: return
    val context = LocalContext.current
    val at by vm.preview.position.collectAsState()
    var use by rememberSaveable { mutableStateOf(SoundUse.RINGTONE) }
    var explaining by remember { mutableStateOf(false) }
    var waiting by rememberSaveable { mutableStateOf(false) }

    // Back from Android's "Modify system settings" screen: finish what was asked for.
    LifecycleResumeEffect(clipId) {
        if (waiting) {
            waiting = false
            if (Ringtones.allowed(context)) vm.setSound(clip, use)
        }
        onPauseOrDispose { }
    }

    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false },
            title = { Text("One switch first") },
            text = { Text("Android needs you to let Sonique change system settings before it can set your ${use.label}. You do this once.") },
            confirmButton = {
                TextButton(onClick = {
                    explaining = false
                    waiting = true
                    context.startActivity(Ringtones.permissionIntent(context))
                }) { Text("Open settings") }
            },
            dismissButton = { TextButton(onClick = { explaining = false }) { Text("Not now") } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        ClipBar("Use this clip", vm::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SoundTile()
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(clip.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(
                            clipSummary(clip),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalIconButton(onClick = { vm.toggleClip(clip) }) {
                        Icon(
                            if (at != null) Symbols.PauseFilled else Symbols.PlayArrowFilled,
                            contentDescription = if (at != null) "Stop" else "Play the clip",
                        )
                    }
                }
            }
            Choices(use, clip) { use = it }
        }
        Actions {
            if (Ringtones.supported) {
                Button(
                    onClick = { if (Ringtones.allowed(context)) vm.setSound(clip, use) else explaining = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Set as ${use.label}") }
            } else {
                Text("Setting sounds needs Android 10 or newer.", style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = vm::close, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Keep in Clips only") }
        }
    }
}

@Composable
private fun Choices(selected: SoundUse, clip: Clip, onSelect: (SoundUse) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.padding(top = 12.dp).selectableGroup()) {
        SoundUse.entries.forEach { use ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected == use, role = Role.RadioButton) { onSelect(use) }
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected == use, onClick = null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(use.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium)
                    if (Ringtones.isCurrent(context, clip, use)) {
                        Text("Set now", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Actions(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), content = content)
}
