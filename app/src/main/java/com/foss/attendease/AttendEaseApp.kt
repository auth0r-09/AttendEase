package com.foss.attendease

import android.app.Application
import android.content.Intent
import android.util.Log
import java.io.File

class AttendEaseApp : Application() {
    override fun onCreate() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val trace = Log.getStackTraceString(throwable)
                File(filesDir, "last_crash.txt").writeText(trace)
                val i = Intent(this, CrashActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra("trace", trace)
                }
                startActivity(i)
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
        super.onCreate()
    }
}
