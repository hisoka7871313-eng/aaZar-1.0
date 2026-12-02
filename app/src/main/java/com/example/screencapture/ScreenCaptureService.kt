package com.example.screencapture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object ScreenCaptureBridge {
    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    private val _captureStatus = MutableStateFlow<String?>(null)
    val captureStatus: StateFlow<String?> = _captureStatus.asStateFlow()

    private val _isContinuousActive = MutableStateFlow(false)
    val isContinuousActive: StateFlow<Boolean> = _isContinuousActive.asStateFlow()

    fun setContinuousActive(active: Boolean) {
        _isContinuousActive.value = active
    }

    fun deliverBitmap(bitmap: Bitmap, continuous: Boolean = false) {
        // Replace previous in-memory bitmap cleanly; nothing is ever saved to disk
        _capturedBitmap.value = bitmap
        _captureStatus.value = if (continuous) {
            "Live-Bildschirm in Drittanbieter-Apps aktiv (${bitmap.width}×${bitmap.height})"
        } else {
            "Einmalige Bildschirmfreigabe erfasst (${bitmap.width}×${bitmap.height})"
        }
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
 * Foreground MediaProjection service supporting both:
 * 1) Continuous third-party app screen capture (after 1x Android consent, until user taps Stop)
 * 2) Single-frame voluntary snapshot capture
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val singleFrameCaptured = AtomicBoolean(false)
    private val lastFrameDeliveredAtMs = AtomicLong(0L)
    private var continuousMode = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            cleanupAndStop()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: SecurityException) {
            ScreenCaptureBridge.reportError("Bildschirmfreigabe konnte nicht im Hintergrund gestartet werden.")
            cleanupAndStop()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        continuousMode = intent?.getBooleanExtra(EXTRA_CONTINUOUS_MODE, true) ?: true

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            ScreenCaptureBridge.reportError("Bildschirmfreigabe wurde nicht genehmigt.")
            cleanupAndStop()
            return START_NOT_STICKY
        }

        startProjectionCapture(resultCode, resultData)
        return START_NOT_STICKY
    }

    private fun startProjectionCapture(resultCode: Int, data: Intent) {
        releaseProjectionResources()
        singleFrameCaptured.set(false)
        lastFrameDeliveredAtMs.set(0L)

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        val projection = mpm?.let { runCatching { it.getMediaProjection(resultCode, data) }.getOrNull() }
        if (projection == null) {
            ScreenCaptureBridge.reportError("MediaProjection konnte nicht gestartet werden.")
            cleanupAndStop()
            return
        }
        mediaProjection = projection
        ScreenCaptureBridge.setContinuousActive(continuousMode)

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post { cleanupAndStop() }
            }
        }, mainHandler)

        val (width, height, densityDpi) = displayMetrics()
        val scale = if (width > 720) 720f / width.toFloat() else 1f
        val targetWidth = (width * scale).toInt().coerceAtLeast(360)
        val targetHeight = (height * scale).toInt().coerceAtLeast(640)

        val reader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                if (!continuousMode) {
                    if (!singleFrameCaptured.compareAndSet(false, true)) return@setOnImageAvailableListener
                } else {
                    val now = SystemClock.elapsedRealtime()
                    val prev = lastFrameDeliveredAtMs.get()
                    // Throttle live RAM updates to ~1 frame/sec to stay battery- & memory-friendly across 3rd-party apps
                    if (prev > 0L && now - prev < CONTINUOUS_FRAME_INTERVAL_MS) {
                        return@setOnImageAvailableListener
                    }
                    lastFrameDeliveredAtMs.set(now)
                }

                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride.coerceAtLeast(1)
                val rowStride = plane.rowStride
                val rowPadding = (rowStride - pixelStride * targetWidth).coerceAtLeast(0)
                val paddedWidth = targetWidth + rowPadding / pixelStride
                val rawBitmap = Bitmap.createBitmap(
                    paddedWidth,
                    targetHeight,
                    Bitmap.Config.ARGB_8888
                )
                rawBitmap.copyPixelsFromBuffer(buffer)
                val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, targetWidth, targetHeight)
                if (cropped != rawBitmap) {
                    rawBitmap.recycle()
                }
                ScreenCaptureBridge.deliverBitmap(cropped, continuous = continuousMode)

                if (!continuousMode) {
                    mainHandler.post { cleanupAndStop() }
                }
            } catch (e: Exception) {
                ScreenCaptureBridge.reportError("Fehler bei der Bildschirmerfassung: ${e.localizedMessage}")
            } finally {
                image.close()
            }
        }, mainHandler)

        virtualDisplay = projection.createVirtualDisplay(
            if (continuousMode) "aaZarContinuousCapture" else "aaZarSingleFrameCapture",
            targetWidth,
            targetHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler
        )

        if (!continuousMode) {
            mainHandler.postDelayed({
                if (!singleFrameCaptured.get()) {
                    ScreenCaptureBridge.reportError("Zeitüberschreitung bei der Bildschirmaufnahme.")
                    cleanupAndStop()
                }
            }, 4000L)
        }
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

    private fun releaseProjectionResources() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    private fun cleanupAndStop() {
        mainHandler.removeCallbacksAndMessages(null)
        releaseProjectionResources()
        ScreenCaptureBridge.setContinuousActive(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        releaseProjectionResources()
        ScreenCaptureBridge.setContinuousActive(false)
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
        val openPending = PendingIntent.getActivity(
            this,
            30,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPending = PendingIntent.getService(
            this,
            31,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.screen_notification_title))
            .setContentText(getString(R.string.screen_notification_text))
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, "Stoppen", stopPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "aazar_screen_capture_channel"
        const val NOTIFICATION_ID = 4103
        const val ACTION_STOP = "com.example.screencapture.ACTION_STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_CONTINUOUS_MODE = "extra_continuous_mode"
        private const val CONTINUOUS_FRAME_INTERVAL_MS = 1100L

        fun startContinuous(context: Context, resultCode: Int, data: Intent) {
            startProjection(context, resultCode, data, continuous = true)
        }

        fun startOneShot(context: Context, resultCode: Int, data: Intent) {
            startProjection(context, resultCode, data, continuous = false)
        }

        private fun startProjection(context: Context, resultCode: Int, data: Intent, continuous: Boolean) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_CONTINUOUS_MODE, continuous)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenCaptureService::class.java))
            ScreenCaptureBridge.setContinuousActive(false)
        }
    }
}
