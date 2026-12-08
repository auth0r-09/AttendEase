package com.foss.attendease

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra("trace")
            ?: runCatching { File(filesDir, "last_crash.txt").readText() }.getOrDefault("No crash trace recorded.")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0E14"))
            setPadding(48, 96, 48, 48)
        }
        val title = TextView(this).apply {
            text = "AttendEase Diagnostic Report"
            textSize = 20f
            setTextColor(Color.parseColor("#F87171"))
        }
        val copyBtn = Button(this).apply {
            text = "Copy Crash Log"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("AttendEase Crash", trace))
                Toast.makeText(this@CrashActivity, "Crash log copied!", Toast.LENGTH_SHORT).show()
            }
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val body = TextView(this).apply {
            text = trace
            textSize = 12f
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextIsSelectable(true)
        }
        scroll.addView(body)
        root.addView(title)
        root.addView(copyBtn)
        root.addView(scroll)
        setContentView(root)
    }
}
