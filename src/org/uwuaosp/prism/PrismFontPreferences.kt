// SPDX-License-Identifier: Apache-2.0

package org.uwuaosp.prism

import android.content.Context
import android.graphics.fonts.FontManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.UserHandle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import org.prismengine.core.BaselineMd3eArchetype
import org.prismengine.core.NodeLabel
import org.prismengine.core.PrismCollection
import org.prismengine.core.PrismHost
import org.prismengine.core.PrismNode
import org.prismengine.core.PrismSection
import org.prismengine.core.PrismShell
import org.prismengine.runtime.PackSnapshot
import org.prismengine.runtime.PrismThemePublication
import org.prismengine.runtime.archetype

private const val MAX_FONT_BYTES = 64L * 1024 * 1024
private val fontExecutor = Executors.newSingleThreadExecutor()
private val fontUpdateRunning = MutableStateFlow(false)

@Composable
internal fun PrismFontPreferences(onBack: () -> Unit) {
    val context = LocalContext.current
    val running by fontUpdateRunning.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) updateFont(context.applicationContext, uri)
    }

    val updates = remember(context.applicationContext) {
        PrismThemePublication.observe(context.applicationContext)
    }
    val snapshot by updates.collectAsState(initial = PackSnapshot())
    val archetype = remember(snapshot, context.packageName) {
        runCatching { snapshot.archetype(context.packageName) }.getOrDefault(BaselineMd3eArchetype)
    }
    val title = stringResource(R.string.prism_font_title)
    val actions = listOf(
        PrismNode.Action(
            label = NodeLabel(
                id = "import",
                title = stringResource(R.string.prism_font_import),
                subtitle = stringResource(R.string.prism_font_import_summary),
            ),
            enabled = !running,
            invoke = {
                picker.launch(arrayOf("font/*", "application/font-sfnt", "application/octet-stream"))
            },
        ),
        PrismNode.Action(
            label = NodeLabel("restore", stringResource(R.string.prism_font_restore)),
            enabled = !running,
            invoke = { updateFont(context.applicationContext, null) },
        ),
    )
    PrismHost(
        shell = PrismShell(
            title = title,
            sections = listOf(
                PrismSection("fonts", title, "", listOf(PrismCollection("actions", null, actions))),
            ),
            selectedSection = "fonts",
            onSelectSection = {},
            commands = listOf(
                PrismNode.Action(NodeLabel("back", stringResource(R.string.app_name)), onBack),
            ),
        ),
        archetype = archetype,
    )
}

private fun updateFont(context: Context, uri: Uri?) {
    if (Process.myUserHandle().identifier != UserHandle.USER_SYSTEM || !fontUpdateRunning.compareAndSet(false, true)) {
        return
    }
    fontExecutor.execute {
        val success = try {
            val manager = checkNotNull(context.getSystemService(FontManager::class.java))
            val result = if (uri == null) {
                manager.clearCustomFont()
            } else {
                installFont(context, manager, uri)
            }
            if (result != FontManager.RESULT_SUCCESS) {
                Log.w("uwuPrism", "System font update failed with code $result")
            }
            result == FontManager.RESULT_SUCCESS
        } catch (exception: Exception) {
            Log.w("uwuPrism", "Could not update system font", exception)
            false
        } finally {
            fontUpdateRunning.value = false
        }

        Handler(Looper.getMainLooper()).post {
            val message = if (success) R.string.prism_font_success else R.string.prism_font_error
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
}

private fun installFont(context: Context, manager: FontManager, uri: Uri): Int {
    // Keep arbitrary document providers out of the system font service's update lock.
    val staged = File.createTempFile("prism-font-", ".tmp", context.cacheDir)
    try {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to read font document")
        input.use { source ->
            staged.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count == -1) break
                    total += count
                    if (total > MAX_FONT_BYTES) throw IOException("Font file exceeds the size limit")
                    output.write(buffer, 0, count)
                }
            }
        }
        return ParcelFileDescriptor.open(staged, ParcelFileDescriptor.MODE_READ_ONLY).use {
            manager.installCustomFont(it)
        }
    } finally {
        staged.delete()
    }
}
