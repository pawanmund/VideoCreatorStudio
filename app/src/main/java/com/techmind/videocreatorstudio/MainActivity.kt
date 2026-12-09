package com.techmind.videocreatorstudio

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.widget.Toast
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextOverlay
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.EditedMediaItemSequence
import java.io.File
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

private data class SrtCue(val startMs: Long, val endMs: Long, val text: String)

private class TimedSrtOverlay(private val cues: List<SrtCue>) : TextOverlay() {
    override fun getText(presentationTimeUs: Long): SpannableString {
        val timeMs = presentationTimeUs / 1000L
        val cue = cues.firstOrNull { timeMs >= it.startMs && timeMs < it.endMs }
        val value = SpannableString(cue?.text.orEmpty())
        if (value.isNotEmpty()) {
            value.setSpan(ForegroundColorSpan(android.graphics.Color.WHITE), 0, value.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            value.setSpan(BackgroundColorSpan(android.graphics.Color.argb(190, 0, 0, 0)), 0, value.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            value.setSpan(StyleSpan(Typeface.BOLD), 0, value.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return value
    }
}

@OptIn(UnstableApi::class)
class MainActivity : Activity() {
    private var selectedVideo: Uri? = null
    private var subtitleCues: List<SrtCue> = emptyList()
    private var pendingNoiseCleanupKey: String = ""
    private var imageVideoPrompt = ""
    private var imageVideoKey = ""
    private var imageVideoModel = "seedance2_5"
    private var imageVideoRatio = "720:1280"
    private var noiseCleanupDialog: android.app.AlertDialog? = null
    private var cleanedAudioFile: File? = null
    private val selectedClips = mutableListOf<Uri>()
    private lateinit var clipTrackContainer: LinearLayout
    private var exportedFile: File? = null
    private var transformer: Transformer? = null
    private lateinit var status: TextView
    private lateinit var workspaceContainer: LinearLayout
    private lateinit var preview: PlayerView
    private var videoPlayer: ExoPlayer? = null
    private lateinit var startInput: EditText
    private lateinit var endInput: EditText
    private lateinit var exportButton: Button
    private lateinit var resolutionSpinner: Spinner
    private lateinit var muteOriginalAudio: android.widget.CheckBox
    private lateinit var splitSpinner: Spinner
    private lateinit var splitButton: Button
    private lateinit var playPauseButton: Button
    private lateinit var timelineSeekBar: SeekBar
    private lateinit var timelineTime: TextView
    private val timelineHandler = Handler(Looper.getMainLooper())
    private val timelineTicker = object : Runnable {
        override fun run() {
            val player = videoPlayer
            if (player != null && durationMs > 0L) {
                val position = player.currentPosition.coerceIn(0L, durationMs)
                if (!timelineSeekBar.isPressed) timelineSeekBar.progress = (position * 1000L / durationMs).toInt()
                timelineTime.text = formatTime(position) + " / " + formatTime(durationMs)
            }
            timelineHandler.postDelayed(this, 250L)
        }
    }
    private val splitFiles = mutableListOf<File>()
    private var lastShortExports: List<File> = emptyList()
    private var splitCount = 2
    private var splitDurationMs = 0L
    private var splitOutputDir: File? = null
    private var durationMs = 0L
    private var videoWidth = 0
    private var videoHeight = 0
    @Volatile private var geminiApiKey: String? = null
    @Volatile private var textAiApiKey: String? = null
    @Volatile private var textAiProvider: String = "Gemini"
    @Volatile private var textAiModel: String = "gemini-2.5-flash"
    @Volatile private var textAiCustomEndpoint: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoreEncryptedCredentials()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF08090D.toInt())
        }
        val scroll = android.widget.ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF08090D.toInt())
            setPadding(0, 0, 0, dp(24))
        }

