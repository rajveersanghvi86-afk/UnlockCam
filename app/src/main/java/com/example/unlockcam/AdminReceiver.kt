package com.example.unlockcam

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.os.UserHandle

// Android calls this every time a WRONG PIN / pattern / password is entered
// (only after you turn on "wrong-password detection" in the app).
class AdminReceiver : DeviceAdminReceiver() {
    override fun onPasswordFailed(context: Context, intent: Intent, user: UserHandle) {
        CaptureService.requestCapture(context, "wrong")
    }
}
