package com.techmind.videocreatorstudio

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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

    private val providers = listOf("OpenAI / ChatGPT", "Google Gemini", "Anthropic Claude", "Microsoft Copilot", "Meta Llama", "xAI Grok", "DeepSeek", "Perplexity", "Mistral AI", "Adobe Firefly", "Runway", "Pika", "Kling AI", "Luma AI", "ElevenLabs", "Suno", "Udio", "Ideogram", "Leonardo AI", "Stable Diffusion")
    private val tools = listOf(
        "AI Video Generator" to "Text/image to video",
        "AI Photo Generator" to "Text to image",
        "AI Photo Enhance / 8K Upscale" to "Photo clarity and resolution enhancement",
        "AI Video Enhance" to "Video denoise, sharpen and upscale",
        "AI Background Remover" to "Remove photo/video background",
        "AI Object Remover" to "Remove unwanted objects",
        "AI Face Enhance" to "Portrait and face detail enhancement",
        "AI Image to Video" to "Animate a still photo",
        "AI Video to Anime / Cartoon" to "Transform visual style",
        "AI Auto Captions" to "Hindi/English speech subtitles",
        "AI Translate & Dub" to "Translate subtitles and voice",
        "AI Voice Generator" to "Text to speech voice-over",
        "AI Voice Cloning" to "Consent-based voice cloning",
        "AI Noise Cleaner" to "Remove background noise and echo",
        "AI Music Generator" to "Create original background music",
        "AI Beat Sync" to "Sync clips to music beats",
        "AI Script Writer" to "Write reels and video scripts",
        "AI Title / Caption / Hashtag" to "Social content suggestions",
        "AI Thumbnail Maker" to "Create video thumbnails",
        "AI Auto Edit" to "Suggest cuts, highlights and transitions",
        "AI Reel Maker" to "Create short clips from long videos",
        "AI Green Screen" to "Separate subject and replace background",
        "AI Lip Sync" to "Lip sync with authorized media",
        "AI Video Summary" to "Summarize long videos",
        "AI Content Assistant" to "Ideas, storyboard and shot list"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(30, 28, 30, 28); setBackgroundColor(0xFFF7F5FC.toInt()) }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, 24) }
        val scroll = ScrollView(this)
        content.addView(text("VIDEO CREATOR STUDIO", 25f, true))
        content.addView(text("Your all-in-one creative workspace", 14f, false))
        content.addView(space(16))
        selectedLabel = text("Choose a video to begin.", 16f, true)
        content.addView(selectedLabel)
        content.addView(actionButton("Import video") { openVideoPicker() })
        content.addView(actionButton("Share selected video") { shareSelectedVideo() })
        content.addView(space(16))
        content.addView(section("✦ AI TOOLBOX"))
        content.addView(text("AI tools for video, photo, audio and creator content.", 14f, false))
        content.addView(actionButton("Browse all AI tools (undefined)") { showTools() })
        content.addView(actionButton("Choose AI provider") { showProviders() })
        listOf(
            "VIDEO AI" to listOf("AI Video Generator", "AI Image to Video", "AI Auto Edit", "AI Reel Maker", "AI Video Enhance", "AI Auto Captions"),
            "PHOTO AI" to listOf("AI Photo Generator", "AI Photo Enhance / 8K Upscale", "AI Background Remover", "AI Object Remover", "AI Face Enhance", "AI Thumbnail Maker"),
            "AUDIO AI" to listOf("AI Voice Generator", "AI Noise Cleaner", "AI Music Generator", "AI Voice Cloning", "AI Beat Sync"),
            "CREATOR AI" to listOf("AI Script Writer", "AI Title / Caption / Hashtag", "AI Translate & Dub", "AI Video Summary", "AI Content Assistant")
        ).forEach { group ->
            content.addView(section(group.first))
            group.second.forEach { name -> content.addView(actionButton(name) { showTool(name) }) }
        }
        content.addView(space(16))
        content.addView(section("EXPORT"))
        content.addView(text("Target quality up to 4K/8K, depending on device and processing support.", 14f, false))
        content.addView(text("Important: These AI options are currently a tool directory/UI. Actual AI generation and processing require provider APIs, secure backend setup, internet and sometimes paid credits. They are not falsely marked as working yet.", 12f, false))
        scroll.addView(content)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(page)
    }

    private fun showTools() {
        val names = tools.map { it.first }.toTypedArray()
        AlertDialog.Builder(this).setTitle("AI Toolbox").setItems(names) { _, i -> showTool(names[i]) }.setNegativeButton("Close", null).show()
    }

    private fun showProviders() {
        AlertDialog.Builder(this).setTitle("AI provider directory")
            .setItems(providers.toTypedArray()) { _, i ->
                AlertDialog.Builder(this).setTitle(providers[i])
                    .setMessage("Provider option listed. Connecting it requires API access and secure backend configuration.")
                    .setPositiveButton("OK", null).show()
            }.setNegativeButton("Close", null).show()
    }

    private fun showTool(name: String) {
        val detail = tools.firstOrNull { it.first == name }?.second ?: "AI creative tool"
        AlertDialog.Builder(this).setTitle(name)
            .setMessage("$detail\n\nStatus: Option added; processing engine/API connection is not active yet.")
            .setPositiveButton("OK", null).show()
    }

    private fun openVideoPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "video/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, pickVideoRequest)
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickVideoRequest && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            selectedVideo = uri
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) { }
            selectedLabel.text = "Video selected successfully."
            Toast.makeText(this, "Video imported", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareSelectedVideo() {
        val uri = selectedVideo
        if (uri == null) { Toast.makeText(this, "Please import a video first.", Toast.LENGTH_SHORT).show(); return }
        val share = Intent(Intent.ACTION_SEND).apply { type = "video/*"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        startActivity(Intent.createChooser(share, "Share video"))
    }

    private fun text(value: String, size: Float, bold: Boolean) = TextView(this).apply {
        text = value; textSize = size; setTextColor(0xFF24212B.toInt())
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, 7, 0, 7)
    }

    private fun section(value: String) = TextView(this).apply {
        text = value; textSize = 13f; setTextColor(0xFF6750A4.toInt())
        setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, 14, 0, 6)
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun space(height: Int) = TextView(this).apply { layoutParams = LinearLayout.LayoutParams(1, height) }
}