        val heroHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(24))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF11131A.toInt(), 0xFF171020.toInt(), 0xFF090A10.toInt())
            ).apply { cornerRadii = floatArrayOf(0f,0f,0f,0f,dp(28).toFloat(),dp(28).toFloat(),dp(28).toFloat(),dp(28).toFloat()) }
        }
        val topLine = horizontalRow().apply { gravity = Gravity.CENTER_VERTICAL }
        topLine.addView(label("✦  TECHMIND AI", 15f, 0xFFFF4FA3.toInt(), true), LinearLayout.LayoutParams(0, -2, 1f))
        topLine.addView(label("⌕", 28f, -1, true))
        heroHeader.addView(topLine)
        heroHeader.addView(gap(38))
        heroHeader.addView(label("VIDEO CREATE", 13f, 0xFFB8A4FF.toInt(), true))
        heroHeader.addView(label("Get started  ›", 30f, -1, true))
        heroHeader.addView(gap(18))
        val startCards = horizontalRow()
        val newVideo = toolCard("＋", "New video", "Choose clips to edit", 0xFF242033.toInt()) { openVideoPicker() }
        newVideo.setBackground(rounded(0xFF242033.toInt(), 22))
        startCards.addView(newVideo, LinearLayout.LayoutParams(0, dp(142), 1.35f).apply { marginEnd = dp(10) })
        val editPhoto = toolCard("▧", "Edit photo", "Photo studio", 0xFF242033.toInt()) {
            startActivity(Intent(this, PhotoStudioActivity::class.java))
        }
        editPhoto.setBackground(rounded(0xFF242033.toInt(), 22))
        startCards.addView(editPhoto, LinearLayout.LayoutParams(0, dp(142), 1f))
        heroHeader.addView(startCards)
        body.addView(heroHeader)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(10))
        }
        content.addView(label("RECENT PROJECTS", 13f, 0xFFF4F1FA.toInt(), true))
        content.addView(gap(9))
        val recent = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(0xFF171922.toInt(), 16)
        }
        recent.addView(label("▣", 24f, 0xFF20D9C2.toInt(), true))
        val recentText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10),0,0,0) }
        recentText.addView(label("Your projects will appear here", 13f, 0xFFF4F1FA.toInt(), true))
        recentText.addView(label("Start a new video to create your first project.", 11f, 0xFF9B9BAA.toInt()))
        recent.addView(recentText)
        content.addView(recent)
        content.addView(gap(22))
        content.addView(label("CREATOR TOOLS", 13f, 0xFFF4F1FA.toInt(), true))
        content.addView(gap(12))
        val toolRows = listOf(
            listOf(Triple("▣", "Post template", "Templates") , Triple("⚡", "Join clips", "Combine videos"), Triple("◉", "Retouch", "Portrait tools")),
            listOf(Triple("✧", "AI generator", "Create visuals"), Triple("▧", "Photo tools", "Edit images"), Triple("◎", "Shoot & record", "Capture video")),
            listOf(Triple("✦", "AI tools", "Enhance & create"), Triple("CC", "Auto captions", "Subtitles"), Triple("✂", "Split video", "Make 2–3 parts")),
            listOf(Triple("◈", "Remove background", "Photo cutout"), Triple("▧", "AI photo editor", "Creative edits"), Triple("▤", "My media", "Device videos"))
        )
        for (rowItems in toolRows) {
            val row = horizontalRow()
            rowItems.forEachIndexed { index, item ->
                val action: () -> Unit = when (item.second) {
                    "Photo tools", "Retouch", "AI photo editor" -> ({ startActivity(Intent(this, PhotoStudioActivity::class.java)) })
                    "Remove background" -> ({ startActivity(Intent(this, PhotoStudioActivity::class.java)) })
                    "AI generator" -> ({ openAiStudio() })
                    "Auto captions" -> ({
                        if (selectedVideo == null) {
                            Toast.makeText(this, "पहले वीडियो चुनें।", Toast.LENGTH_SHORT).show()
                            openVideoPicker()
                        } else if (geminiApiKey.isNullOrBlank()) {
                            showGeminiKeyDialog { showCaptionGenerator() }
                        } else showCaptionGenerator()
                    })
                    "Post template" -> ({ showCreatorGenerator(3, "Post Template & Storyboard") })
                    "Shoot & record" -> ({
                        try { startActivityForResult(Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE), REQUEST_CAPTURE_VIDEO) }
                        catch (_: Exception) { Toast.makeText(this, "Camera app उपलब्ध नहीं है।", Toast.LENGTH_SHORT).show() }
                    })
                    "Split video" -> ({ if (selectedVideo == null) openVideoPicker() else startSplitExport() })
                    "Join clips" -> ({ if (selectedClips.size < 2) openVideoPicker() else exportCombinedClips() })
                    "AI tools" -> ({ openAiStudio() })
                    "My media" -> ({ openVideoPicker() })
                    else -> ({ openVideoPicker() })
                }
                row.addView(featureTile(item.first, item.second, item.third, action),
                    LinearLayout.LayoutParams(0, dp(112), 1f).apply { if (index < 2) marginEnd = dp(8) })
            }
            content.addView(row)
            content.addView(gap(10))
        }
        content.addView(gap(8))
        content.addView(label("EDITING WORKSPACE", 13f, 0xFFF4F1FA.toInt(), true))
        content.addView(gap(8))
        body.addView(content)
        body.addView(sectionLabel("EDITING WORKSPACE"))
        body.addView(gap(8))
        status = label("No video selected. Choose a clip to preview and edit.", 13f, 0xFFD0D8EC.toInt())
        workspaceContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(0xFF11131A.toInt(), 18)
            visibility = android.view.View.GONE
        }
        val workspace = workspaceContainer
        workspace.addView(status); workspace.addView(gap(10))
        videoPlayer = ExoPlayer.Builder(this).build()
        preview = PlayerView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(220))
            setBackgroundColor(0xFF080D19.toInt())
            useController = true
            player = videoPlayer
        }
        workspace.addView(preview); workspace.addView(gap(10))
        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        playPauseButton = actionChip("▶  Play / Pause", 0xFF5946A5.toInt()) {
            videoPlayer?.let { player ->
                if (player.isPlaying) player.pause() else player.play()
                playPauseButton.text = if (player.isPlaying) "Ⅱ  Pause" else "▶  Play"
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(142), dp(46)).apply { marginEnd = dp(10) }
        }
        transport.addView(playPauseButton)
        val timeHint = label("PREVIEW", 10f, 0xFF9EABC9.toInt(), true)
        transport.addView(timeHint)
        workspace.addView(transport)
        workspace.addView(gap(10))
        workspace.addView(label("PLAYBACK SPEED • PREVIEW", 11f, 0xFF9EABC9.toInt(), true))
        val speedSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("0.5× Slow", "0.75×", "1.0× Normal", "1.25×", "1.5×", "2.0× Fast"))
            setSelection(2)
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) { }
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    val speeds = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    videoPlayer?.setPlaybackParameters(androidx.media3.common.PlaybackParameters(speeds[position]))
                }
            }
        }
        workspace.addView(speedSpinner)
        workspace.addView(gap(8))
        workspace.addView(label("TIMELINE • DRAG TO SEEK", 11f, 0xFF9EABC9.toInt(), true))
        timelineTime = label("00:00 / 00:00", 12f, 0xFFE1E7F5.toInt(), true)
        workspace.addView(timelineTime)
        timelineSeekBar = SeekBar(this).apply {
            max = 1000
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(0xFFFF4FA3.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFFFFFFFF.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && durationMs > 0L) {
                        videoPlayer?.seekTo((durationMs * progress / 1000L))
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        workspace.addView(timelineSeekBar)
        workspace.addView(gap(6))
        workspace.addView(label("VIDEO TRACK • MULTI-CLIP SELECTION", 10f, 0xFF20D9C2.toInt(), true))
        clipTrackContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = rounded(0xFF1B2030.toInt(), 12)
        }
        clipTrackContainer.addView(label("No clips added yet", 11f, 0xFF9B9BAA.toInt()))
        workspace.addView(clipTrackContainer)
        workspace.addView(gap(8))
        val quickToolsScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val quickTools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        quickTools.addView(actionChip("✂  TRIM", 0xFF5B3FA8.toInt(), LinearLayout.LayoutParams(dp(105), dp(42)).apply { marginEnd = dp(7) }) {
            startInput.requestFocus()
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(startInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        })
        quickTools.addView(actionChip("◫  SPLIT", 0xFF263D5C.toInt(), LinearLayout.LayoutParams(dp(105), dp(42)).apply { marginEnd = dp(7) }) {
            startSplitExport()
        })
        quickTools.addView(actionChip("▶  SPEED", 0xFF263D5C.toInt(), LinearLayout.LayoutParams(dp(105), dp(42)).apply { marginEnd = dp(7) }) {
            speedSpinner.performClick()
        })
        quickTools.addView(actionChip("↑  EXPORT", 0xFF8D3D83.toInt(), LinearLayout.LayoutParams(dp(115), dp(42))) {
            exportTrimmedVideo()
        })
        quickTools.addView(actionChip("▣  JOIN CLIPS", 0xFF287D76.toInt(), LinearLayout.LayoutParams(dp(135), dp(42)).apply { marginStart = dp(7) }) {
            exportCombinedClips()
        })
        quickToolsScroll.addView(quickTools)
        workspace.addView(quickToolsScroll)
        workspace.addView(gap(8))
        val markRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        markRow.addView(actionChip("Set IN point", 0xFF315A79.toInt(), LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) }) {
            val seconds = (videoPlayer?.currentPosition ?: 0L) / 1000.0
            startInput.setText(String.format(Locale.US, "%.2f", seconds))
            Toast.makeText(this@MainActivity, "Trim start set.", Toast.LENGTH_SHORT).show()
        })
        markRow.addView(actionChip("Set OUT point", 0xFF315A79.toInt(), LinearLayout.LayoutParams(0, dp(46), 1f)) {
            val seconds = (videoPlayer?.currentPosition ?: 0L) / 1000.0
            endInput.setText(String.format(Locale.US, "%.2f", seconds))
            Toast.makeText(this@MainActivity, "Trim end set.", Toast.LENGTH_SHORT).show()
        })
        workspace.addView(markRow)
        workspace.addView(gap(10))
        workspace.addView(label("TRIM RANGE • SECONDS", 11f, 0xFF9EABC9.toInt(), true))
        val fields = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        startInput = EditText(this).apply {
            hint = "Start (0)"; setText("0"); setTextColor(-1); setHintTextColor(0xFF9AA5BE.toInt())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true); background = rounded(0xFF2A3650.toInt(), 12)
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(8) }
        }
        endInput = EditText(this).apply {
            hint = "End"; setTextColor(-1); setHintTextColor(0xFF9AA5BE.toInt())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine(true); background = rounded(0xFF2A3650.toInt(), 12)
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f)
        }
        fields.addView(startInput); fields.addView(endInput); workspace.addView(fields)
        workspace.addView(gap(8))
        workspace.addView(label("EXPORT QUALITY", 11f, 0xFF9EABC9.toInt(), true))
        muteOriginalAudio = android.widget.CheckBox(this).apply {
            text = "Mute original video audio on export"
            isChecked = false
            setTextColor(0xFFE1E7F5.toInt())
            buttonTintList = android.content.res.ColorStateList.valueOf(0xFFFF4FA3.toInt())
        }
        workspace.addView(muteOriginalAudio)
        resolutionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Original resolution", "720p HD", "1080p Full HD", "4K (2160p) — upscale"))
        }
        workspace.addView(resolutionSpinner)
        splitSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("2 parts", "3 parts"))
        }
        workspace.addView(splitSpinner)
        splitButton = actionChip("Split into parts", 0xFF20BFAE.toInt()) { startSplitExport() }.apply { isEnabled = false }
        workspace.addView(splitButton)
        exportButton = actionChip("Export trimmed video", 0xFFB58CFF.toInt()) { exportTrimmedVideo() }.apply { isEnabled = false }
        workspace.addView(gap(8)); workspace.addView(exportButton)
        workspace.addView(gap(8))
        workspace.addView(actionChip("Save to Gallery", 0xFF287D76.toInt()) { saveExportedVideoToGallery() })
        workspace.addView(gap(7))
        workspace.addView(actionChip("Share exported video", 0xFF344563.toInt()) { shareExportedVideo() })
        body.addView(workspace); body.addView(gap(18))
        body.addView(label("Made for creators • TechMind AI", 11f, 0xFF9B9BAA.toInt()))
        scroll.addView(body)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(page)
        timelineHandler.post(timelineTicker)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(3), 0, dp(3))
    }
    private fun gap(h: Int) = TextView(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }
    private fun sectionLabel(v: String) = label(v, 12f, 0xFF9CA9C9.toInt(), true)
    private fun horizontalRow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun weighted() = LinearLayout.LayoutParams(0, dp(116), 1f).apply { marginEnd = dp(8) }
    private fun toolCard(icon: String, title: String, sub: String, color: Int, action: () -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(8), dp(8)); background = rounded(color, 18)
            isClickable = true; isFocusable = true; setOnClickListener { action() }
            addView(label(icon, 23f, -1, true)); addView(label(title, 14f, -1, true))
            addView(label(sub, 10f, 0xFFE0E6F4.toInt()))
        }
    private fun featureTile(symbol: String, title: String, subtitle: String, action: () -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(8), dp(5), dp(8))
            background = rounded(0xFF171922.toInt(), 16)
            elevation = dp(1).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            val rainbow = intArrayOf(android.graphics.Color.rgb(255,79,163), android.graphics.Color.rgb(255,184,77), android.graphics.Color.rgb(184,240,90), android.graphics.Color.rgb(32,217,194), android.graphics.Color.rgb(93,156,255), android.graphics.Color.rgb(181,140,255))
            val tint = rainbow[(title.hashCode().ushr(1) % rainbow.size)]
            addView(label(symbol, 27f, tint, true))
            addView(label(title, 11f, 0xFFF6F3FA.toInt(), true))
            addView(label(subtitle, 9f, 0xFF9B9BAA.toInt()))
        }

    private fun actionChip(title: String, color: Int, params: LinearLayout.LayoutParams? = null, action: () -> Unit) = Button(this).apply {
        text = title; isAllCaps = false; textSize = 14f; setTextColor(-1)
        background = rounded(color, 14); setPadding(dp(12), dp(5), dp(12), dp(5))
        layoutParams = params ?: LinearLayout.LayoutParams(-1, dp(50)); setOnClickListener { action() }
    }
    private fun formatTime(ms: Long): String = String.format(Locale.US, "%02d:%02d", ms / 60000L, (ms / 1000L) % 60L)

    private fun renderClipTracks() {
        if (!::clipTrackContainer.isInitialized) return
        clipTrackContainer.removeAllViews()
        clipTrackContainer.addView(label("VIDEO • ${selectedClips.size} CLIP(S)", 10f, 0xFF20D9C2.toInt(), true))
        val lane = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        selectedClips.forEachIndexed { index, uri ->
            val tile = TextView(this).apply {
                text = "CLIP ${index + 1}\n${uri.lastPathSegment?.takeLast(12) ?: "Video"}"
                textSize = 10f; setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = rounded(if (index == 0) 0xFF6547B8.toInt() else 0xFF315A79.toInt(), 9)
                isClickable = true
                setOnClickListener {
                    selectedVideo = uri
                    videoPlayer?.apply { setMediaItem(MediaItem.fromUri(uri)); prepare(); playWhenReady = true }
                    status.text = "Previewing clip ${index + 1} of ${selectedClips.size}"
                }
            }
            lane.addView(tile, LinearLayout.LayoutParams(dp(112), dp(58)).apply { marginEnd = dp(6) })
        }
        clipTrackContainer.addView(lane)
        clipTrackContainer.addView(label("Tap a clip to preview it. Use JOIN CLIPS to export all selected clips as one video.", 9f, 0xFF9B9BAA.toInt()))
    }

    private fun openAiStudio() {
        val aiTools = arrayOf(
            "AI Script Writer", "Reel Caption & Hashtag Helper", "Video Idea Generator",
            "Storyboard & Shot List", "Thumbnail Design Guide", "Auto Caption Workflow",
            "Photo Enhancement", "Background Removal", "Image-to-Video",
            "AI Voice-over", "Noise Cleanup", "Music & Beat Ideas",
            "Long Video to Shorts", "Video Summary", "Translation & Dub", "Generate AI Image • Stability", "AI Voice • ElevenLabs", "Runway AI Video Generator", "Runway AI Music Generator"
        )
        android.app.AlertDialog.Builder(this)
            .setTitle("✦ AI CREATOR STUDIO")
            .setItems(aiTools) { _, index ->
                val title = aiTools[index]
                if (index in 0..4) {
                    if (textAiApiKey.isNullOrBlank()) showTextAiProviderDialog { showCreatorGenerator(index, title) }
                    else showCreatorGenerator(index, title)
                    return@setItems
                }
                if (index == 7) { startActivity(Intent(this, PhotoStudioActivity::class.java)); return@setItems }
                if (index == 8) { showRunwayImageToVideoDialog(); return@setItems }
                if (index == 11) { showRunwayMusicDialog(); return@setItems }
                if (index == 12) { showLongVideoShorts(); return@setItems }
                if (index == 13) { showVideoSummary(); return@setItems }
                if (index == 14) { showTranslationDub(); return@setItems }
                if (index == 5) {
                    if (geminiApiKey.isNullOrBlank()) showGeminiKeyDialog { showCaptionGenerator() }
                    else showCaptionGenerator()
                    return@setItems
                }
                if (index == 9) {
                    showVoiceoverGenerator()
                    return@setItems
                }
                if (index == 10) { showNoiseCleanup(); return@setItems }
                if (index == 15) { showStabilityImageDialog(); return@setItems }
                if (index == 16) { showElevenLabsDialog(); return@setItems }
                if (index == 17) { showRunwayVideoDialog(); return@setItems }
                if (index == 18) { showRunwayMusicDialog(); return@setItems }
                val localHelp = when (index) {
                    0 -> "Write a short-video script with a hook, scene sequence and ending. AI service connection is required for automatic generation."
                    1 -> "Create caption and hashtag ideas for Facebook Reels and YouTube Shorts. AI service connection is required for automatic suggestions."
                    2 -> "Generate original reel concepts and opening hooks. AI service connection is required."
                    3 -> "Plan scenes, shots and transitions. AI service connection is required."
                    4 -> "Plan a thumbnail title, layout and visual direction. Image-generation connection is required for automatic artwork."
                    5 -> "Automatic speech recognition and subtitle timing need a speech-to-text service."
                    6 -> "Open Photo Studio to adjust brightness, contrast, saturation, warmth and tint."
                    7 -> "Background removal needs a segmentation model or an external provider."
                    8 -> "Photo-to-video generation needs a connected video-generation provider."
                    9 -> "Voice-over generation needs a connected text-to-speech provider."
                    10 -> "Advanced audio cleanup needs an audio-processing model."
                    11 -> "Use original or licensed music. Automatic music generation needs a connected provider."
                    12 -> "Gemini suggests highlight timestamps, hooks and captions; multi-clip joining exports selected clips. Automatic highlight cutting is not available yet."
                    13 -> "Automatic transcription and summarization need an AI service."
                    else -> "Translation and dubbing need speech recognition and text-to-speech services."
                }
                android.app.AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(localHelp)
                    .setPositiveButton(if (index == 6) "Open Photo Studio" else "OK") { _, _ ->
                        if (index == 6) startActivity(Intent(this, PhotoStudioActivity::class.java))
                    }
                    .show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showCreatorGenerator(mode: Int, title: String) {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        val topic = EditText(this).apply { hint = "अपनी वीडियो का विषय लिखें"; minLines = 2; textSize = 16f }
        val style = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Emotional story", "Motivational", "Comedy", "Educational", "Devotional", "General"))
        }
        val output = TextView(this).apply { text = "विषय लिखें और Generate दबाएँ।"; textSize = 15f; setTextColor(0xFFF4F1FA.toInt()); setPadding(dp(12), dp(12), dp(12), dp(12)); background = rounded(0xFF171922.toInt(), 14) }
        panel.addView(label("VIDEO TOPIC", 12f, 0xFFFF4FA3.toInt(), true)); panel.addView(topic); panel.addView(gap(10))
        panel.addView(label("CONTENT STYLE", 12f, 0xFF20D9C2.toInt(), true)); panel.addView(style); panel.addView(gap(10))
        panel.addView(label("RESULT", 12f, 0xFFB8A4FF.toInt(), true)); panel.addView(output)
        val dialog = android.app.AlertDialog.Builder(this).setTitle(title).setView(panel).setNegativeButton("Close", null).create()
        dialog.setButton(android.app.AlertDialog.BUTTON_POSITIVE, "Generate", null as android.content.DialogInterface.OnClickListener?)
        dialog.setButton(android.app.AlertDialog.BUTTON_NEUTRAL, "Copy", null as android.content.DialogInterface.OnClickListener?)
        dialog.setOnShowListener {
            val generateButton = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
            val copyButton = dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)
            generateButton.setTextColor(0xFFFF4FA3.toInt())
            copyButton.setTextColor(0xFF20D9C2.toInt())
            generateButton.setOnClickListener {
                val subject = topic.text.toString().trim()
                if (subject.isBlank()) {
                    Toast.makeText(this, "पहले वीडियो का विषय लिखें।", Toast.LENGTH_SHORT).show()
                } else {
                    output.text = "${textAiProvider} से बनाया जा रहा है…"
                    generateWithTextAi("Create a high-quality Hindi creator output for: $subject. Style: ${style.selectedItem}. Task: ${title}. For scripts include a 3-second hook, scene-by-scene narration, emotional turn, ending and CTA. For captions include natural Hindi caption and relevant hashtags. For storyboard include shot timing and camera directions. Return clean formatted Hindi text.") { result ->
                        output.text = result
                        output.setTextIsSelectable(true)
                    }
                }
            }
            copyButton.setOnClickListener {
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Creator Studio", output.text.toString()))
                Toast.makeText(this, "Copied.", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }


    private fun defaultModelFor(provider: String): String = when (provider) {
        "Gemini" -> "gemini-2.5-flash"
        "OpenAI" -> "gpt-4.1-mini"
        "Claude" -> "claude-3-7-sonnet-latest"
        "Groq" -> "llama-3.3-70b-versatile"
        "DeepSeek" -> "deepseek-chat"
        "xAI Grok" -> "grok-3-mini"
        "Mistral" -> "mistral-small-latest"
        "Perplexity" -> "sonar"
        "Qwen" -> "qwen-plus"
        "Hugging Face" -> "meta-llama/Llama-3.3-70B-Instruct"
        "Cohere" -> "command-a-03-2025"
        "AI21" -> "jamba-1.6-mini"
        "Azure AI" -> "YOUR-DEPLOYMENT-NAME"
        "Amazon Bedrock" -> "YOUR-MODEL-ID"
        "Stability AI" -> "stable-image-ultra"
        "Black Forest Labs" -> "flux-1.1-pro"
        "Runway" -> "gen4_turbo"
        "Pika" -> "pika-2.2"
        "Luma AI" -> "ray-2"
        "ElevenLabs" -> "eleven_multilingual_v2"
        else -> "openai/gpt-4.1-mini"
    }

    private fun compatibleChatEndpoint(provider: String): String? = when (provider) {
        "OpenAI" -> "https://api.openai.com/v1/chat/completions"
        "Groq" -> "https://api.groq.com/openai/v1/chat/completions"
        "OpenRouter" -> "https://openrouter.ai/api/v1/chat/completions"
        "DeepSeek" -> "https://api.deepseek.com/chat/completions"
        "xAI Grok" -> "https://api.x.ai/v1/chat/completions"
        "Mistral" -> "https://api.mistral.ai/v1/chat/completions"
        "Perplexity" -> "https://api.perplexity.ai/chat/completions"
        "Qwen" -> "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions"
        "Hugging Face" -> "https://router.huggingface.co/v1/chat/completions"
        "AI21" -> "https://api.ai21.com/studio/v1/chat/completions"
        "Azure AI" -> null
        else -> null
    }

    private fun showTextAiProviderDialog(afterSave: (() -> Unit)? = null) {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        val providers = arrayOf("Gemini", "OpenAI", "Claude", "Groq", "OpenRouter", "DeepSeek", "xAI Grok", "Mistral", "Perplexity", "Qwen", "Hugging Face", "Cohere", "AI21", "Azure AI", "Amazon Bedrock", "Stability AI", "Black Forest Labs", "Runway", "Pika", "Luma AI", "ElevenLabs")
        val provider = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, providers)
            setSelection(providers.indexOf(textAiProvider).coerceAtLeast(0))
        }
        val model = EditText(this).apply {
            hint = "Model ID (e.g. gemini-2.5-flash)"
            setSingleLine(true)
            setText(textAiModel.ifBlank { defaultModelFor(textAiProvider) })
        }
        provider.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                model.setText(defaultModelFor(providers[position]))
            }
        }
        val key = EditText(this).apply {
            hint = "Paste selected provider API key"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        panel.addView(label("AI PROVIDER", 12f, 0xFFFF4FA3.toInt(), true)); panel.addView(provider)
        panel.addView(gap(8)); panel.addView(label("MODEL VERSION / MODEL ID", 12f, 0xFF20D9C2.toInt(), true)); panel.addView(model)
        panel.addView(label("Text chat: Gemini, Claude, OpenAI-compatible providers, Cohere v2, AI21 Jamba. Azure ke liye apna Azure OpenAI chat-completions endpoint bharein. Bedrock ke liye AWS SigV4 credentials/config abhi supported nahi.", 11f, 0xFF9B9BAA.toInt()))
        val endpoint = EditText(this).apply { hint = "Custom endpoint (Azure OpenAI URL; optional)"; setSingleLine(true); setText(textAiCustomEndpoint) }
        panel.addView(gap(8)); panel.addView(label("CUSTOM API ENDPOINT (AZURE)", 12f, 0xFF20D9C2.toInt(), true)); panel.addView(endpoint)
        panel.addView(gap(8)); panel.addView(label("API KEY", 12f, 0xFF20D9C2.toInt(), true)); panel.addView(key)
        panel.addView(label("API key Android Keystore की AES-GCM encryption से इस device पर save होगी और अगली बार ऐप खोलने पर restore होगी। Rooted/compromised device पर पूरी सुरक्षा की गारंटी नहीं; provider charges/limits लागू होंगे।", 11f, 0xFF9B9BAA.toInt()))
        android.app.AlertDialog.Builder(this).setTitle("Connect AI Provider").setView(panel)
            .setPositiveButton("Connect") { _, _ ->
                val secret = key.text.toString().trim()
                val modelId = model.text.toString().trim()
                if (secret.isBlank()) Toast.makeText(this, "API key डालें।", Toast.LENGTH_LONG).show()
                else if (modelId.isBlank()) Toast.makeText(this, "Model ID डालें।", Toast.LENGTH_LONG).show()
                else {
                    textAiProvider = provider.selectedItem.toString()
                    textAiModel = modelId
                    textAiCustomEndpoint = endpoint.text.toString().trim()
                    textAiApiKey = secret
                    if (textAiProvider == "Gemini") geminiApiKey = secret
                    persistEncryptedCredentials()
                    Toast.makeText(this, "$textAiProvider connected • key encrypted on device", Toast.LENGTH_SHORT).show()
                    afterSave?.invoke()
                }
            }
            .setNeutralButton("Get API key") { _, _ ->
                val url = when (provider.selectedItem.toString()) {
                    "OpenAI" -> "https://platform.openai.com/api-keys"
                    "Claude" -> "https://console.anthropic.com/settings/keys"
                    "Groq" -> "https://console.groq.com/keys"
                    "OpenRouter" -> "https://openrouter.ai/keys"
                    "DeepSeek" -> "https://platform.deepseek.com/api_keys"
                    "xAI Grok" -> "https://console.x.ai/"
                    "Mistral" -> "https://console.mistral.ai/api-keys/"
                    "Perplexity" -> "https://www.perplexity.ai/settings/api"
                    "Qwen" -> "https://dashscope.console.aliyun.com/"
                    "Hugging Face" -> "https://huggingface.co/settings/tokens"
                    "Cohere" -> "https://dashboard.cohere.com/api-keys"
                    "AI21" -> "https://studio.ai21.com/"
                    "Azure AI" -> "https://ai.azure.com/"
                    "Amazon Bedrock" -> "https://console.aws.amazon.com/bedrock/"
                    "Stability AI" -> "https://platform.stability.ai/account/keys"
                    "Black Forest Labs" -> "https://api.bfl.ai/"
                    "Runway" -> "https://dev.runwayml.com/"
                    "Pika" -> "https://pika.art/"
                    "Luma AI" -> "https://lumalabs.ai/dream-machine"
                    "ElevenLabs" -> "https://elevenlabs.io/app/settings/api-keys"
                    else -> "https://aistudio.google.com/apikey"
                }
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun generateWithTextAi(prompt: String, done: (String) -> Unit) {
        val key = textAiApiKey
        if (key.isNullOrBlank()) { showTextAiProviderDialog { generateWithTextAi(prompt, done) }; return }
        val provider = textAiProvider
        val model = textAiModel.ifBlank { defaultModelFor(provider) }
        Thread {
            val result = try {
                val responseText = when (provider) {
                    "Gemini" -> {
                        val url = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/" + java.net.URLEncoder.encode(model, "UTF-8") + ":generateContent?key=" + java.net.URLEncoder.encode(key, "UTF-8"))
                        val conn = (url.openConnection() as java.net.HttpURLConnection).apply { requestMethod = "POST"; connectTimeout = 20000; readTimeout = 90000; doOutput = true; setRequestProperty("Content-Type", "application/json") }
                        val body = org.json.JSONObject().put("contents", org.json.JSONArray().put(org.json.JSONObject().put("parts", org.json.JSONArray().put(org.json.JSONObject().put("text", prompt))))).toString()
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode
                        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val raw = stream.bufferedReader().use { it.readText() }; conn.disconnect()
                        if (code !in 200..299) throw Exception("Gemini API $code: " + raw.take(400))
                        org.json.JSONObject(raw).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).optString("text", "")
                    }
                    "Cohere" -> {
                        val conn = (java.net.URL("https://api.cohere.com/v2/chat").openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 90000; doOutput = true
                            setRequestProperty("Content-Type", "application/json"); setRequestProperty("Authorization", "Bearer $key")
                        }
                        val body = org.json.JSONObject().put("model", model)
                            .put("messages", org.json.JSONArray().put(org.json.JSONObject().put("role", "user").put("content", prompt))).toString()
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode; val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val raw = stream.bufferedReader().use { it.readText() }; conn.disconnect()
                        if (code !in 200..299) throw Exception("Cohere API $code: " + raw.take(400))
                        org.json.JSONObject(raw).getJSONObject("message").getJSONArray("content").getJSONObject(0).optString("text", "")
                    }
                    "Azure AI" -> {
                        val endpointUrl = textAiCustomEndpoint.trim()
                        if (endpointUrl.isBlank()) throw Exception("Azure OpenAI chat-completions endpoint URL भरें।")
                        val conn = (java.net.URL(endpointUrl).openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 90000; doOutput = true
                            setRequestProperty("Content-Type", "application/json"); setRequestProperty("api-key", key)
                        }
                        val body = org.json.JSONObject().put("messages", org.json.JSONArray().put(org.json.JSONObject().put("role", "user").put("content", prompt))).toString()
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode; val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val raw = stream.bufferedReader().use { it.readText() }; conn.disconnect()
                        if (code !in 200..299) throw Exception("Azure AI API $code: " + raw.take(400))
                        org.json.JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "")
                    }
                    "Claude" -> {
                        val url = java.net.URL("https://api.anthropic.com/v1/messages")
                        val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 90000; doOutput = true
                            setRequestProperty("Content-Type", "application/json"); setRequestProperty("x-api-key", key)
                            setRequestProperty("anthropic-version", "2023-06-01")
                        }
                        val body = org.json.JSONObject().put("model", model).put("max_tokens", 2048)
                            .put("messages", org.json.JSONArray().put(org.json.JSONObject().put("role", "user").put("content", prompt))).toString()
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode; val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val raw = stream.bufferedReader().use { it.readText() }; conn.disconnect()
                        if (code !in 200..299) throw Exception("Claude API $code: " + raw.take(400))
                        org.json.JSONObject(raw).getJSONArray("content").getJSONObject(0).optString("text", "")
                    }
                    else -> {
                        val base = compatibleChatEndpoint(provider)
                            ?: throw Exception("$provider का dedicated API adapter इस text-chat सुविधा में उपलब्ध नहीं है।")
                        val conn = (java.net.URL(base).openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 90000; doOutput = true
                            setRequestProperty("Content-Type", "application/json"); setRequestProperty("Authorization", "Bearer $key")
                        }
                        val body = org.json.JSONObject().put("model", model)
                            .put("messages", org.json.JSONArray().put(org.json.JSONObject().put("role", "user").put("content", prompt))).toString()
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode; val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val raw = stream.bufferedReader().use { it.readText() }; conn.disconnect()
                        if (code !in 200..299) throw Exception("$provider API $code: " + raw.take(400))
                        org.json.JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "")
                    }
                }
                responseText.ifBlank { "AI से खाली जवाब मिला।" }
            } catch (e: Exception) { "AI connection error: " + (e.message ?: "Unknown error") }
            runOnUiThread { done(result) }
        }.start()
    }

    private fun showGeminiKeyDialog(afterSave: (() -> Unit)? = null) {
        val input = EditText(this).apply { hint = "Paste Gemini API key"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine(true) }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        panel.addView(label("GEMINI API KEY", 12f, 0xFFFF4FA3.toInt(), true)); panel.addView(input)
        panel.addView(label("API key Android Keystore की AES-GCM encryption से इस device पर save होगी और अगली बार ऐप खोलने पर restore होगी। इसे चैट में साझा न करें। Rooted/compromised device पर पूरी सुरक्षा की गारंटी नहीं; Gemini charges/limits लागू हो सकते हैं।", 11f, 0xFF9B9BAA.toInt()))
        android.app.AlertDialog.Builder(this).setTitle("Connect Google Gemini").setView(panel)
            .setPositiveButton("Connect") { _, _ ->
                val key = input.text.toString().trim()
                if (key.isBlank()) Toast.makeText(this, "API key डालें।", Toast.LENGTH_LONG).show()
                else { geminiApiKey = key; textAiApiKey = key; textAiProvider = "Gemini"; persistEncryptedCredentials(); Toast.makeText(this, "Gemini key इस device पर encrypted रूप से save हुई।", Toast.LENGTH_SHORT).show(); afterSave?.invoke() }
            }
            .setNeutralButton("Get API key") { _, _ -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun credentialSecretKey(): SecretKey {
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "TechMindAI.Credentials.v1"
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun persistEncryptedCredentials() {
        try {
            val data = org.json.JSONObject()
                .put("provider", textAiProvider).put("model", textAiModel)
                .put("endpoint", textAiCustomEndpoint)
                .put("textKey", textAiApiKey ?: "").put("geminiKey", geminiApiKey ?: "")
                .toString().toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, credentialSecretKey())
            val encrypted = cipher.doFinal(data)
            val payload = org.json.JSONObject()
                .put("iv", android.util.Base64.encodeToString(cipher.iv, android.util.Base64.NO_WRAP))
                .put("data", android.util.Base64.encodeToString(encrypted, android.util.Base64.NO_WRAP))
            getSharedPreferences("techmind_secure_credentials", MODE_PRIVATE).edit()
                .putString("payload_v1", payload.toString()).apply()
        } catch (e: Exception) {
            Toast.makeText(this, "Secure key storage unavailable: ${e.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun restoreEncryptedCredentials() {
        try {
            val raw = getSharedPreferences("techmind_secure_credentials", MODE_PRIVATE)
                .getString("payload_v1", null) ?: return
            val payload = org.json.JSONObject(raw)
            val iv = android.util.Base64.decode(payload.getString("iv"), android.util.Base64.NO_WRAP)
            val encrypted = android.util.Base64.decode(payload.getString("data"), android.util.Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, credentialSecretKey(), GCMParameterSpec(128, iv))
            val data = org.json.JSONObject(String(cipher.doFinal(encrypted), Charsets.UTF_8))
            textAiProvider = data.optString("provider", "Gemini")
            textAiModel = data.optString("model", "gemini-2.5-flash")
            textAiCustomEndpoint = data.optString("endpoint", "")
            textAiApiKey = data.optString("textKey", "").takeIf { it.isNotBlank() }
            geminiApiKey = data.optString("geminiKey", "").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            getSharedPreferences("techmind_secure_credentials", MODE_PRIVATE).edit().remove("payload_v1").apply()
            textAiApiKey = null
            geminiApiKey = null
        }
    }

    private fun generateWithGemini(prompt: String, done: (String) -> Unit) {
        val key = geminiApiKey
        if (key.isNullOrBlank()) { showGeminiKeyDialog { generateWithGemini(prompt, done) }; return }
        Thread {
            val result = try {
                val url = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=" + java.net.URLEncoder.encode(key, "UTF-8"))
                val conn = (url.openConnection() as java.net.HttpURLConnection).apply { requestMethod = "POST"; connectTimeout = 20000; readTimeout = 90000; doOutput = true; setRequestProperty("Content-Type", "application/json") }
                val body = org.json.JSONObject().put("contents", org.json.JSONArray().put(org.json.JSONObject().put("parts", org.json.JSONArray().put(org.json.JSONObject().put("text", prompt))))).toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val response = stream.bufferedReader().use { it.readText() }; conn.disconnect()
                if (code !in 200..299) throw Exception("Gemini API error $code: " + runCatching { org.json.JSONObject(response).getJSONObject("error").optString("message") }.getOrDefault(response.take(300)))
                org.json.JSONObject(response).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).optString("text", "खाली जवाब मिला।")
            } catch (e: Exception) { "AI connection error: " + (e.message ?: "Unknown error") }
            runOnUiThread { done(result) }
        }.start()
    }

    private fun parseSrt(text: String): List<SrtCue> {
        val timePattern = Regex("""(\d{2}):(\d{2}):(\d{2})[,.](\d{3})\s*-->\s*(\d{2}):(\d{2}):(\d{2})[,.](\d{3})""")
        fun toMs(h: String, m: String, sec: String, ms: String): Long =
            (((h.toLong() * 60L + m.toLong()) * 60L + sec.toLong()) * 1000L) + ms.toLong()
        return text.replace("\r", "").split(Regex("\n\\s*\n")).mapNotNull { block ->
            val match = timePattern.find(block) ?: return@mapNotNull null
            val caption = block.substring(match.range.last + 1).trim()
            if (caption.isBlank()) return@mapNotNull null
            val g = match.groupValues
            val start = toMs(g[1], g[2], g[3], g[4])
            val end = toMs(g[5], g[6], g[7], g[8])
            if (end <= start) null else SrtCue(start, end, caption)
        }.sortedBy { it.startMs }
    }

    private fun showCaptionGenerator() {
        val uri = selectedVideo
        if (uri == null) {
            android.app.AlertDialog.Builder(this).setTitle("AI Auto Captions").setMessage("पहले New video से MP4 वीडियो चुनें। अभी Gemini inline transcription के लिए 15 MB तक की वीडियो समर्थित है।").setPositiveButton("OK", null).show()
            return
        }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        val language = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Hindi", "English", "Hindi + English")) }
        val output = TextView(this).apply { text = "वीडियो से subtitle transcript बनाया जाएगा।"; textSize = 14f; setTextColor(0xFFF4F1FA.toInt()); setPadding(dp(12), dp(12), dp(12), dp(12)); background = rounded(0xFF171922.toInt(), 14) }
        panel.addView(label("CAPTION LANGUAGE", 12f, 0xFFFF4FA3.toInt(), true)); panel.addView(language); panel.addView(gap(8))
        panel.addView(label("SRT SUBTITLES", 12f, 0xFF20D9C2.toInt(), true)); panel.addView(output)
        panel.addView(gap(8))
        val saveSrtButton = actionChip("↓  SAVE SRT FILE", 0xFF315A79.toInt()) {
            val srt = output.text.toString()
            if (!srt.contains("-->")) {
                Toast.makeText(this, "पहले captions Generate करें।", Toast.LENGTH_SHORT).show()
            } else {
                try {
                    val dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
                    if (!dir.exists()) dir.mkdirs()
                    val file = File(dir, "VideoCreator_Captions_" + System.currentTimeMillis() + ".srt")
                    file.writeText(srt, Charsets.UTF_8)
                    val fileUri = FileProvider.getUriForFile(this, packageName + ".provider", file)
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "application/x-subrip"
                        putExtra(Intent.EXTRA_STREAM, fileUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(share, "Save or share SRT captions"))
                } catch (e: Exception) {
                    Toast.makeText(this, "SRT save failed: " + (e.message ?: "Error"), Toast.LENGTH_LONG).show()
                }
            }
        }
        val importSrtButton = actionChip("↑  IMPORT SRT FOR VIDEO EXPORT", 0xFF315A79.toInt()) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/x-subrip", "text/plain", "application/octet-stream"))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            startActivityForResult(intent, REQUEST_PICK_SRT)
        }
        panel.addView(importSrtButton)
        panel.addView(saveSrtButton)
        val dialog = android.app.AlertDialog.Builder(this).setTitle("AI Auto Captions • Gemini").setView(panel).setNegativeButton("Close", null).create()
        dialog.setButton(android.app.AlertDialog.BUTTON_POSITIVE, "Generate", null as android.content.DialogInterface.OnClickListener?)
        dialog.setButton(android.app.AlertDialog.BUTTON_NEUTRAL, "Copy SRT", null as android.content.DialogInterface.OnClickListener?)
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (geminiApiKey.isNullOrBlank()) {
                    showGeminiKeyDialog { dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick() }
                    return@setOnClickListener
                }
                val lang = language.selectedItem.toString()
                output.text = "वीडियो प्रोसेस हो रही है… कृपया ऐप खुला रखें।"
                Thread {
                    try {
                        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Video read नहीं हो सकी।")
                        if (bytes.size > 15 * 1024 * 1024) throw Exception("वीडियो 15 MB से बड़ी है। छोटी/कम्प्रेस की हुई MP4 चुनें।")
                        val mime = contentResolver.getType(uri) ?: "video/mp4"
                        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                        val prompt = "Transcribe all spoken dialogue from this video in $lang. Return subtitles as valid SRT with sequential numbers and timestamps HH:MM:SS,mmm. Do not describe visuals. If speech is absent, say No speech detected."
                        val result = geminiVideoRequest(b64, mime, prompt)
                        val parsedCues = parseSrt(result)
                        runOnUiThread {
                            output.text = result
                            output.setTextIsSelectable(true)
                            subtitleCues = parsedCues
                            if (parsedCues.isNotEmpty()) status.text = "AI subtitles ready • ${parsedCues.size} cues will be burned into the next trimmed export."
                        }
                    } catch (e: Exception) { runOnUiThread { output.text = "Caption error: " + (e.message ?: "Unknown error") } }
                }.start()
            }
            dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val clip = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clip.setPrimaryClip(android.content.ClipData.newPlainText("Subtitles SRT", output.text.toString()))
                Toast.makeText(this, "SRT copied.", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    private fun geminiVideoRequest(base64: String, mime: String, prompt: String): String {
        val key = geminiApiKey ?: throw Exception("Gemini API key connect करें।")
        val parts = org.json.JSONArray().put(org.json.JSONObject().put("inline_data", org.json.JSONObject().put("mime_type", mime).put("data", base64))).put(org.json.JSONObject().put("text", prompt))
        val body = org.json.JSONObject().put("contents", org.json.JSONArray().put(org.json.JSONObject().put("parts", parts))).toString()
        val url = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=" + java.net.URLEncoder.encode(key, "UTF-8"))
        val conn = (url.openConnection() as java.net.HttpURLConnection).apply { requestMethod = "POST"; connectTimeout = 30000; readTimeout = 180000; doOutput = true; setRequestProperty("Content-Type", "application/json") }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode; val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val response = stream.bufferedReader().use { it.readText() }; conn.disconnect()
        if (code !in 200..299) throw Exception("Gemini API error $code: " + runCatching { org.json.JSONObject(response).getJSONObject("error").optString("message") }.getOrDefault(response.take(300)))
        return org.json.JSONObject(response).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).optString("text", "No transcript returned.")
    }


    private fun showVideoSummary() {
        val uri = selectedVideo
        if (uri == null) {
            android.app.AlertDialog.Builder(this).setTitle("Video Summary")
                .setMessage("पहले New video से MP4 चुनें। Gemini inline analysis के लिए अभी 15 MB तक की वीडियो समर्थित है।")
                .setPositiveButton("Choose video") { _, _ -> openVideoPicker() }.setNegativeButton("Cancel", null).show()
            return
        }
        val output = TextView(this).apply {
            text = "वीडियो का सार, मुख्य घटनाएँ और जरूरी बिंदु यहाँ दिखेंगे।"
            textSize = 14f; setTextColor(0xFFF4F1FA.toInt()); setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(0xFF171922.toInt(), 14); setTextIsSelectable(true)
        }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)); addView(output) }
        val dialog = android.app.AlertDialog.Builder(this).setTitle("AI Video Summary • Gemini")
            .setView(panel).setNegativeButton("Close", null).setPositiveButton("Summarize", null).create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                if (geminiApiKey.isNullOrBlank()) { showGeminiKeyDialog { dialog.getButton(-1).performClick() }; return@setOnClickListener }
                output.text = "वीडियो का विश्लेषण हो रहा है…"
                dialog.getButton(-1).isEnabled = false
                Thread {
                    try {
                        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Video read नहीं हो सकी।")
                        if (bytes.size > 15 * 1024 * 1024) throw Exception("वीडियो 15 MB से बड़ी है। छोटी MP4 चुनें।")
                        val mime = contentResolver.getType(uri) ?: "video/mp4"
                        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                        val prompt = "Summarize this video in clear Hindi. Give: 1) one-line summary, 2) detailed summary, 3) key events in order, 4) important names/claims only if clearly present, 5) suggested title and social caption. Do not invent details."
                        val result = geminiVideoRequest(b64, mime, prompt)
                        runOnUiThread { output.text = result; dialog.getButton(-1).isEnabled = true }
                    } catch (e: Exception) {
                        runOnUiThread { output.text = "Summary failed: " + (e.message ?: "Unknown error"); dialog.getButton(-1).isEnabled = true }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun showTranslationDub() {
        val uri = selectedVideo
        if (uri == null) {
            android.app.AlertDialog.Builder(this).setTitle("Translation & Dub")
                .setMessage("पहले New video से MP4 चुनें। अभी Gemini inline analysis के लिए 15 MB तक की वीडियो समर्थित है।")
                .setPositiveButton("Choose video") { _, _ -> openVideoPicker() }.setNegativeButton("Cancel", null).show()
            return
        }
        val language = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Hindi", "English (India)", "English (US)"))
        }
        val output = EditText(this).apply {
            hint = "Translated narration will appear here"; minLines = 5; gravity = Gravity.TOP
            setTextColor(0xFFF4F1FA.toInt()); setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(0xFF171922.toInt(), 14)
        }
        val statusText = label("वीडियो से बोली गई बात का अनुवाद तैयार होगा। Dub audio फोन के TTS voice से बनेगा।", 11f, 0xFF9B9BAA.toInt())
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        panel.addView(label("TARGET LANGUAGE", 11f, 0xFFFF4FA3.toInt(), true)); panel.addView(language)
        panel.addView(gap(8)); panel.addView(output); panel.addView(gap(8)); panel.addView(statusText)
        val dialog = android.app.AlertDialog.Builder(this).setTitle("Translate & Create Dub Voice")
            .setView(panel).setNegativeButton("Close", null).setPositiveButton("Translate", null).create()
        dialog.setButton(android.app.AlertDialog.BUTTON_NEUTRAL, "Create Dub Video", null as android.content.DialogInterface.OnClickListener?)
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                if (geminiApiKey.isNullOrBlank()) { showGeminiKeyDialog { dialog.getButton(-1).performClick() }; return@setOnClickListener }
                val target = language.selectedItem.toString()
                statusText.text = "अनुवाद हो रहा है…"
                dialog.getButton(-1).isEnabled = false
                Thread {
                    try {
                        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Video read नहीं हो सकी।")
                        if (bytes.size > 15 * 1024 * 1024) throw Exception("वीडियो 15 MB से बड़ी है। छोटी MP4 चुनें।")
                        val mime = contentResolver.getType(uri) ?: "video/mp4"
                        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                        val prompt = "Transcribe the spoken dialogue in this video and translate it into natural $target. Preserve the original meaning and speaker order. Return clean narration text without timestamps or invented dialogue."
                        val result = geminiVideoRequest(b64, mime, prompt)
                        runOnUiThread { output.setText(result); statusText.text = "अनुवाद तैयार। अब Create Dub Audio दबाकर डिवाइस voice से audio बनाएँ।"; dialog.getButton(-1).isEnabled = true }
                    } catch (e: Exception) {
                        runOnUiThread { statusText.text = "Translation failed: " + (e.message ?: "Unknown error"); dialog.getButton(-1).isEnabled = true }
                    }
                }.start()
            }
            dialog.getButton(-3).setOnClickListener {
                val narration = output.text.toString().trim()
                if (narration.isBlank()) { Toast.makeText(this, "पहले अनुवाद तैयार करें।", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val locale = when (language.selectedItemPosition) { 1 -> Locale("en", "IN"); 2 -> Locale.US; else -> Locale("hi", "IN") }
                val dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: cacheDir
                if (!dir.exists()) dir.mkdirs()
                val audioFile = File(dir, "TranslatedDub_" + System.currentTimeMillis() + ".wav")
                statusText.text = "Dub voice बनाई जा रही है…"
                synthesizeVoiceToFile(locale, narration, audioFile) { ok, error ->
                    if (ok) {
                        statusText.text = "Dub audio ready • mixing narration into video…"
                        exportDubbedVideo(uri, audioFile, statusText)
                    } else statusText.text = "Dub audio failed: " + (error ?: "TTS error")
                }
            }
        }
        dialog.show()
    }

    private fun exportDubbedVideo(videoUri: Uri, dubbedAudio: File, statusText: TextView) {
        if (!dubbedAudio.exists() || dubbedAudio.length() == 0L) {
            statusText.text = "Dub export failed: generated audio file is missing."
            return
        }
        val outputDir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: cacheDir
        if (!outputDir.exists()) outputDir.mkdirs()
        val output = File(outputDir, "TechMindAI_Dubbed_" + System.currentTimeMillis() + ".mp4")
        val videoItem = EditedMediaItem.Builder(MediaItem.fromUri(videoUri))
            .setRemoveAudio(true)
            .build()
        val audioItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(dubbedAudio)))
            .build()
        val videoSequence = EditedMediaItemSequence.Builder(listOf(videoItem)).build()
        val narrationSequence = EditedMediaItemSequence.Builder(listOf(audioItem)).build()
        val composition = androidx.media3.transformer.Composition.Builder(videoSequence, narrationSequence).build()
        statusText.text = "Exporting dubbed video… Original audio is replaced by the translated voice."
        val exportTransformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                    runOnUiThread {
                        exportedFile = output
                        statusText.text = "Dubbed video ready • \${output.name}. Use Save to Gallery or Share exported video."
                        Toast.makeText(this@MainActivity, "Translated voice added to video successfully.", Toast.LENGTH_LONG).show()
                    }
                }
                override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                    runOnUiThread {
                        statusText.text = "Dub video export failed: " + (exportException.message ?: "Unknown error")
                        Toast.makeText(this@MainActivity, "Dub export failed: " + (exportException.message ?: "Unknown error"), Toast.LENGTH_LONG).show()
                    }
                }
            })
            .build()
        try {
            exportTransformer.start(composition, output.absolutePath)
            transformer = exportTransformer
        } catch (e: Exception) {
            statusText.text = "Could not start dub export: " + (e.message ?: "Unknown error")
        }
    }

    private fun showLongVideoShorts() {
        val uri = selectedVideo
        if (uri == null) {
            android.app.AlertDialog.Builder(this).setTitle("Long Video to Shorts")
                .setMessage("पहले New video से एक वीडियो चुनें। अभी Gemini inline analysis के लिए अधिकतम 15 MB MP4 समर्थित है।")
                .setPositiveButton("Choose video") { _, _ -> openVideoPicker() }.setNegativeButton("Cancel", null).show()
            return
        }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        val style = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Facebook Reels • 9:16", "YouTube Shorts • 9:16", "Instagram Reels • 9:16"))
        }
        val output = TextView(this).apply {
            text = "AI will suggest the strongest short-form moments, hooks, and clip ranges."
            textSize = 13f; setTextColor(0xFFF4F1FA.toInt()); setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(0xFF171922.toInt(), 14); setTextIsSelectable(true)
        }
        panel.addView(label("SHORT-FORM PLATFORM", 11f, 0xFFFF4FA3.toInt(), true)); panel.addView(style)
        panel.addView(gap(8)); panel.addView(output)
        var shortsDialog: android.app.AlertDialog? = null
        val applyFirst = actionChip("USE FIRST SUGGESTED CLIP IN TRIM", 0xFF287D76.toInt()) {
            try {
                val raw = output.text.toString()
                val arrayText = raw.substring(raw.indexOf("["), raw.lastIndexOf("]") + 1)
                val clips = org.json.JSONArray(arrayText)
                if (clips.length() == 0) throw Exception("No exact clip range returned.")
                val first = clips.getJSONObject(0)
                val start = first.optDouble("start_seconds", Double.NaN)
                val end = first.optDouble("end_seconds", Double.NaN)
                if (start.isNaN() || end.isNaN() || start < 0 || end <= start || end * 1000 > durationMs + 1000) throw Exception("Invalid timestamps. Check times manually.")
                startInput.setText(String.format(Locale.US, "%.2f", start))
                endInput.setText(String.format(Locale.US, "%.2f", end))
                shortsDialog?.dismiss()
                Toast.makeText(this, "Highlight loaded into TRIM. Review before export.", Toast.LENGTH_LONG).show()
            } catch (e: Exception) { Toast.makeText(this, "Could not apply range: " + (e.message ?: "Invalid response"), Toast.LENGTH_LONG).show() }
        }
        val exportAll = actionChip("EXPORT ALL SUGGESTED CLIPS", 0xFF315A79.toInt()) {
            try {
                val raw = output.text.toString()
                val arrayText = raw.substring(raw.indexOf("["), raw.lastIndexOf("]") + 1)
                val clips = org.json.JSONArray(arrayText)
                if (clips.length() == 0) throw Exception("No clip ranges returned.")
                val valid = mutableListOf<Pair<Long, Long>>()
                for (i in 0 until clips.length()) {
                    val clip = clips.getJSONObject(i)
                    val start = clip.optDouble("start_seconds", Double.NaN)
                    val end = clip.optDouble("end_seconds", Double.NaN)
                    if (start.isNaN() || end.isNaN() || start < 0 || end <= start || end * 1000 > durationMs + 1000) {
                        throw Exception("Invalid timestamps in suggestion ${i + 1}.")
                    }
                    valid.add((start * 1000).toLong() to (end * 1000).toLong())
                }
                shortsDialog?.dismiss()
                exportSuggestedShorts(uri, valid, 0, mutableListOf())
            } catch (e: Exception) {
                Toast.makeText(this, "Could not export suggestions: " + (e.message ?: "Invalid response"), Toast.LENGTH_LONG).show()
            }
        }
        panel.addView(gap(8)); panel.addView(applyFirst)
        panel.addView(gap(6)); panel.addView(exportAll)
        val dialog = android.app.AlertDialog.Builder(this).setTitle("Long Video → Shorts").setView(panel)
            .setNegativeButton("Close", null).setPositiveButton("Analyze video", null).create()
        shortsDialog = dialog
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                if (geminiApiKey.isNullOrBlank()) {
                    showGeminiKeyDialog { dialog.getButton(-1).performClick() }
                    return@setOnClickListener
                }
                val platform = style.selectedItem.toString()
                output.text = "Analyzing video… keep the app open."
                dialog.getButton(-1).isEnabled = false
                Thread {
                    try {
                        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Could not read selected video.")
                        if (bytes.size > 15 * 1024 * 1024) throw Exception("Selected video is over 15 MB. Choose a smaller/compressed MP4.")
                        val mime = contentResolver.getType(uri) ?: "video/mp4"
                        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                        val request = "Analyze this video for $platform. Return ONLY a valid JSON array of up to 5 objects with keys start_seconds (number), end_seconds (number), hook, title, caption. Use exact timeline ranges visible in the video. Never invent timestamps; if exact times cannot be identified, return an empty array. No markdown fences or extra text."
                        val result = geminiVideoRequest(b64, mime, request)
                        runOnUiThread { output.text = result; dialog.getButton(-1).isEnabled = true }
                    } catch (e: Exception) {
                        runOnUiThread { output.text = "Analysis failed: ${e.message ?: "Unknown error"}"; dialog.getButton(-1).isEnabled = true }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun exportSuggestedShorts(videoUri: Uri, ranges: List<Pair<Long, Long>>, index: Int, outputs: MutableList<File>) {
        if (index >= ranges.size) {
            exportedFile = outputs.lastOrNull()
            lastShortExports = outputs.toList()
            exportButton.isEnabled = true
            status.text = "${outputs.size} suggested Shorts exported. Use Save to Gallery to copy all parts to Movies/TechMindAI."
            Toast.makeText(this, "${outputs.size} Shorts exported successfully.", Toast.LENGTH_LONG).show()
            return
        }
        val (startMs, endMs) = ranges[index]
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(startMs)
            .setEndPositionMs(endMs)
            .build()
        val item = MediaItem.Builder().setUri(videoUri).setClippingConfiguration(clipping).build()
        val shortEffects = mutableListOf<androidx.media3.common.Effect>()
        val selectedHeight = if (::resolutionSpinner.isInitialized) when (resolutionSpinner.selectedItemPosition) {
            1 -> 720
            2 -> 1080
            3 -> 2160
            else -> 0
        } else 0
        if (selectedHeight > 0) shortEffects.add(Presentation.createForHeight(selectedHeight))
        if (subtitleCues.isNotEmpty()) {
            val shortCues = subtitleCues.mapNotNull { cue ->
                val from = maxOf(cue.startMs, startMs)
                val to = minOf(cue.endMs, endMs)
                if (to <= from) null else SrtCue(from - startMs, to - startMs, cue.text)
            }
            if (shortCues.isNotEmpty()) shortEffects.add(OverlayEffect(listOf(TimedSrtOverlay(shortCues))))
        }
        val edited = EditedMediaItem.Builder(item)
            .setRemoveAudio(::muteOriginalAudio.isInitialized && muteOriginalAudio.isChecked)
            .setEffects(Effects(emptyList(), shortEffects))
            .build()
        val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "TechMindAI").apply { mkdirs() }
        val output = File(dir, "Short_${index + 1}_${System.currentTimeMillis()}.mp4")
        exportButton.isEnabled = false
        status.text = "Exporting suggested Short ${index + 1} of ${ranges.size}…"
        val job = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                    runOnUiThread {
                        outputs.add(output)
                        exportSuggestedShorts(videoUri, ranges, index + 1, outputs)
                    }
                }
                override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                    runOnUiThread {
                        exportButton.isEnabled = true
                        status.text = "Short ${index + 1} export failed: " + (exportException.message ?: "Unknown error")
                        Toast.makeText(this@MainActivity, status.text, Toast.LENGTH_LONG).show()
                    }
                }
            })
            .build()
        transformer = job
        try {
            job.start(edited, output.absolutePath)
        } catch (e: Exception) {
            exportButton.isEnabled = true
            status.text = "Could not start Short ${index + 1}: " + (e.message ?: "Unknown error")
        }
    }

    private fun showVoiceoverGenerator() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        val script = EditText(this).apply {
            hint = "अपना voice-over script लिखें या paste करें…"
            minLines = 5
            gravity = Gravity.TOP
            textSize = 15f
        }
        val language = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Hindi (India)", "English (India)", "English (US)"))
        }
        val voiceStatus = label("फोन में उपलब्ध Text-to-Speech voice इस्तेमाल होगी।", 11f, 0xFF9B9BAA.toInt())
        panel.addView(label("VOICE SCRIPT", 12f, 0xFFFF4FA3.toInt(), true))
        panel.addView(script)
        panel.addView(gap(8))
        panel.addView(label("LANGUAGE", 12f, 0xFF20D9C2.toInt(), true))
        panel.addView(language)
        panel.addView(voiceStatus)
        val dialog = android.app.AlertDialog.Builder(this).setTitle("AI Voice-over • Device TTS").setView(panel).setNegativeButton("Close", null).create()
        dialog.setButton(android.app.AlertDialog.BUTTON_POSITIVE, "Generate Voice", null as android.content.DialogInterface.OnClickListener?)
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text = script.text.toString().trim()
                if (text.isBlank()) {
                    Toast.makeText(this, "पहले voice-over script लिखें।", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val locale = when (language.selectedItemPosition) {
                    1 -> Locale("en", "IN")
                    2 -> Locale.US
                    else -> Locale("hi", "IN")
                }
                val dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: cacheDir
                if (!dir.exists()) dir.mkdirs()
                val audioFile = File(dir, "CreatorVoice_" + System.currentTimeMillis() + ".wav")
                voiceStatus.text = "Voice तैयार हो रही है…"
                synthesizeVoiceToFile(locale, text, audioFile) { ok, error ->
                    runOnUiThread {
                        if (ok) {
                            voiceStatus.text = "Voice तैयार • " + audioFile.name
                            val uri = FileProvider.getUriForFile(this@MainActivity, packageName + ".provider", audioFile)
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "audio/wav"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(send, "Save or share voice-over"))
                        } else voiceStatus.text = "Voice generation failed: " + (error ?: "TTS error")
                    }
                }
            }
        }
        dialog.show()
    }

    private fun synthesizeVoiceToFile(locale: Locale, text: String, file: File, done: (Boolean, String?) -> Unit) {
        var engine: android.speech.tts.TextToSpeech? = null
        engine = android.speech.tts.TextToSpeech(this) { initStatus ->
            val tts = engine
            if (initStatus != android.speech.tts.TextToSpeech.SUCCESS || tts == null) {
                runOnUiThread { done(false, "फोन का Text-to-Speech engine शुरू नहीं हुआ") }
                return@TextToSpeech
            }
            val languageStatus = tts.setLanguage(locale)
            if (languageStatus < android.speech.tts.TextToSpeech.LANG_AVAILABLE) {
                tts.shutdown()
                runOnUiThread { done(false, "इस भाषा की voice फोन में उपलब्ध नहीं है। TTS language pack install करें।") }
                return@TextToSpeech
            }
            tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(id: String?) { }
                override fun onDone(id: String?) {
                    tts.shutdown()
                    runOnUiThread { done(file.exists() && file.length() > 0L, if (file.exists()) null else "Audio file नहीं बनी") }
                }
                @Deprecated("Deprecated callback")
                override fun onError(id: String?) {
                    tts.shutdown()
                    runOnUiThread { done(false, "Speech synthesis failed") }
                }
                override fun onError(id: String?, errorCode: Int) {
                    tts.shutdown()
                    runOnUiThread { done(false, "Speech synthesis error $errorCode") }
                }
            })
            val result = tts.synthesizeToFile(text, android.os.Bundle(), file, "creator_voice_" + System.currentTimeMillis())
            if (result != android.speech.tts.TextToSpeech.SUCCESS) {
                tts.shutdown()
                runOnUiThread { done(false, "Voice export शुरू नहीं हो पाया") }
            }
        }
    }

    private fun buildCreatorText(mode: Int, topic: String, style: String): String {
        val hook = when (style) {
            "Emotional story" -> "एक ऐसी कहानी, जिसका अंत आपकी आँखें नम कर देगा…"
            "Motivational" -> "हार मानने से पहले यह बात एक बार जरूर सुन लेना…"
            "Comedy" -> "आगे जो हुआ, उसकी किसी ने कल्पना भी नहीं की थी!"
            "Educational" -> "क्या आप जानते हैं कि " + topic + " के बारे में यह जरूरी बात?"
            "Devotional" -> "जब विश्वास सच्चा हो, तो रास्ता जरूर मिलता है…"
            else -> "आज की इस वीडियो में " + topic + " से जुड़ी एक खास बात जानेंगे…"
        }
        return when (mode) {
            0 -> """VIDEO SCRIPT • $style

HOOK (पहले 3 सेकंड)
$hook

SCENE 1 — शुरुआत
$topic का परिचय दें। दर्शक को बताएं कि यह कहानी/विषय क्यों महत्वपूर्ण है।

SCENE 2 — कहानी आगे बढ़ाएँ
मुख्य घटना को छोटे, साफ और भावनात्मक वाक्यों में दिखाएँ। हर 5–7 सेकंड में नया दृश्य रखें।

SCENE 3 — मुख्य मोड़
एक अप्रत्याशित जानकारी या भावनात्मक मोड़ सामने लाएँ।

ENDING
कहानी/जानकारी का सार दें और दर्शक को सोचने के लिए एक सवाल दें।

CALL TO ACTION
अगर वीडियो पसंद आए तो अपने विचार कमेंट में लिखें और ऐसी वीडियो के लिए फॉलो करें।

EDITING NOTES
9:16 vertical • साफ voice-over • readable subtitles • केवल licensed/original music"""
            1 -> """SOCIAL CAPTION

$topic — एक ऐसी बात जो आपको अंत तक जोड़े रखेगी। ❤️
आपकी राय क्या है? कमेंट में जरूर बताइए।
ऐसी और वीडियो के लिए पेज को Follow करें।

HASHTAGS
#VideoCreator #ReelsIndia #HindiContent #FacebookReels #Shorts"""
            2 -> """VIDEO IDEA

विषय: $topic
शैली: $style

1. सवाल से शुरुआत करें: दर्शक इस विषय के बारे में क्या नहीं जानते?
2. कहानी/समस्या का छोटा परिचय दें।
3. एक surprising fact या emotional twist जोड़ें।
4. अंत में दर्शकों से एक आसान सवाल पूछें।

HOOK OPTIONS
• $hook
• "आखिर ऐसा क्यों हुआ? पूरी बात जानिए…"
• "इस छोटी-सी बात ने सब कुछ बदल दिया…" """
            3 -> """STORYBOARD • $topic

SHOT 1 (0–3 sec): Close-up + strong hook text
SHOT 2 (3–8 sec): Establish the place/person/topic
SHOT 3 (8–15 sec): Show the main event with voice-over
SHOT 4 (15–22 sec): Reveal the twist/key information
SHOT 5 (22–30 sec): Emotional/payoff ending + CTA

STYLE: $style
FORMAT: 9:16 vertical
SUBTITLES: Large, high-contrast Hindi captions
AUDIO: Clear narration + licensed background track"""
            else -> """THUMBNAIL PLAN

MAIN TITLE: ${topic.uppercase().take(34)}

SUPPORT TEXT: "पूरी कहानी देखें"
LAYOUT: 9:16 safe area; subject on one side, bold title on the other.
COLORS: Dark background with bright rainbow accent.
STYLE: $style
NOTE: Use your own photo or licensed artwork; keep text short and readable."""
        }
    }
    private fun exportCombinedClips() {
        if (selectedClips.size < 2) {
            Toast.makeText(this, "कम से कम 2 वीडियो चुनें।", Toast.LENGTH_SHORT).show()
            openVideoPicker()
            return
        }
        try {
            var timelineOffsetMs = 0L
            val targetHeight = if (::resolutionSpinner.isInitialized) when (resolutionSpinner.selectedItemPosition) {
                1 -> 720
                2 -> 1080
                3 -> 2160
                else -> 0
            } else 0
            val items = selectedClips.map { clipUri ->
                val retriever = android.media.MediaMetadataRetriever()
                val clipDurationMs = try {
                    retriever.setDataSource(this, clipUri)
                    retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } finally {
                    try { retriever.release() } catch (_: Exception) { }
                }
                val clipStartMs = timelineOffsetMs
                val clipEndMs = clipStartMs + clipDurationMs
                val effects = mutableListOf<androidx.media3.common.Effect>()
                if (targetHeight > 0) effects.add(Presentation.createForHeight(targetHeight))
                if (subtitleCues.isNotEmpty()) {
                    val localCues = subtitleCues.mapNotNull { cue ->
                        val from = maxOf(cue.startMs, clipStartMs)
                        val to = minOf(cue.endMs, clipEndMs)
                        if (to <= from) null else SrtCue(from - clipStartMs, to - clipStartMs, cue.text)
                    }
                    if (localCues.isNotEmpty()) effects.add(OverlayEffect(listOf(TimedSrtOverlay(localCues))))
                }
                timelineOffsetMs = clipEndMs
                EditedMediaItem.Builder(MediaItem.fromUri(clipUri))
                    .setRemoveAudio(::muteOriginalAudio.isInitialized && muteOriginalAudio.isChecked)
                    .setEffects(Effects(emptyList(), effects))
                    .build()
            }
            val sequence = androidx.media3.transformer.EditedMediaItemSequence.Builder(items).build()
            val composition = androidx.media3.transformer.Composition.Builder(sequence).build()
            val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "TechMindAI").apply { mkdirs() }
            val output = File(dir, "Joined_" + System.currentTimeMillis() + ".mp4")
            exportButton.isEnabled = false
            status.text = "Joining " + selectedClips.size + " clips… Please keep the app open."
            transformer = Transformer.Builder(this)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                        runOnUiThread {
                            exportedFile = output
                            exportButton.isEnabled = true
                            status.text = "Joined video exported • " + output.name
                            Toast.makeText(this@MainActivity, "All clips joined successfully.", Toast.LENGTH_LONG).show()
                            val uri = FileProvider.getUriForFile(this@MainActivity, packageName + ".provider", output)
                            val share = Intent(Intent.ACTION_SEND).apply { type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            startActivity(Intent.createChooser(share, "Share joined video"))
                        }
                    }
                    override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                        runOnUiThread {
                            exportButton.isEnabled = true
                            status.text = "Join failed: " + (exportException.message ?: "Unknown error")
                            Toast.makeText(this@MainActivity, status.text, Toast.LENGTH_LONG).show()
                        }
                    }
                })
                .build()
            transformer?.start(composition, output.absolutePath)
        } catch (e: Exception) {
            exportButton.isEnabled = true
            status.text = "Could not start clip join: " + (e.message ?: "Unknown error")
            Toast.makeText(this, status.text, Toast.LENGTH_LONG).show()
        }
    }


    private fun showStabilityImageDialog() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        val prompt = EditText(this).apply { hint = "Describe image (Hindi or English)"; minLines = 3 }
        val key = EditText(this).apply { hint = "Stability AI API key"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine(true) }
        val model = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("core", "ultra")); }
        panel.addView(label("IMAGE PROMPT",12f,0xFFFF4FA3.toInt(),true)); panel.addView(prompt)
        panel.addView(label("QUALITY",12f,0xFF20D9C2.toInt(),true)); panel.addView(model)
        panel.addView(label("STABILITY API KEY",12f,0xFF20D9C2.toInt(),true)); panel.addView(key)
        val dialog = android.app.AlertDialog.Builder(this).setTitle("Stability AI • Image Generator").setView(panel).setNegativeButton("Cancel",null).create()
        dialog.setButton(-1,"Generate",null as android.content.DialogInterface.OnClickListener?)
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                val p=prompt.text.toString().trim(); val k=key.text.toString().trim()
                if(p.isBlank() || k.isBlank()){ Toast.makeText(this,"Prompt aur API key dono bharein.",Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val quality=model.selectedItem.toString()
                dialog.getButton(-1).isEnabled=false
                Thread {
                    try {
                        val boundary="----TechMind"+System.currentTimeMillis()
                        val url=java.net.URL("https://api.stability.ai/v2beta/stable-image/generate/"+quality)
                        val c=url.openConnection() as java.net.HttpURLConnection
                        c.requestMethod="POST"; c.connectTimeout=30000; c.readTimeout=120000; c.doOutput=true
                        c.setRequestProperty("Authorization","Bearer "+k); c.setRequestProperty("Accept","image/*")
                        c.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary)
                        c.outputStream.use { out ->
                            fun field(n:String,v:String) { out.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\""+n+"\"\r\n\r\n"+v+"\r\n").toByteArray(Charsets.UTF_8)) }
                            field("prompt",p); field("output_format","png"); field("aspect_ratio","9:16")
                            out.write(("--"+boundary+"--\r\n").toByteArray(Charsets.UTF_8))
                        }
                        val code=c.responseCode
                        if(code !in 200..299) throw Exception("Stability API $code: "+(c.errorStream?.bufferedReader()?.use{it.readText()} ?: "Request failed").take(300))
                        val bytes=c.inputStream.use{it.readBytes()}; c.disconnect()
                        if(bytes.isEmpty()) throw Exception("Image response empty")
                        val dir=File(getExternalFilesDir(Environment.DIRECTORY_PICTURES),"TechMindAI").apply{mkdirs()}
                        val file=File(dir,"AI_Image_"+System.currentTimeMillis()+".png"); file.writeBytes(bytes)
                        runOnUiThread {
                            Toast.makeText(this,"Image saved: "+file.name,Toast.LENGTH_LONG).show()
                            val uri=FileProvider.getUriForFile(this,packageName+".provider",file)
                            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{type="image/png";putExtra(Intent.EXTRA_STREAM,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)},"Share AI image"))
                            dialog.dismiss()
                        }
                    } catch(e:Exception) { runOnUiThread { dialog.getButton(-1).isEnabled=true; Toast.makeText(this,"Image generation failed: "+(e.message ?: "Error"),Toast.LENGTH_LONG).show() } }
                }.start()
            }
        }
        dialog.show()
    }

    private fun showNoiseCleanup() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        val key = EditText(this).apply {
            hint = "ElevenLabs API key (Audio Isolation permission required)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val note = label("MP3, WAV, M4A जैसे audio files से background noise हटाएँ। Cleanup के बाद selected video की original आवाज़ को साफ audio से replace कर सकते हैं या cleaned MP3 share कर सकते हैं। ElevenLabs API usage charges/limits लागू हो सकते हैं।", 11f, 0xFF9B9BAA.toInt())
        val choose = actionChip("SELECT AUDIO & CLEAN NOISE", 0xFF315A79.toInt()) {
            val secret = key.text.toString().trim()
            if (secret.isBlank()) {
                Toast.makeText(this, "ElevenLabs API key डालें।", Toast.LENGTH_SHORT).show()
            } else {
                pendingNoiseCleanupKey = secret
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "audio/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }
                startActivityForResult(intent, REQUEST_PICK_AUDIO)
            }
        }
        panel.addView(label("ELEVENLABS AUDIO ISOLATION", 12f, 0xFF20D9C2.toInt(), true))
        panel.addView(key)
        panel.addView(gap(8))
        panel.addView(note)
        panel.addView(gap(12))
        panel.addView(choose)
        noiseCleanupDialog = android.app.AlertDialog.Builder(this).setTitle("AI Noise Cleanup").setView(panel)
            .setNegativeButton("Close") { _, _ -> pendingNoiseCleanupKey = ""; noiseCleanupDialog = null }.create()
        noiseCleanupDialog?.show()
    }

    private fun cleanAudioNoise(uri: Uri) {
        val secret = pendingNoiseCleanupKey
        if (secret.isBlank()) {
            Toast.makeText(this, "API key missing. Open Noise Cleanup again.", Toast.LENGTH_LONG).show()
            return
        }
        pendingNoiseCleanupKey = ""
        noiseCleanupDialog?.dismiss()
        noiseCleanupDialog = null
        status.text = "Uploading audio for AI noise cleanup…"
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Audio file could not be read.")
                if (bytes.isEmpty()) throw Exception("Audio file is empty.")
                if (bytes.size > 25 * 1024 * 1024) throw Exception("For this mobile workflow, choose an audio file under 25 MB.")
                val mime = contentResolver.getType(uri) ?: "audio/mpeg"
                val boundary = "TechMindAI" + System.currentTimeMillis()
                val connection = (java.net.URL("https://api.elevenlabs.io/v1/audio-isolation").openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30000
                    readTimeout = 180000
                    doOutput = true
                    setRequestProperty("xi-api-key", secret)
                    setRequestProperty("Accept", "audio/mpeg")
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                }
                connection.outputStream.use { out ->
                    out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"audio\"; filename=\"source_audio\"\r\nContent-Type: $mime\r\n\r\n").toByteArray(Charsets.UTF_8))
                    out.write(bytes)
                    out.write("\r\n".toByteArray(Charsets.UTF_8))
                    out.write(("--$boundary\r\nContent-Disposition: form-data; name=\"file_format\"\r\n\r\nother\r\n").toByteArray(Charsets.UTF_8))
                    out.write(("--$boundary--\r\n").toByteArray(Charsets.UTF_8))
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val error = (connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "Request failed").take(500)
                    connection.disconnect()
                    throw Exception("ElevenLabs API $code: $error")
                }
                val cleaned = connection.inputStream.use { it.readBytes() }
                connection.disconnect()
                if (cleaned.isEmpty()) throw Exception("Cleaned audio response was empty.")
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_MUSIC), "TechMindAI").apply { mkdirs() }
                val file = File(dir, "NoiseCleaned_" + System.currentTimeMillis() + ".mp3")
                file.writeBytes(cleaned)
                runOnUiThread {
                    status.text = "Noise cleanup complete • ${file.name}"
                    cleanedAudioFile = file
                    Toast.makeText(this, "Cleaned audio saved: ${file.name}", Toast.LENGTH_LONG).show()
                    android.app.AlertDialog.Builder(this)
                        .setTitle("AI Noise Cleanup complete")
                        .setItems(arrayOf("Use cleaned audio in selected video", "Share cleaned MP3", "Later")) { _, choice ->
                            when (choice) {
                                0 -> {
                                    val video = selectedVideo
                                    if (video == null) Toast.makeText(this, "पहले video select करें, फिर Noise Cleanup चलाएँ।", Toast.LENGTH_LONG).show()
                                    else exportDubbedVideo(video, file, status)
                                }
                                1 -> {
                                    val fileUri = FileProvider.getUriForFile(this, packageName + ".provider", file)
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "audio/mpeg"
                                        putExtra(Intent.EXTRA_STREAM, fileUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    startActivity(Intent.createChooser(share, "Share cleaned audio"))
                                }
                            }
                        }.show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Noise cleanup failed: ${e.message ?: "Unknown error"}"
                    Toast.makeText(this, "Noise cleanup failed: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun showElevenLabsDialog() {
        val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(8),dp(18),dp(8))}
        val text=EditText(this).apply{hint="Voice-over text";minLines=3}
        val voice=EditText(this).apply{hint="Voice ID (e.g. JBFqnCBsd6RMkjVDRZzb)";setSingleLine(true);setText("JBFqnCBsd6RMkjVDRZzb")}
        val key=EditText(this).apply{hint="ElevenLabs API key";inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;setSingleLine(true)}
        val model=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,arrayOf("eleven_multilingual_v2","eleven_flash_v2_5","eleven_v3"))}
        panel.addView(label("TEXT",12f,0xFFFF4FA3.toInt(),true));panel.addView(text)
        panel.addView(label("VOICE ID",12f,0xFF20D9C2.toInt(),true));panel.addView(voice)
        panel.addView(label("MODEL",12f,0xFF20D9C2.toInt(),true));panel.addView(model)
        panel.addView(label("ELEVENLABS API KEY",12f,0xFF20D9C2.toInt(),true));panel.addView(key)
        val dialog=android.app.AlertDialog.Builder(this).setTitle("ElevenLabs • AI Voice").setView(panel).setNegativeButton("Cancel",null).create()
        dialog.setButton(-1,"Generate MP3",null as android.content.DialogInterface.OnClickListener?)
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                val t=text.text.toString().trim();val v=voice.text.toString().trim();val k=key.text.toString().trim()
                if(t.isBlank()||v.isBlank()||k.isBlank()){Toast.makeText(this,"Text, Voice ID aur API key bharein.",Toast.LENGTH_SHORT).show();return@setOnClickListener}
                val modelId=model.selectedItem.toString()
                dialog.getButton(-1).isEnabled=false
                Thread {
                    try {
                        val url=java.net.URL("https://api.elevenlabs.io/v1/text-to-speech/"+java.net.URLEncoder.encode(v,"UTF-8")+"?output_format=mp3_44100_128")
                        val c=url.openConnection() as java.net.HttpURLConnection
                        c.requestMethod="POST";c.connectTimeout=30000;c.readTimeout=120000;c.doOutput=true
                        c.setRequestProperty("xi-api-key",k);c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","audio/mpeg")
                        val body=org.json.JSONObject().put("text",t).put("model_id",modelId).toString()
                        c.outputStream.use{it.write(body.toByteArray(Charsets.UTF_8))}
                        val code=c.responseCode
                        if(code !in 200..299) throw Exception("ElevenLabs API $code: "+(c.errorStream?.bufferedReader()?.use{it.readText()} ?: "Request failed").take(300))
                        val bytes=c.inputStream.use{it.readBytes()};c.disconnect()
                        if(bytes.isEmpty())throw Exception("Audio response empty")
                        val dir=File(getExternalFilesDir(Environment.DIRECTORY_MUSIC),"TechMindAI").apply{mkdirs()}
                        val file=File(dir,"Voice_"+System.currentTimeMillis()+".mp3");file.writeBytes(bytes)
                        runOnUiThread {
                            Toast.makeText(this,"MP3 saved: "+file.name,Toast.LENGTH_LONG).show()
                            val uri=FileProvider.getUriForFile(this,packageName+".provider",file)
                            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{type="audio/mpeg";putExtra(Intent.EXTRA_STREAM,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)},"Share AI voice"))
                            dialog.dismiss()
                        }
                    }catch(e:Exception){runOnUiThread{dialog.getButton(-1).isEnabled=true;Toast.makeText(this,"Voice generation failed: "+(e.message ?: "Error"),Toast.LENGTH_LONG).show()}}
                }.start()
            }
        }
        dialog.show()
    }

    private fun showRunwayImageToVideoDialog() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        val prompt = EditText(this).apply { hint = "Describe photo motion"; minLines = 3 }
        val key = EditText(this).apply { hint = "Runway API key"; inputType = 129; setSingleLine(true) }
        val model = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("seedance2_5", "gen4.5", "gen4_turbo")) }
        val ratio = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Portrait 9:16", "Landscape 16:9")) }
        panel.addView(label("PHOTO TO VIDEO • RUNWAY", 12f, 0xFFFF4FA3.toInt(), true))
        panel.addView(prompt); panel.addView(model); panel.addView(ratio); panel.addView(key)
        panel.addView(label("Photo max 5 MB. Paid API credits may be used.", 10f, 0xFFB8AFC8.toInt()))
        val dialog = android.app.AlertDialog.Builder(this).setTitle("Image to Video").setView(panel).setNegativeButton("Cancel", null).setPositiveButton("Choose Photo", null).create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                val p = prompt.text.toString().trim()
                val k = key.text.toString().trim()
                if (p.isBlank() || p.length > 1000) { prompt.error = "Enter 1–1000 characters"; return@setOnClickListener }
                if (k.isBlank()) { key.error = "Runway key required"; return@setOnClickListener }
                imageVideoPrompt = p
                imageVideoKey = k
                imageVideoModel = model.selectedItem.toString()
                imageVideoRatio = if (ratio.selectedItemPosition == 0) "720:1280" else "1280:720"
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) }
                startActivityForResult(pick, REQUEST_PICK_IMAGE_TO_VIDEO)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun generateImageToVideo(uri: Uri) {
        val key = imageVideoKey
        val prompt = imageVideoPrompt
        val model = imageVideoModel
        val ratio = imageVideoRatio
        imageVideoKey = ""; imageVideoPrompt = ""
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Photo could not be read")
                if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) throw Exception("Choose a photo up to 5 MB")
                val mime = contentResolver.getType(uri)?.takeIf { it == "image/png" || it == "image/jpeg" || it == "image/webp" } ?: "image/jpeg"
                val dataUri = "data:" + mime + ";base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                val body = org.json.JSONObject().put("model", model).put("promptImage", dataUri).put("promptText", prompt).put("ratio", ratio).put("duration", 5)
                val c = (java.net.URL("https://api.dev.runwayml.com/v1/image_to_video").openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 30000; readTimeout = 60000; doOutput = true
                    setRequestProperty("Authorization", "Bearer " + key); setRequestProperty("X-Runway-Version", "2024-11-06"); setRequestProperty("Content-Type", "application/json")
                }
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = c.responseCode
                val response = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                c.disconnect()
                if (code !in 200..299) throw Exception("Runway API " + code + ": " + response.take(300))
                val id = org.json.JSONObject(response).optString("id")
                if (id.isBlank()) throw Exception("Runway task ID missing")
                var state = "PENDING"; var videoUrl = ""; var failure = ""
                for (attempt in 0 until 120) {
                    Thread.sleep(5000L)
                    val check = (java.net.URL("https://api.dev.runwayml.com/v1/tasks/" + id).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "GET"; connectTimeout = 20000; readTimeout = 30000
                        setRequestProperty("Authorization", "Bearer " + key); setRequestProperty("X-Runway-Version", "2024-11-06")
                    }
                    val statusCode = check.responseCode
                    val result = (if (statusCode in 200..299) check.inputStream else check.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    check.disconnect()
                    if (statusCode !in 200..299) throw Exception("Task check failed: " + result.take(250))
                    val task = org.json.JSONObject(result)
                    state = task.optString("status", "UNKNOWN").uppercase(Locale.US)
                    if (state == "SUCCEEDED") { videoUrl = task.optJSONArray("output")?.optString(0).orEmpty(); break }
                    if (state == "FAILED") { failure = task.optJSONObject("failure")?.optString("message").orEmpty(); break }
                }
                if (state != "SUCCEEDED" || videoUrl.isBlank()) throw Exception(failure.ifBlank { "Task pending or output unavailable: " + id })
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "TechMindAI").apply { mkdirs() }
                val output = File(dir, "ImageToVideo_" + System.currentTimeMillis() + ".mp4")
                java.net.URL(videoUrl).openStream().use { input -> output.outputStream().use { out -> input.copyTo(out) } }
                runOnUiThread {
                    exportedFile = output
                    status.text = "Image-to-video ready: " + output.name
                    Toast.makeText(this, "AI video generated from photo.", Toast.LENGTH_LONG).show()
                    val outUri = FileProvider.getUriForFile(this, packageName + ".provider", output)
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, outUri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "Share AI video"))
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Image-to-video failed: " + (e.message ?: "Error"); Toast.makeText(this, status.text, Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun showRunwayVideoDialog() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(4)) }
        val prompt = EditText(this).apply {
            hint = "Describe your video (up to 1000 characters)"; setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9AA5BE.toInt()); minLines = 3; maxLines = 5
            background = rounded(0xFF20283A.toInt(), 12); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val key = EditText(this).apply {
            hint = "Runway API key"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true); setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF9AA5BE.toInt())
            background = rounded(0xFF20283A.toInt(), 12); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val model = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("gen4.5", "seedance2_5", "seedance2_5_fast"))
        }
        val ratio = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("720:1280 • Portrait 9:16", "1280:720 • Landscape 16:9"))
        }
        panel.addView(label("TEXT TO VIDEO • RUNWAY", 12f, 0xFFFF4FA3.toInt(), true))
        panel.addView(gap(8)); panel.addView(prompt); panel.addView(gap(10))
        panel.addView(label("MODEL", 10f, 0xFF9EABC9.toInt(), true)); panel.addView(model)
        panel.addView(gap(8)); panel.addView(label("FORMAT", 10f, 0xFF9EABC9.toInt(), true)); panel.addView(ratio)
        panel.addView(gap(8)); panel.addView(key); panel.addView(gap(8))
        panel.addView(label("Generation may use paid credits. Your API key is used for this request only.", 10f, 0xFFB8AFC8.toInt()))
        val dialog = android.app.AlertDialog.Builder(this).setTitle("Runway AI Video").setView(panel).setNegativeButton("Cancel", null).setPositiveButton("Generate", null).create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                val text = prompt.text.toString().trim()
                val secret = key.text.toString().trim()
                if (text.isBlank() || text.length > 1000) { prompt.error = "Enter 1–1000 characters"; return@setOnClickListener }
                if (secret.isBlank()) { key.error = "Runway API key required"; return@setOnClickListener }
                val selectedModel = model.selectedItem.toString()
                val selectedRatio = if (ratio.selectedItemPosition == 0) "720:1280" else "1280:720"
                dialog.getButton(-1).isEnabled = false
                Toast.makeText(this, "Runway generation started; it may take several minutes.", Toast.LENGTH_LONG).show()
                Thread {
                    try {
                        val body = org.json.JSONObject().put("model", selectedModel).put("promptText", text).put("ratio", selectedRatio).put("duration", 5)
                        val create = (java.net.URL("https://api.dev.runwayml.com/v1/text_to_video").openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"; connectTimeout = 30000; readTimeout = 60000; doOutput = true
                            setRequestProperty("Authorization", "Bearer $secret")
                            setRequestProperty("X-Runway-Version", "2024-11-06")
                            setRequestProperty("Content-Type", "application/json")
                        }
                        create.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                        val createCode = create.responseCode
                        val createText = (if (createCode in 200..299) create.inputStream else create.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                        create.disconnect()
                        if (createCode !in 200..299) throw Exception("Runway API $createCode: ${createText.take(350)}")
                        val taskId = org.json.JSONObject(createText).optString("id")
                        if (taskId.isBlank() || taskId == "null") throw Exception("Runway did not return a task ID.")
                        var taskStatus = "PENDING"
                        var videoUrl = ""
                        var taskError = ""
                        for (attempt in 0 until 120) {
                            Thread.sleep(5000L)
                            val check = (java.net.URL("https://api.dev.runwayml.com/v1/tasks/$taskId").openConnection() as java.net.HttpURLConnection).apply {
                                requestMethod = "GET"; connectTimeout = 20000; readTimeout = 30000
                                setRequestProperty("Authorization", "Bearer $secret")
                                setRequestProperty("X-Runway-Version", "2024-11-06")
                            }
                            val checkCode = check.responseCode
                            val checkText = (if (checkCode in 200..299) check.inputStream else check.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                            check.disconnect()
                            if (checkCode !in 200..299) throw Exception("Task status $checkCode: ${checkText.take(250)}")
                            val task = org.json.JSONObject(checkText)
                            taskStatus = task.optString("status", "UNKNOWN").uppercase(Locale.US)
                            if (taskStatus == "SUCCEEDED") {
                                val outputs = task.optJSONArray("output")
                                if (outputs != null && outputs.length() > 0) videoUrl = outputs.optString(0)
                                if (videoUrl.isBlank()) videoUrl = task.optJSONObject("output")?.optString("video_url").orEmpty()
                                break
                            }
                            if (taskStatus == "FAILED") {
                                taskError = task.optJSONObject("failure")?.optString("message").orEmpty()
                                if (taskError.isBlank()) taskError = task.optString("error", "Generation failed")
                                break
                            }
                        }
                        if (taskStatus != "SUCCEEDED" || videoUrl.isBlank()) throw Exception(if (taskStatus == "FAILED") taskError else "Task is still processing or returned no video URL: $taskId")
                        val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "TechMindAI").apply { mkdirs() }
                        val outputFile = File(dir, "Runway_${System.currentTimeMillis()}.mp4")
                        java.net.URL(videoUrl).openStream().use { input -> outputFile.outputStream().use { output -> input.copyTo(output) } }
                        runOnUiThread {
                            Toast.makeText(this, "AI video saved: ${outputFile.name}", Toast.LENGTH_LONG).show()
                            val uri = FileProvider.getUriForFile(this, packageName + ".provider", outputFile)
                            val share = Intent(Intent.ACTION_SEND).apply { type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            startActivity(Intent.createChooser(share, "Share AI video"))
                            dialog.dismiss()
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            dialog.getButton(-1).isEnabled = true
                            Toast.makeText(this, "Runway failed: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun showRunwayMusicDialog() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(4)) }
        val prompt = EditText(this).apply {
            hint = "Describe genre, mood, instruments and tempo"
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF9AA5BE.toInt()); minLines = 3; maxLines = 5
            background = rounded(0xFF20283A.toInt(), 12); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val key = EditText(this).apply {
            hint = "Runway API key"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true); setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF9AA5BE.toInt())
            background = rounded(0xFF20283A.toInt(), 12); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val duration = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("30 seconds", "60 seconds", "90 seconds"))
        }
        val instrumental = android.widget.CheckBox(this).apply {
            text = "Instrumental only"; isChecked = true; setTextColor(0xFFF4F1FA.toInt())
        }
        panel.addView(label("AI MUSIC • RUNWAY", 12f, 0xFFFF4FA3.toInt(), true))
        panel.addView(gap(8)); panel.addView(prompt); panel.addView(gap(8))
        panel.addView(label("TRACK LENGTH", 10f, 0xFF9EABC9.toInt(), true)); panel.addView(duration)
        panel.addView(instrumental); panel.addView(gap(8)); panel.addView(key)
        panel.addView(gap(8))
        panel.addView(label("This service may charge credits for the requested duration. API key is used for this request only.", 10f, 0xFFB8AFC8.toInt()))
        val dialog = android.app.AlertDialog.Builder(this).setTitle("Runway AI Music").setView(panel).setNegativeButton("Cancel", null).setPositiveButton("Generate", null).create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                val description = prompt.text.toString().trim()
                val secret = key.text.toString().trim()
                if (description.isBlank() || description.length > 4100) { prompt.error = "Enter a description (max 4100 characters)"; return@setOnClickListener }
                if (secret.isBlank()) { key.error = "Runway API key required"; return@setOnClickListener }
                val seconds = when (duration.selectedItemPosition) { 1 -> 60; 2 -> 90; else -> 30 }
                val body = org.json.JSONObject().put("model", "eleven_music_v2_5").put("promptText", description)
                    .put("duration", seconds).put("instrumental", instrumental.isChecked)
                dialog.getButton(-1).isEnabled = false
                Toast.makeText(this, "AI music generation started.", Toast.LENGTH_LONG).show()
                Thread {
                    try {
                        val create = (java.net.URL("https://api.dev.runwayml.com/v1/text_to_music").openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"; connectTimeout = 30000; readTimeout = 60000; doOutput = true
                            setRequestProperty("Authorization", "Bearer $secret"); setRequestProperty("X-Runway-Version", "2024-11-06")
                            setRequestProperty("Content-Type", "application/json")
                        }
                        create.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                        val code = create.responseCode
                        val response = (if (code in 200..299) create.inputStream else create.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                        create.disconnect()
                        if (code !in 200..299) throw Exception("Runway API $code: ${response.take(350)}")
                        val taskId = org.json.JSONObject(response).optString("id")
                        if (taskId.isBlank() || taskId == "null") throw Exception("Runway did not return a task ID.")
                        var state = "PENDING"; var audioUrl = ""; var failure = ""
                        for (attempt in 0 until 120) {
                            Thread.sleep(5000L)
                            val check = (java.net.URL("https://api.dev.runwayml.com/v1/tasks/$taskId").openConnection() as java.net.HttpURLConnection).apply {
                                requestMethod = "GET"; connectTimeout = 20000; readTimeout = 30000
                                setRequestProperty("Authorization", "Bearer $secret"); setRequestProperty("X-Runway-Version", "2024-11-06")
                            }
                            val statusCode = check.responseCode
                            val statusText = (if (statusCode in 200..299) check.inputStream else check.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                            check.disconnect()
                            if (statusCode !in 200..299) throw Exception("Task status $statusCode: ${statusText.take(250)}")
                            val task = org.json.JSONObject(statusText)
                            state = task.optString("status", "UNKNOWN").uppercase(Locale.US)
                            if (state == "SUCCEEDED") {
                                val outputs = task.optJSONArray("output")
                                if (outputs != null && outputs.length() > 0) audioUrl = outputs.optString(0)
                                if (audioUrl.isBlank()) audioUrl = task.optJSONObject("output")?.optString("audio_url").orEmpty()
                                break
                            }
                            if (state == "FAILED") { failure = task.optJSONObject("failure")?.optString("message").orEmpty().ifBlank { task.optString("error", "Generation failed") }; break }
                        }
                        if (state != "SUCCEEDED" || audioUrl.isBlank()) throw Exception(if (state == "FAILED") failure else "Music task is still processing or returned no audio URL: $taskId")
                        val dir = File(getExternalFilesDir(Environment.DIRECTORY_MUSIC), "TechMindAI").apply { mkdirs() }
                        val file = File(dir, "Runway_Music_${System.currentTimeMillis()}.mp3")
                        java.net.URL(audioUrl).openStream().use { input -> file.outputStream().use { output -> input.copyTo(output) } }
                        runOnUiThread {
                            Toast.makeText(this, "Music saved: ${file.name}", Toast.LENGTH_LONG).show()
                            val uri = FileProvider.getUriForFile(this, packageName + ".provider", file)
                            val share = Intent(Intent.ACTION_SEND).apply { type = "audio/mpeg"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            startActivity(Intent.createChooser(share, "Share AI music"))
                            dialog.dismiss()
                        }
                    } catch (e: Exception) {
                        runOnUiThread { dialog.getButton(-1).isEnabled = true; Toast.makeText(this, "Music generation failed: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show() }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun showComing(feature: String) {
        Toast.makeText(this, "$feature is planned for a later development stage.", Toast.LENGTH_LONG).show()
    }

    private fun openVideoPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_PICK_VIDEO)
    }

    @Deprecated("Deprecated Android picker callback retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_IMAGE_TO_VIDEO && resultCode == RESULT_OK) {
            val imageUri = data?.data ?: return
            try { contentResolver.takePersistableUriPermission(imageUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) { }
            generateImageToVideo(imageUri)
            return
        }
        if (requestCode == REQUEST_PICK_AUDIO && resultCode == RESULT_OK) {
            val audioUri = data?.data ?: return
            try { contentResolver.takePersistableUriPermission(audioUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) { }
            cleanAudioNoise(audioUri)
            return
        }
        if (requestCode == REQUEST_PICK_SRT && resultCode == RESULT_OK) {
            val srtUri = data?.data ?: return
            try {
                try { contentResolver.takePersistableUriPermission(srtUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) { }
                val rawSrt = contentResolver.openInputStream(srtUri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: throw Exception("SRT file could not be read.")
                val parsed = parseSrt(rawSrt)
                if (parsed.isEmpty()) throw Exception("Valid SRT cues were not found. Check timestamps and subtitle text.")
                subtitleCues = parsed
                status.text = "SRT loaded • ${parsed.size} subtitle cues will be burned into the next trimmed export."
                Toast.makeText(this, "SRT loaded: ${parsed.size} subtitles", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "SRT import failed: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
            }
            return
        }
        if ((requestCode == REQUEST_PICK_VIDEO || requestCode == REQUEST_CAPTURE_VIDEO) && resultCode == RESULT_OK) {
            val picked = mutableListOf<Uri>()
            data?.clipData?.let { clips ->
                for (i in 0 until clips.itemCount) picked.add(clips.getItemAt(i).uri)
            }
            if (picked.isEmpty()) data?.data?.let { picked.add(it) }
            if (picked.isEmpty()) return
            selectedClips.clear()
            selectedClips.addAll(picked.distinct())
            val uri = selectedClips.first()
            selectedVideo = uri
            renderClipTracks()
            workspaceContainer.visibility = android.view.View.VISIBLE
            exportedFile = null
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) { }
            status.text = "Loading video preview…"
            videoPlayer?.apply {
                repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE
                setMediaItem(MediaItem.fromUri(uri))
                prepare()
                playWhenReady = true
                addListener(object : androidx.media3.common.Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        runOnUiThread {
                            playPauseButton.text = if (isPlaying) "Ⅱ  Pause" else "▶  Play"
                        }
                    }
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == androidx.media3.common.Player.STATE_READY) {
                            durationMs = duration.coerceAtLeast(0L)
                            val size = videoSize
                            videoWidth = size.width
                            videoHeight = size.height
                            endInput.setText(String.format(Locale.US, "%.2f", durationMs / 1000.0))
                            timelineSeekBar.progress = 0
                            timelineTime.text = "00:00 / " + formatTime(durationMs)
                            exportButton.isEnabled = durationMs > 0L
                            splitButton.isEnabled = durationMs > 0L
                            status.text = "Video ready • " + String.format(Locale.US, "%.1f", durationMs / 1000.0) + " sec • " + videoWidth + "×" + videoHeight
                        }
                        if (playbackState == androidx.media3.common.Player.STATE_IDLE) {
                            status.text = "Video could not be decoded. Try an MP4 (H.264) video."
                        }
                    }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        status.text = "Preview error: " + (error.message ?: "Unsupported video format")
                        Toast.makeText(this@MainActivity, "Video preview failed. Try MP4 H.264.", Toast.LENGTH_LONG).show()
                    }
                })
            }
        }
    }

    override fun onPause() {
        videoPlayer?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        timelineHandler.removeCallbacks(timelineTicker)
        videoPlayer?.release()
        videoPlayer = null
        super.onDestroy()
    }

    private fun exportTrimmedVideo() {
        val uri = selectedVideo ?: return
        val startSeconds = startInput.text.toString().toDoubleOrNull()
        val endSeconds = endInput.text.toString().toDoubleOrNull()
        val totalSeconds = durationMs / 1000.0
        if (startSeconds == null || endSeconds == null || startSeconds < 0.0 ||
            endSeconds <= startSeconds || endSeconds > totalSeconds + 0.05) {
            Toast.makeText(this, "Enter a valid start and end time.", Toast.LENGTH_LONG).show()
            return
        }

        val outputDir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: cacheDir
        if (!outputDir.exists()) outputDir.mkdirs()
        val output = File(outputDir, "VideoCreator_" + System.currentTimeMillis() + ".mp4")
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs((startSeconds * 1000.0).toLong())
            .setEndPositionMs((endSeconds * 1000.0).toLong())
            .build()
        val mediaItem = MediaItem.Builder().setUri(uri).setClippingConfiguration(clipping).build()

        val selectedHeight = when (resolutionSpinner.selectedItemPosition) {
            1 -> 720
            2 -> 1080
            3 -> 2160
            else -> 0
        }
        val videoEffects = mutableListOf<androidx.media3.common.Effect>()
        if (selectedHeight > 0 && videoWidth > 0 && videoHeight > 0) {
            videoEffects.add(Presentation.createForHeight(selectedHeight))
        }
        if (subtitleCues.isNotEmpty()) {
            val clipStartMs = (startSeconds * 1000.0).toLong()
            val clipEndMs = (endSeconds * 1000.0).toLong()
            val clipCues = subtitleCues.mapNotNull { cue ->
                val from = maxOf(cue.startMs, clipStartMs)
                val to = minOf(cue.endMs, clipEndMs)
                if (to <= from) null else SrtCue(from - clipStartMs, to - clipStartMs, cue.text)
            }
            if (clipCues.isNotEmpty()) videoEffects.add(OverlayEffect(listOf(TimedSrtOverlay(clipCues))))
        }
        val editedItem = EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(::muteOriginalAudio.isInitialized && muteOriginalAudio.isChecked)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        exportButton.isEnabled = false
        status.text = "Exporting video… Keep the app open. Large or 4K exports may take time."
        transformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                    runOnUiThread {
                        exportedFile = output
                        status.text = "Export complete! Your video is ready to share."
                        exportButton.isEnabled = true
                        Toast.makeText(this@MainActivity, "Video exported successfully.", Toast.LENGTH_LONG).show()
                    }
                }
                override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                    runOnUiThread {
                        status.text = "Export failed: " + (exportException.message ?: "Unknown error")
                        exportButton.isEnabled = true
                    }
                }
            })
            .build()
        try {
            transformer?.start(editedItem, output.absolutePath)
        } catch (e: Exception) {
            status.text = "Could not start export: " + e.message
            exportButton.isEnabled = true
        }
    }


    private fun startSplitExport() {
        val uri = selectedVideo ?: return
        if (durationMs <= 0L) return
        splitCount = if (splitSpinner.selectedItemPosition == 1) 3 else 2
        splitDurationMs = durationMs / splitCount
        splitFiles.clear()
        val dir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: cacheDir
        if (!dir.exists()) dir.mkdirs()
        splitOutputDir = dir
        exportButton.isEnabled = false
        status.text = "Preparing $splitCount separate video parts…"
        exportSplitPart(0, uri)
    }

    private fun exportSplitPart(index: Int, uri: Uri) {
        val dir = splitOutputDir ?: cacheDir
        val startMs = index * splitDurationMs
        val endMs = if (index == splitCount - 1) durationMs else (index + 1) * splitDurationMs
        val output = File(dir, "VideoCreator_Part_${index + 1}_${System.currentTimeMillis()}.mp4")
        val clip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(startMs)
            .setEndPositionMs(endMs)
            .build()
        val item = MediaItem.Builder().setUri(uri).setClippingConfiguration(clip).build()
        val targetHeight = when (resolutionSpinner.selectedItemPosition) {
            1 -> 720
            2 -> 1080
            3 -> 2160
            else -> 0
        }
        val effects = mutableListOf<androidx.media3.common.Effect>()
        if (targetHeight > 0) effects.add(Presentation.createForHeight(targetHeight))
        if (subtitleCues.isNotEmpty()) {
            val clipCues = subtitleCues.mapNotNull { cue ->
                val from = maxOf(cue.startMs, startMs)
                val to = minOf(cue.endMs, endMs)
                if (to <= from) null else SrtCue(from - startMs, to - startMs, cue.text)
            }
            if (clipCues.isNotEmpty()) effects.add(OverlayEffect(listOf(TimedSrtOverlay(clipCues))))
        }
        val edited = EditedMediaItem.Builder(item)
            .setRemoveAudio(::muteOriginalAudio.isInitialized && muteOriginalAudio.isChecked)
            .setEffects(Effects(emptyList(), effects))
            .build()
        status.text = "Exporting part ${index + 1} of $splitCount…"
        transformer = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: ExportResult) {
                    runOnUiThread {
                        splitFiles.add(output)
                        if (index + 1 < splitCount) {
                            exportSplitPart(index + 1, uri)
                        } else {
                            exportedFile = splitFiles.lastOrNull()
                            status.text = "All $splitCount parts exported. Share Exported Video shares the last part."
                            exportButton.isEnabled = true
                            Toast.makeText(this@MainActivity, "$splitCount video parts exported.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                override fun onError(composition: androidx.media3.transformer.Composition, exportResult: ExportResult, exportException: ExportException) {
                    runOnUiThread {
                        status.text = "Split export failed on part ${index + 1}: " + (exportException.message ?: "Unknown error")
                        exportButton.isEnabled = true
                    }
                }
            })
            .build()
        try {
            transformer?.start(edited, output.absolutePath)
        } catch (e: Exception) {
            status.text = "Could not export part ${index + 1}: " + e.message
            exportButton.isEnabled = true
        }
    }

    private fun saveExportedVideoToGallery() {
        val latest = exportedFile
        val files = if (latest != null && lastShortExports.lastOrNull() == latest) lastShortExports else listOfNotNull(latest)
        if (files.isEmpty() || files.any { !it.exists() }) {
            Toast.makeText(this, "पहले वीडियो export करें।", Toast.LENGTH_SHORT).show()
            return
        }
        if (android.os.Build.VERSION.SDK_INT < 29) {
            Toast.makeText(this, "Gallery save के लिए Android 10 या नया version चाहिए।", Toast.LENGTH_LONG).show()
            return
        }
        Thread {
            var saved = 0
            try {
                val collection = android.provider.MediaStore.Video.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
                files.forEach { file ->
                    var insertedUri: Uri? = null
                    try {
                        val values = android.content.ContentValues().apply {
                            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, file.name)
                            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                            put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/TechMindAI")
                            put(android.provider.MediaStore.Video.Media.IS_PENDING, 1)
                        }
                        insertedUri = contentResolver.insert(collection, values) ?: throw Exception("Gallery entry नहीं बन पाई: ${file.name}")
                        contentResolver.openOutputStream(insertedUri!!)?.use { output ->
                            file.inputStream().use { input -> input.copyTo(output) }
                        } ?: throw Exception("Gallery output stream नहीं खुला: ${file.name}")
                        val ready = android.content.ContentValues().apply {
                            put(android.provider.MediaStore.Video.Media.IS_PENDING, 0)
                        }
                        contentResolver.update(insertedUri!!, ready, null, null)
                        saved++
                    } catch (e: Exception) {
                        insertedUri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) { } }
                        throw e
                    }
                }
                runOnUiThread {
                    Toast.makeText(this, "${saved} video(s) Gallery में save हुए: Movies/TechMindAI", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Gallery save: ${saved} saved; error: ${e.message ?: "Unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun shareExportedVideo() {
        val file = exportedFile
        if (file == null || !file.exists()) {
            Toast.makeText(this, "Export a trimmed video first.", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, packageName + ".provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Share trimmed video"))
    }

    companion object { private const val REQUEST_PICK_VIDEO = 1001; private const val REQUEST_CAPTURE_VIDEO = 1002; private const val REQUEST_PICK_SRT = 1003; private const val REQUEST_PICK_AUDIO = 1004; private const val REQUEST_PICK_IMAGE_TO_VIDEO = 1005 }
}
