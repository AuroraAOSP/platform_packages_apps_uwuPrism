// SPDX-License-Identifier: Apache-2.0

package org.uwuaosp.prism

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Environment
import android.provider.MediaStore
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal enum class ScreenshotFrame(val label: Int, val backdrop: Int, val bezel: Int) {
    Graphite(R.string.frame_graphite, 0xFF25272D.toInt(), 0xFF101116.toInt()),
    Porcelain(R.string.frame_porcelain, 0xFFF0EDE7.toInt(), 0xFFCAC5BA.toInt()),
}

/** Share the same framing geometry between the editor preview and the saved image. */
internal class ScreenshotFrameRenderer(
    private val source: Bitmap,
    private val frame: ScreenshotFrame,
) {
    private val shortSide = min(source.width, source.height).toFloat()
    private val border = shortSide * 0.027f
    private val margin = shortSide * 0.10f
    private val inset = border + margin
    val width = source.width + inset * 2
    val height = source.height + inset * 2

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val shaderMatrix = Matrix().apply { setTranslate(inset, inset) }

    fun draw(canvas: Canvas, availableWidth: Float, availableHeight: Float) {
        val scale = min(availableWidth / width, availableHeight / height)
        val checkpoint = canvas.save()
        try {
            canvas.translate((availableWidth - width * scale) / 2, (availableHeight - height * scale) / 2)
            canvas.scale(scale, scale)
            paint.shader = null
            paint.color = frame.backdrop
            canvas.drawRect(0f, 0f, width, height, paint)
            paint.color = frame.bezel
            val radius = shortSide * 0.065f
            canvas.drawRoundRect(
                margin, margin, width - margin, height - margin, radius, radius, paint,
            )
            shader.setLocalMatrix(shaderMatrix)
            paint.shader = shader
            paint.color = Color.WHITE
            canvas.drawRoundRect(
                inset, inset, width - inset, height - inset, radius - border, radius - border, paint,
            )
        } finally {
            canvas.restoreToCount(checkpoint)
        }
    }
}

internal suspend fun saveFramedScreenshot(
    context: Context,
    source: Bitmap,
    frame: ScreenshotFrame,
) = withContext(Dispatchers.IO) {
    val renderer = ScreenshotFrameRenderer(source, frame)
    val scale = min(
        1f,
        min(
            4096f / maxOf(renderer.width, renderer.height),
            sqrt(8_000_000f / (renderer.width * renderer.height)),
        ),
    )
    val output = Bitmap.createBitmap(
        (renderer.width * scale).roundToInt().coerceAtLeast(1),
        (renderer.height * scale).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    try {
        // Cover integer rounding at the outside edge with the same background color.
        output.eraseColor(frame.backdrop)
        renderer.draw(Canvas(output), output.width.toFloat(), output.height.toFloat())
        ensureActive()

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "AuroraFrame-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/uwuPrism")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Cannot create framed screenshot")
        try {
            resolver.openOutputStream(uri, "w")?.use { stream ->
                check(output.compress(Bitmap.CompressFormat.PNG, 100, stream))
            } ?: error("Cannot open framed screenshot destination")
            ensureActive()
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
        } catch (error: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    } finally {
        output.recycle()
    }
}
