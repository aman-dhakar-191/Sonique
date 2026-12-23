package io.github.amandhakar.sonique.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow

/**
 * The scroll state of a large title. It is saved in pixels, so it starts over when the display density or font
 * size changes: restoring the old pixels then gives the bar a negative height and crashes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberTitleScroll(): TopAppBarScrollBehavior {
    val density = LocalDensity.current
    return key(density.density, density.fontScale) { TopAppBarDefaults.exitUntilCollapsedScrollBehavior() }
}

/** A large title that shrinks as you scroll. The back arrow and actions stay put. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScreenTopBar(
    title: String,
    scroll: TopAppBarScrollBehavior,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    LargeTopAppBar(
        title = { Text(title, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Symbols.ArrowBack, contentDescription = "Back") }
            }
        },
        actions = actions,
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        scrollBehavior = scroll,
    )
}
