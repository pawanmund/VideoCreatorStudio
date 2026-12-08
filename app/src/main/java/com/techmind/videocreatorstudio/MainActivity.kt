package com.techmind.videocreatorstudio

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.util.Locale

class MainActivity : Activity() {
    private var selectedVideo: Uri? = null
    private var exportedFile: File? = null
    private var transformer: Transformer? = null
    private lateinit var status: TextView
    private lateinit var preview: VideoView
    private lateinit var startInput: EditText
    private lateinit var endInput: EditText
    private lateinit var exportButton: Button
    private var durationSeconds = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(24, 24, 24, 24)
        }
        val title = TextView(this).apply {
            text = "Video Creator Studio"
            textSize = 26f
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "Choose a video to preview and trim."
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 16)
        }
        preview = VideoView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 220)
        }
        val choose = Button(this).apply {
            text = "Choose Video"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "video/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REQUEST_PICK_VIDEO)
            }
        }
        val trimTitle = TextView(this).apply {
            text = "Trim range (seconds)"
            textSize = 17f
            setPadding(0, 14, 0, 6)
        }
        val fields = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        startInput = EditText(this).apply {
            hint = "Start (0)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText("0")
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        endInput = EditText(this).apply {
            hint = "End"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        fields.addView(startInput)
        fields.addView(endInput)
        exportButton = Button(this).apply {
            text = "Export Trimmed Video"
            isEnabled = false
            setOnClickListener { exportTrimmedVideo() }
        }
        val share = Button(this).apply {
            text = "Share Exported Video"
            setOnClickListener { shareExportedVideo() }
        }
        root.addView(title)
        root.addView(status)
        root.addView(preview)
        root.addView(choose)
        root.addView(trimTitle)
        root.addView(fields)
        root.addView(exportButton)
        root.addView(share)
        setContentView(root)
    }

    @Deprecated("Deprecated Android picker callback retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_VIDEO && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            selectedVideo = uri
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) { }
            preview.setVideoURI(uri)
            preview.setOnPreparedListener { player ->
                player.isLooping = true
                preview.start()
                durationSeconds = player.duration.coerceAtLeast(0) / 1000L
                endInput.setText(String.format(Locale.US, "%.1f", player.duration / 1000.0))
                exportButton.isEnabled = player.duration > 0
                status.text = "Video ready • ${durationSeconds}s"
            }
        }
    }

    private fun exportTrimmedVideo() {
        val uri = selectedVideo ?: return
        val startSeconds = startInput.text.toString().toDoubleOrNull()
        val endSeconds = endInput.text.toString().toDoubleOrNull()
        if (startSeconds == null || endSeconds == null || startSeconds < 0 ||
            endSeconds <= startSeconds || endSeconds > durationSeconds + 1) {
            Toast.makeText(this, "Enter a valid start and end time.", Toast.LENGTH_LONG).show()
            return
        }
        val outputDir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: cacheDir
        if (!outputDir.exists()) outputDir.mkdirs()
        val output = File(outputDir, "VideoCreator_${System.currentTimeMillis()}.mp4")
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs((startSeconds * 1000).toLong())
            .setEndPositionMs((endSeconds * 1000).toLong())
            .build()
        val mediaItem = MediaItem.Builder().setUri(uri).setClippingConfiguration(clipping).build()
        val editedItem = EditedMediaItem.Builder(mediaItem).build()
        exportButton.isEnabled = false
        status.text = "Exporting video… Please keep the app open."
        transformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                    runOnUiThread {
                        exportedFile = output
                        status.text = "Export complete! You can share your trimmed video."
                        exportButton.isEnabled = true
                        Toast.makeText(this@MainActivity, "Video exported successfully.", Toast.LENGTH_LONG).show()
                    }
                }
                override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                    runOnUiThread {
                        status.text = "Export failed: ${exportException.message ?: "Unknown error"}"
                        exportButton.isEnabled = true
                    }
                }
            })
            .build()
        try {
            transformer?.start(editedItem, output.absolutePath)
        } catch (e: Exception) {
            status.text = "Could not start export: ${e.message}"
            exportButton.isEnabled = true
        }
    }

    private fun shareExportedVideo() {
        val file = exportedFile
        if (file == null || !file.exists()) {
            Toast.makeText(this, "Export a trimmed video first.", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Share trimmed video"))
    }

    companion object { private const val REQUEST_PICK_VIDEO = 1001 }
}
