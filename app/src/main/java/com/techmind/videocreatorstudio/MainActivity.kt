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
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import java.util.Locale

@OptIn(UnstableApi::class)
class MainActivity : Activity() {
    private var selectedVideo: Uri? = null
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
    private var splitCount = 2
    private var splitDurationMs = 0L
    private var splitOutputDir: File? = null
    private var durationMs = 0L
    private var videoWidth = 0
    private var videoHeight = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        topLine.addView(label("✦  TECHMIND STUDIO", 15f, 0xFFFF4FA3.toInt(), true), LinearLayout.LayoutParams(0, -2, 1f))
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
            listOf(Triple("▣", "Post template", "Templates") , Triple("⚡", "AutoCut", "Quick edits"), Triple("◉", "Retouch", "Portrait tools")),
            listOf(Triple("✧", "AI generator", "Create visuals"), Triple("▧", "Photo tools", "Edit images"), Triple("◎", "Shoot & record", "Capture video")),
            listOf(Triple("✦", "Auto enhance", "Improve clips"), Triple("CC", "Auto captions", "Subtitles"), Triple("✂", "AI clipper", "Short clips")),
            listOf(Triple("◈", "Remove background", "Photo cutout"), Triple("▧", "AI photo editor", "Creative edits"), Triple("☁", "Cloud space", "Your workspace"))
        )
        for (rowItems in toolRows) {
            val row = horizontalRow()
            rowItems.forEachIndexed { index, item ->
                val action: () -> Unit = when (item.second) {
                    "Photo tools", "Retouch", "AI photo editor", "Remove background" -> ({ startActivity(Intent(this, PhotoStudioActivity::class.java)) })
                    "AI generator" -> ({ openAiStudio() })
                    "Auto captions", "Auto enhance", "AI clipper", "AutoCut", "Post template", "Shoot & record", "Cloud space" -> ({ showComing(item.second) })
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
        workspace.addView(actionChip("Share exported video", 0xFF344563.toInt()) { shareExportedVideo() })
        body.addView(workspace); body.addView(gap(18))
        body.addView(label("Made for creators • TechMind Video Creator Studio", 11f, 0xFF9B9BAA.toInt()))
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
        clipTrackContainer.addView(label("Tap a clip to preview it. Combined multi-clip export is still being developed.", 9f, 0xFF9B9BAA.toInt()))
    }

    private fun openAiStudio() {
        val aiTools = arrayOf(
            "AI Script Writer", "Reel Caption & Hashtag Helper", "Video Idea Generator",
            "Storyboard & Shot List", "Thumbnail Design Guide", "Auto Caption Workflow",
            "Photo Enhancement", "Background Removal", "Image-to-Video",
            "AI Voice-over", "Noise Cleanup", "Music & Beat Ideas",
            "Long Video to Shorts", "Video Summary", "Translation & Dub"
        )
        android.app.AlertDialog.Builder(this)
            .setTitle("✦ AI CREATOR STUDIO")
            .setItems(aiTools) { _, index ->
                val title = aiTools[index]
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
                    12 -> "Automatic highlight detection and multi-clip assembly are not active yet."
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
        if (requestCode == REQUEST_PICK_VIDEO && resultCode == RESULT_OK) {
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
        val videoEffects = if (selectedHeight > 0 && videoWidth > 0 && videoHeight > 0) {
            listOf(Presentation.createForHeight(selectedHeight))
        } else {
            emptyList()
        }
        val editedItem = EditedMediaItem.Builder(mediaItem)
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
        val effects = if (targetHeight > 0) listOf(Presentation.createForHeight(targetHeight)) else emptyList()
        val edited = EditedMediaItem.Builder(item).setEffects(Effects(emptyList(), effects)).build()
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

    companion object { private const val REQUEST_PICK_VIDEO = 1001 }
}
