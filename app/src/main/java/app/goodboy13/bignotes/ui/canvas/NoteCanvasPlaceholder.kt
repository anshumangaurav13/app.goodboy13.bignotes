package app.goodboy13.bignotes.ui.canvas

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.goodboy13.bignotes.ui.components.AcOverlaySurface
import app.goodboy13.bignotes.ui.components.acDotMatrix
import app.goodboy13.bignotes.ui.theme.AcTheme
import app.goodboy13.bignotes.ui.theme.AcTokens
import app.goodboy13.bignotes.ui.theme.AcType
import java.util.Locale

@Composable
fun NoteCanvasPlaceholder(
    isSidebarVisible: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = AcTheme.palette
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .acDotMatrix(background = palette.surface0, dotColor = palette.dot)
    ) {
        val density = LocalDensity.current
        val widthDp = maxWidth
        val heightDp = maxHeight
        val widthPx = with(density) { widthDp.toPx().toInt() }
        val heightPx = with(density) { heightDp.toPx().toInt() }

        AcOverlaySurface(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp),
            shape = AcTokens.ShapeOuter,
            color = palette.surface1
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isSidebarVisible) "VIEWPORT // SPLIT" else "VIEWPORT // FULLSCREEN",
                    style = AcType.monoTelemetry,
                    color = palette.inkMuted
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "%d×%d PX  (%d×%d DP)",
                        widthPx,
                        heightPx,
                        widthDp.value.toInt(),
                        heightDp.value.toInt()
                    ),
                    style = AcType.monoReadout,
                    color = palette.accent
                )
            }
        }
    }
}
