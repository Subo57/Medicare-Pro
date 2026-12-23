package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R

/**
 * Full-screen animated loading splash screen displaying the bundled MediCare Pro GIF
 * seamlessly over a dynamically matched vertical edge-color gradient.
 */
@Composable
fun AnimatedSplashScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fallbackTop = MaterialTheme.colorScheme.primary
    val fallbackBottom = MaterialTheme.colorScheme.secondary

    val (topColor, bottomColor) = remember(context) {
        sampleSplashEdgeColors(context, fallbackTop, fallbackBottom)
    }

    val animatedDrawable = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val source = ImageDecoder.createSource(context.resources, R.raw.splash_loading)
                val drawable = ImageDecoder.decodeDrawable(source)
                if (drawable is AnimatedImageDrawable) {
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                }
                drawable
            }.getOrNull()
        } else null
    }

    DisposableEffect(animatedDrawable) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedDrawable is AnimatedImageDrawable) {
            animatedDrawable.start()
        }
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedDrawable is AnimatedImageDrawable) {
                animatedDrawable.stop()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(topColor, bottomColor)
                )
            )
            .safeDrawingPadding()
            .testTag("app_loading_splash"),
        contentAlignment = Alignment.Center
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animatedDrawable != null) {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        adjustViewBounds = true
                        contentDescription = ctx.getString(R.string.app_name)
                        setImageDrawable(animatedDrawable)
                    }
                },
                update = { view ->
                    if (view.drawable !== animatedDrawable) {
                        view.setImageDrawable(animatedDrawable)
                    }
                    if (animatedDrawable is AnimatedImageDrawable && !animatedDrawable.isRunning) {
                        animatedDrawable.start()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    LegacyGifSplashView(ctx, R.raw.splash_loading).apply {
                        contentDescription = ctx.getString(R.string.app_name)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun sampleSplashEdgeColors(
    context: Context,
    fallbackTop: Color,
    fallbackBottom: Color
): Pair<Color, Color> {
    return runCatching {
        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
        val bmp = context.resources.openRawResource(R.raw.splash_loading).use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: return fallbackTop to fallbackBottom
        try {
            val midX = (bmp.width / 2).coerceIn(0, bmp.width - 1)
            val top = Color(bmp.getPixel(midX, 0))
            val bottom = Color(bmp.getPixel(midX, (bmp.height - 1).coerceAtLeast(0)))
            top to bottom
        } finally {
            bmp.recycle()
        }
    }.getOrElse { fallbackTop to fallbackBottom }
}

@Suppress("DEPRECATION")
private class LegacyGifSplashView(context: Context, rawResId: Int) : View(context) {
    private val movie: Movie? = runCatching {
        context.resources.openRawResource(rawResId).use { Movie.decodeStream(it) }
    }.getOrNull()
    private val fallbackBitmap = if (movie == null) {
        runCatching {
            context.resources.openRawResource(rawResId).use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    } else null
    private var startMillis: Long = 0L

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val m = movie
        if (m != null && m.width() > 0 && m.height() > 0) {
            val now = SystemClock.uptimeMillis()
            if (startMillis == 0L) startMillis = now
            val duration = m.duration().takeIf { it > 0 } ?: 1000
            m.setTime(((now - startMillis) % duration).toInt())

            val scale = minOf(width.toFloat() / m.width(), height.toFloat() / m.height())
            val dx = (width - m.width() * scale) / 2f
            val dy = (height - m.height() * scale) / 2f
            canvas.save()
            canvas.translate(dx, dy)
            canvas.scale(scale, scale)
            m.draw(canvas, 0f, 0f)
            canvas.restore()
            postInvalidateOnAnimation()
        } else if (fallbackBitmap != null && fallbackBitmap.width > 0 && fallbackBitmap.height > 0) {
            val scale = minOf(width.toFloat() / fallbackBitmap.width, height.toFloat() / fallbackBitmap.height)
            val dx = (width - fallbackBitmap.width * scale) / 2f
            val dy = (height - fallbackBitmap.height * scale) / 2f
            canvas.save()
            canvas.translate(dx, dy)
            canvas.scale(scale, scale)
            canvas.drawBitmap(fallbackBitmap, 0f, 0f, null)
            canvas.restore()
        }
    }
}
