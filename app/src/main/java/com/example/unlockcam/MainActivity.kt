package com.example.unlockcam

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var photoList: LinearLayout
    private val adminComponent by lazy { ComponentName(this, AdminReceiver::class.java) }
    private val dpm by lazy { getSystemService(DevicePolicyManager::class.java) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        status = TextView(this).apply { textSize = 16f }
        root.addView(status)
        root.addView(button("1. Allow camera + notifications") { askPermissions() })
        root.addView(button("2. Turn on wrong-password detection") { enableAdmin() })
        root.addView(button("3. Start watching") { startWatching() })
        root.addView(button("Stop watching") {
            stopService(Intent(this, CaptureService::class.java))
            status.postDelayed({ refresh() }, 300)
        })
        root.addView(button("Refresh photos") { refresh() })
        root.addView(button("Delete all photos") {
            CaptureService.photoDir(this).listFiles()?.forEach { it.delete() }
            refresh()
        })
        root.addView(button("Turn off wrong-password detection (do this before uninstalling)") {
            if (dpm.isAdminActive(adminComponent)) dpm.removeActiveAdmin(adminComponent)
            status.postDelayed({ refresh() }, 300)
        })
        photoList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(photoList)
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun button(label: String, onClick: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    private fun hasCamera() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions() {
        val perms = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun enableAdmin() {
        if (dpm.isAdminActive(adminComponent)) {
            toast("Already on")
            return
        }
        startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Lets UnlockCam know when a wrong PIN, pattern or password is entered, so it can take a photo."
            )
        })
    }

    private fun startWatching() {
        if (!hasCamera()) {
            toast("Do step 1 first")
            return
        }
        val intent = Intent(this, CaptureService::class.java).setAction(CaptureService.ACTION_START)
        ContextCompat.startForegroundService(this, intent)
        status.postDelayed({ refresh() }, 500)
    }

    private fun refresh() {
        fun yn(b: Boolean) = if (b) "ON" else "off"
        status.text = "Camera permission: ${yn(hasCamera())}\n" +
            "Wrong-password detection: ${yn(dpm.isAdminActive(adminComponent))}\n" +
            "Watching: ${yn(CaptureService.isRunning)}\n"

        photoList.removeAllViews()
        val files = CaptureService.photoDir(this).listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.take(30) ?: emptyList()
        if (files.isEmpty()) photoList.addView(TextView(this).apply { text = "\nNo photos yet." })

        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault())
        for (f in files) {
            val kind = if (f.name.startsWith("wrong")) "WRONG password" else "Unlocked (correct)"
            photoList.addView(TextView(this).apply {
                text = "\n$kind  —  ${fmt.format(Date(f.lastModified()))}"
                textSize = 15f
            })
            loadBitmap(f)?.let { bmp ->
                photoList.addView(ImageView(this).apply {
                    setImageBitmap(bmp)
                    adjustViewBounds = true
                })
            }
        }
    }

    // Loads a smaller copy of the photo and turns it the right way up.
    private fun loadBitmap(f: File): Bitmap? {
        val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 4 })
            ?: return null
        val exif = try { ExifInterface(f.path) } catch (e: Exception) { return bmp }
        val m = Matrix()
        if (exif.isFlipped) m.postScale(-1f, 1f)
        m.postRotate(exif.rotationDegrees.toFloat())
        if (m.isIdentity) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
