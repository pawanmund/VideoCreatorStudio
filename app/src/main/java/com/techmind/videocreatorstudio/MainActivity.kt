package com.techmind.videocreatorstudio

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private var selectedVideo: Uri? = null
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
        }

        val title = TextView(this).apply {
            text = "Video Creator Studio"
            textSize = 26f
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "Select a video to get started."
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }

        val choose = Button(this).apply {
            text = "Choose Video"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "video/*"
                }
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REQUEST_PICK_VIDEO)
            }
        }

        val share = Button(this).apply {
            text = "Share Selected Video"
            setOnClickListener {
                val uri = selectedVideo
                if (uri == null) {
                    Toast.makeText(this@MainActivity, "Please choose a video first.", Toast.LENGTH_SHORT).show()
                } else {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "video/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "Share video"))
                }
            }
        }

        root.addView(title)
        root.addView(status)
        root.addView(choose)
        root.addView(share)
        setContentView(root)
    }

    @Deprecated("Deprecated in Android, retained for compatibility with this simple starter")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_VIDEO && resultCode == RESULT_OK) {
            selectedVideo = data?.data
            status.text = if (selectedVideo != null) {
                "Video selected. You can now share it."
            } else {
                "No video selected."
            }
        }
    }

    companion object {
        private const val REQUEST_PICK_VIDEO = 1001
    }
}
