package com.techmind.videocreatorstudio

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val pickVideoRequest = 1001
    private var selectedVideo: Uri? = null
    private lateinit var selectedLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(42, 36, 42, 36)
            setBackgroundColor(0xFFF7F5FC.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 24)
        }

        content.addView(text("VIDEO CREATOR STUDIO", 25f, true))
        content.addView(text("Android editing workspace • Version 0.1.0", 14f, false))
        content.addView(space(20))

        val status = text("Choose a video to begin.", 16f, true)
        selectedLabel = status
        content.addView(status)
        content.addView(space(12))
        content.addView(actionButton("Import video") { openVideoPicker() })
        content.addView(space(10))
        content.addView(actionButton("Share selected video") { shareSelectedVideo() })
        content.addView(space(20))

        content.addView(section("EXPORT SETTINGS"))
        content.addView(text("Target quality: 4K Ultra HD (2160p)", 16f, true))
        content.addView(text("The 4K option is a target setting only in this starter build. Actual upscaling/export will be added in the next development stage.", 13f, false))
        content.addView(space(16))

        content.addView(section("VIDEO ENHANCE"))
        content.addView(text("Automatic AI Enhance + Manual Controls", 16f, true))
        content.addView(text("Planned tools: sharpen, denoise, brightness, contrast, color correction and face detail enhancement. These processing tools are not active in this prototype yet.", 13f, false))
        content.addView(space(16))

        content.addView(section("EDITING TOOLS"))
        content.addView(text("Planned: split into 2–3 parts, trim, Hindi subtitles, voice-over, audio cleanup, intro/outro and watermark.", 14f, false))
        content.addView(space(16))

        content.addView(section("FACEBOOK SHARING"))
        content.addView(text("Share opens Android's share sheet. Choose Facebook if it is installed and available. Only share videos you own or have permission to use.", 14f, false))
        content.addView(space(24))

        content.addView(text("Note: Editing does not remove copyright. This app is intended for authorized footage and meaningful original additions.", 12f, false))

        scroll.addView(content)
        page.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(page)
    }

    private fun openVideoPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, pickVideoRequest)
    }

    @Deprecated("Deprecated in Android API, retained for broad device compatibility in this starter")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickVideoRequest && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            selectedVideo = uri
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) { }
            selectedLabel.text = "Video selected successfully."
            Toast.makeText(this, "Video imported", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareSelectedVideo() {
        val uri = selectedVideo
        if (uri == null) {
            Toast.makeText(this, "Please import a video first.", Toast.LENGTH_SHORT).show()
            return
        }
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(share, "Share video"))
    }

    private fun text(value: String, size: Float, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(0xFF24212B.toInt())
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 5, 0, 5)
        }

    private fun section(value: String) = TextView(this).apply {
        text = value
        textSize = 13f
        setTextColor(0xFF6750A4.toInt())
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, 8, 0, 6)
    }

    private fun actionButton(label: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

    private fun space(height: Int) = TextView(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, height)
    }
}
