// SPDX-License-Identifier: Apache-2.0

package org.uwuaosp.prism

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun ScreenshotFrameScreen(
    source: Bitmap,
    busyMessage: String?,
    onBack: () -> Unit,
    onSave: (ScreenshotFrame) -> Unit,
) {
    var selection by rememberSaveable { mutableStateOf(ScreenshotFrame.Graphite.name) }
    val frame = ScreenshotFrame.valueOf(selection)
    val renderer = remember(source, frame) { ScreenshotFrameRenderer(source, frame) }
    val previewLabel = stringResource(R.string.frame_preview)
    val enabled = busyMessage == null
    BackHandler { if (enabled) onBack() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box {
            Column(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.frame_screenshot), style = MaterialTheme.typography.titleLarge)
                Canvas(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .semantics { contentDescription = previewLabel },
                ) {
                    renderer.draw(drawContext.canvas.nativeCanvas, size.width, size.height)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScreenshotFrame.entries.forEach { option ->
                        FilterChip(
                            selected = frame == option,
                            onClick = { selection = option.name },
                            enabled = enabled,
                            label = { Text(stringResource(option.label)) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = onBack, enabled = enabled) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(onClick = { onSave(frame) }, enabled = enabled) {
                        Text(stringResource(R.string.frame_save))
                    }
                }
            }
            busyMessage?.let { BusyOverlay(it) }
        }
    }
}
