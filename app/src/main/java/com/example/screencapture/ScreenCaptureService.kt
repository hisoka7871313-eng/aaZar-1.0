package com.example.screencapture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

object ScreenCaptureBridge {
    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    private val _captureStatus = MutableStateFlow<String?>(null)
    val captureStatus: StateFlow<String?> = _captureStatus.asStateFlow()

    fun deliverBitmap(bitmap: Bitmap) {
        // Replace any previous in-memory bitmap; nothing is written to disk
        _capturedBitmap.value = bitmap
        _captureStatus.value = "Einmalige Bildschirmfreigabe erfasst (${bitmap.width}×${bitmap.height})"
    }

    fun reportError(message: String) {
        _captureStatus.value = message
    }

    fun clearBitmap() {
        _capturedBitmap.value = null
        _captureStatus.value = "Bildschirmdaten aus dem Arbeitsspeicher gelöscht."
    }
}

/**
 * One-shot voluntary screen capture service.
 * Only starts after explicit user approval of Android's MediaProjection dialog,
 * captures a single frame into memory, and immediately stops projection and service.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val captured = AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            cleanupAndStop()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            ScreenCaptureBridge.reportError("Bildschirmfreigabe wurde nicht genehmigt.")
            cleanupAndStop()
            return START_NOT_STICKY
        }

        startSingleFrameCapture(resultCode, resultData)
        return START_NOT_STICKY
    }

    private fun startSingleFrameCapture(resultCode: Int, data: Intent) {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = mpm.getMediaProjection(resultCode, data)
        if (projection == null) {
            ScreenCaptureBridge.reportError("MediaProjection konnte nicht gestartet werden.")
            cleanupAndStop()
            return
        }
        mediaProjection = projection

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                cleanupAndStop()
            }
        }, mainHandler)

        val (width, height, densityDpi) = displayMetrics()
        // Downscale to <= 720p-ish width for memory safety and fast multimodal handling
        val scale = if (width > 720) 720f / width.toFloat() else 1f
        val targetWidth = (width * scale).toInt().coerceAtLeast(360)
        val targetHeight = (height * scale).toInt().coerceAtLeast(640)

        val reader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        reader.setOnImageAvailableListener({ r ->
            if (!captured.compareAndSet(false, true)) return@setOnImageAvailableListener
            val image = r.acquireLatestImage()
            if (image != null) {
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * targetWidth
                    val rawBitmap = Bitmap.createBitmap(
                        targetWidth + rowPadding / pixelStride,
                        targetHeight,
                        Bitmap.Config.ARGB_8888
                    )
                    rawBitmap.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, targetWidth, targetHeight)
                    if (cropped != rawBitmap) {
                        rawBitmap.recycle()
                    }
                    ScreenCaptureBridge.deliverBitmap(cropped)
                } catch (e: Exception) {
                    ScreenCaptureBridge.reportError("Fehler bei der Bildschirmerfassung: ${e.localizedMessage}")
                } finally {
                    image.close()
                    mainHandler.post { cleanupAndStop() }
                }
            } else {
                captured.set(false)
            }
        }, mainHandler)

        virtualDisplay = projection.createVirtualDisplay(
            "aaZarSingleFrameCapture",
            targetWidth,
            targetHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler
        )

        // Safety timeout so service never stays alive longer than 4 seconds
        mainHandler.postDelayed({
            if (!captured.get()) {
                ScreenCaptureBridge.reportError("Zeitüberschreitung bei der Bildschirmaufnahme.")
                cleanupAndStop()
            }
        }, 4000L)
    }

    private fun displayMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), density)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        }
    }

    private fun cleanupAndStop() {
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { mediaProjection?.stop() }
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "aaZar Bildschirmfreigabe",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.screen_notification_title))
            .setContentText(getString(R.string.screen_notification_text))
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "aazar_screen_capture_channel"
        const val NOTIFICATION_ID = 4103
        const val ACTION_STOP = "com.example.screencapture.ACTION_STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        fun startOneShot(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenCaptureService::class.java))
        }
    }
}
