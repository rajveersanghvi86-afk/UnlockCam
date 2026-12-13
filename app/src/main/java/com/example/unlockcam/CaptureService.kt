package com.example.unlockcam

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Runs in the background (with a small notification) and takes the photos.
//  - Correct unlock  -> Android sends ACTION_USER_PRESENT -> photo named "correct_..."
//  - Wrong password  -> AdminReceiver tells us            -> photo named "wrong_..."
class CaptureService : LifecycleService() {

    companion object {
        private const val TAG = "UnlockCam"
        const val ACTION_START = "com.example.unlockcam.START"
        const val ACTION_CAPTURE = "com.example.unlockcam.CAPTURE"
        const val EXTRA_REASON = "reason"
        private const val CHANNEL_ID = "watching"

        @Volatile
        var isRunning = false
            private set

        // Photos are kept inside the app's own folder, so they don't show up in your Gallery.
        fun photoDir(context: Context): File =
            File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "captures")
                .apply {
                    mkdirs()
                    // Extra safety: tells the media scanner to skip this folder, so the
                    // photos never show up in the Gallery / Photos app.
                    runCatching { File(this, ".nomedia").createNewFile() }
                }

        fun requestCapture(context: Context, reason: String) {
            if (!isRunning) return
            val intent = Intent(context, CaptureService::class.java)
                .setAction(ACTION_CAPTURE)
                .putExtra(EXTRA_REASON, reason)
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Could not reach the service", e)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var busy = false
    private var receiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) capture("correct")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_CAPTURE) {
            capture(intent.getStringExtra(EXTRA_REASON) ?: "unknown")
        } else if (!isRunning) {
            if (!goForeground()) {
                stopSelf()
                return START_NOT_STICKY
            }
            // Must be RECEIVER_EXPORTED: ACTION_USER_PRESENT is sent by the system (a different
            // process). On Android 13+, RECEIVER_NOT_EXPORTED would block it, so correct unlocks
            // would never be caught. It's a protected broadcast, so only the system can send it.
            ContextCompat.registerReceiver(
                this, unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
            isRunning = true
        }
        return START_NOT_STICKY
    }

    private fun goForeground(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        // IMPORTANCE_MIN: silent, no status-bar icon, collapsed at the bottom of the drawer.
        // This is the quietest a foreground service is allowed to be.
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Background", NotificationManager.IMPORTANCE_MIN)
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("UnlockCam")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setShowWhen(false)
            .setOngoing(true)
            .build()
        return try {
            ServiceCompat.startForeground(this, 1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not start in foreground", e)
            false
        }
    }

    private fun capture(reason: String) {
        if (busy) return
        busy = true
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = try {
                providerFuture.get()
            } catch (e: Exception) {
                Log.e(TAG, "Camera not available", e)
                busy = false
                return@addListener
            }
            try {
                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, imageCapture)
                // Wait a moment so the camera can adjust brightness, otherwise photos come out dark.
                handler.postDelayed({ takePhoto(provider, imageCapture, reason) }, 800)
            } catch (e: Exception) {
                Log.e(TAG, "Camera failed", e)
                provider.unbindAll()
                busy = false
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto(provider: ProcessCameraProvider, imageCapture: ImageCapture, reason: String) {
        val time = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val file = File(photoDir(this), "${reason}_$time.jpg")
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = done(provider)
                override fun onError(e: ImageCaptureException) {
                    Log.e(TAG, "Photo failed", e)
                    done(provider)
                }
            }
        )
    }

    private fun done(provider: ProcessCameraProvider) {
        provider.unbindAll() // close the camera right away (saves battery)
        busy = false
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (receiverRegistered) unregisterReceiver(unlockReceiver)
        isRunning = false
        super.onDestroy()
    }
}
