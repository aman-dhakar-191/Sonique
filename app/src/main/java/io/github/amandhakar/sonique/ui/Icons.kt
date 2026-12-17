package io.github.amandhakar.sonique.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/** The few player icons that aren't in material-icons-core, drawn from Material's paths. */
object PlayerIcons {
    val Pause: ImageVector by lazy {
        materialIcon(name = "Sonique.Pause") {
            materialPath {
                moveTo(6f, 19f)
                horizontalLineTo(10f)
                verticalLineTo(5f)
                horizontalLineTo(6f)
                close()
                moveTo(14f, 5f)
                verticalLineTo(19f)
                horizontalLineTo(18f)
                verticalLineTo(5f)
                close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        materialIcon(name = "Sonique.SkipNext") {
            materialPath {
                moveTo(6f, 18f)
                lineTo(14.5f, 12f)
                lineTo(6f, 6f)
                close()
                moveTo(16f, 6f)
                verticalLineTo(18f)
                horizontalLineTo(18f)
                verticalLineTo(6f)
                close()
            }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        materialIcon(name = "Sonique.SkipPrevious") {
            materialPath {
                moveTo(6f, 6f)
                horizontalLineTo(8f)
                verticalLineTo(18f)
                horizontalLineTo(6f)
                close()
                moveTo(9.5f, 12f)
                lineTo(18f, 18f)
                lineTo(18f, 6f)
                close()
            }
        }
    }

    @Suppress("unused")
    private val keepIconsReference = Icons.Default
}
