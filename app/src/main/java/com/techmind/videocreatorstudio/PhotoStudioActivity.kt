package com.techmind.videocreatorstudio

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions

class PhotoStudioActivity : Activity() {
    private var original: Bitmap? = null
    private var savedFile: File? = null
    private lateinit var preview: ImageView
    private lateinit var brightness: SeekBar
    private lateinit var contrast: SeekBar
    private lateinit var saturation: SeekBar
    private lateinit var warmth: SeekBar
    private lateinit var tint: SeekBar
    private lateinit var status: TextView
    private lateinit var sizeChoice: Spinner
    private lateinit var filterChoice: Spinner

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 20)
            setBackgroundColor(android.graphics.Color.parseColor("#08090D"))
        }
        val scroll = ScrollView(this)
        val title = TextView(this).apply {
            text = "PHOTO STUDIO • RAINBOW EDIT"
            setTextColor(android.graphics.Color.parseColor("#F6F3FA"))
            textSize = 26f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 12)
        }
        preview = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 300)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(android.graphics.Color.parseColor("#171922"))
            contentDescription = "Photo preview"
        }
        val pick = Button(this).apply {
            text = "Choose Photo"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                }
                startActivityForResult(intent, PICK_PHOTO)
            }
        }
        status = TextView(this).apply {
            text = "Choose a photo to begin editing."
            textSize = 14f
            setPadding(0, 10, 0, 10)
        }
        brightness = addSlider(page, "Brightness", 0, 200, 100)
        contrast = addSlider(page, "Contrast", 0, 200, 100)
        saturation = addSlider(page, "Saturation", 0, 200, 100)
        warmth = addSlider(page, "Warmth", 0, 200, 100)
        tint = addSlider(page, "Tint", 0, 200, 100)
        val filterLabel = TextView(this).apply { text = "Photo filters"; textSize = 16f; setTextColor(android.graphics.Color.parseColor("#F6F3FA")); setPadding(0, 10, 0, 4) }
        filterChoice = Spinner(this).apply {
            adapter = ArrayAdapter(this@PhotoStudioActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Original", "Warm", "Cool", "Vintage", "Black & White"))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) { }
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { updatePreview() }
            }
        }
        val qualityLabel = TextView(this).apply { text = "Export size"; textSize = 16f; setTextColor(android.graphics.Color.parseColor("#F6F3FA")); setPadding(0, 10, 0, 4) }
        sizeChoice = Spinner(this).apply {
            adapter = ArrayAdapter(this@PhotoStudioActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Original size", "2K upscale", "4K upscale", "8K upscale"))
        }
        val apply = Button(this).apply {
            text = "Apply Adjustments"
            setOnClickListener { updatePreview() }
        }
        val removeBackground = Button(this).apply {
            text = "✦ Remove Person Background"
            setOnClickListener { removePersonBackground() }
        }
        val save = Button(this).apply {
            text = "Save Edited Photo"
            setOnClickListener { savePhoto() }
        }
        val share = Button(this).apply {
            text = "Share Saved Photo"
            setOnClickListener { sharePhoto() }
        }
        page.addView(title)
        page.addView(preview)
        page.addView(pick)
        page.addView(status)
        page.addView(TextView(this).apply { text = "Brightness"; textSize = 14f; setTextColor(android.graphics.Color.parseColor("#F6F3FA")) })
        page.addView(brightness)
        page.addView(TextView(this).apply { text = "Contrast"; textSize = 14f; setTextColor(android.graphics.Color.parseColor("#F6F3FA")) })
        page.addView(contrast)
        page.addView(TextView(this).apply { text = "Saturation"; textSize = 14f; setTextColor(android.graphics.Color.parseColor("#F6F3FA")) })
        page.addView(saturation)
        page.addView(TextView(this).apply { text = "Warmth"; textSize = 14f; setTextColor(android.graphics.Color.parseColor("#F6F3FA")) })
        page.addView(warmth)
        page.addView(TextView(this).apply { text = "Tint"; textSize = 14f; setTextColor(android.graphics.Color.parseColor("#F6F3FA")) })
        page.addView(tint)
        page.addView(filterLabel)
        page.addView(filterChoice)
        page.addView(removeBackground)
        page.addView(sizeChoice)
        page.addView(apply)
        page.addView(save)
        page.addView(share)
        scroll.addView(page)
        scroll.setBackgroundColor(android.graphics.Color.parseColor("#08090D"))
        setContentView(scroll)
    }

    private fun addSlider(parent: LinearLayout, label: String, min: Int, max: Int, initial: Int): SeekBar {
        return SeekBar(this).apply {
            this.max = max - min
            progress = initial - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser && original != null) updatePreview()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) { }
                override fun onStopTrackingTouch(seekBar: SeekBar?) { updatePreview() }
            })
        }
    }

    @Deprecated("Android document picker callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_PHOTO && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) { }
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    original = BitmapFactory.decodeStream(input)
                }
                savedFile = null
                updatePreview()
                val b = original
                status.text = if (b != null) "Photo loaded • ${b.width} × ${b.height}" else "Could not open this photo."
            } catch (e: Exception) {
                status.text = "Photo open failed: ${e.message}"
            }
        }
    }

    private fun colorFilter(): ColorMatrixColorFilter {
        val bright = brightness.progress - 100f
        val contrastValue = contrast.progress / 100f
        val saturationValue = saturation.progress / 100f
        val matrix = ColorMatrix().apply { setSaturation(saturationValue) }
        val c = ColorMatrix(floatArrayOf(
            contrastValue, 0f, 0f, 0f, bright,
            0f, contrastValue, 0f, 0f, bright,
            0f, 0f, contrastValue, 0f, bright,
            0f, 0f, 0f, 1f, 0f
        ))
        matrix.postConcat(c)
        val warm = (warmth.progress - 100f) * 0.28f
        val greenTint = (tint.progress - 100f) * 0.22f
        matrix.postConcat(ColorMatrix(floatArrayOf(
            1f, 0f, 0f, 0f, warm,
            0f, 1f, 0f, 0f, greenTint,
            0f, 0f, 1f, 0f, -warm,
            0f, 0f, 0f, 1f, 0f
        )))
        when (filterChoice.selectedItemPosition) {
            1 -> matrix.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, 18f,
                0f, 1f, 0f, 0f, 5f,
                0f, 0f, 1f, 0f, -12f,
                0f, 0f, 0f, 1f, 0f
            )))
            2 -> matrix.postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, -12f,
                0f, 1f, 0f, 0f, 4f,
                0f, 0f, 1f, 0f, 18f,
                0f, 0f, 0f, 1f, 0f
            )))
            3 -> {
                matrix.setSaturation(saturationValue * 0.72f)
                matrix.postConcat(ColorMatrix(floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            4 -> matrix.setSaturation(0f)
        }
        return ColorMatrixColorFilter(matrix)
    }

    private fun updatePreview() {
        val bitmap = original ?: return
        preview.setImageBitmap(bitmap)
        preview.colorFilter = colorFilter()
    }

    private fun savePhoto() {
        val source = original ?: run {
            Toast.makeText(this, "Choose a photo first.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val targetLongEdge = when (sizeChoice.selectedItemPosition) {
                1 -> 2560
                2 -> 3840
                3 -> 7680
                else -> maxOf(source.width, source.height)
            }
            val scale = if (sizeChoice.selectedItemPosition == 0) 1f else targetLongEdge.toFloat() / maxOf(source.width, source.height)
            val outW = (source.width * scale).roundToInt().coerceAtLeast(1)
            val outH = (source.height * scale).roundToInt().coerceAtLeast(1)
            val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = colorFilter() }
            canvas.drawBitmap(source, null, android.graphics.Rect(0, 0, outW, outH), paint)
            val dir = getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES) ?: cacheDir
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "PhotoStudio_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { output.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            savedFile = file
            status.text = "Saved • ${outW} × ${outH}. Upscale changes dimensions; it is not AI detail recovery."
            Toast.makeText(this, "Photo saved successfully.", Toast.LENGTH_LONG).show()
            output.recycle()
        } catch (e: OutOfMemoryError) {
            status.text = "Not enough phone memory for this export size. Try a smaller size."
        } catch (e: Exception) {
            status.text = "Save failed: ${e.message}"
        }
    }

    private fun removePersonBackground() {
        val source = original ?: run {
            Toast.makeText(this, "पहले फोटो चुनें।", Toast.LENGTH_SHORT).show()
            return
        }
        status.text = "AI person cutout चल रहा है…"
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        val segmenter = Segmentation.getClient(options)
        val input = InputImage.fromBitmap(source, 0)
        segmenter.process(input)
            .addOnSuccessListener { mask ->
                try {
                    val width = mask.width
                    val height = mask.height
                    val buffer = mask.buffer
                    buffer.rewind()
                    val pixels = IntArray(source.width * source.height)
                    source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
                    for (y in 0 until source.height) {
                        val my = (y.toLong() * height / source.height).toInt().coerceIn(0, height - 1)
                        for (x in 0 until source.width) {
                            val mx = (x.toLong() * width / source.width).toInt().coerceIn(0, width - 1)
                            val confidenceIndex = my * width + mx
                            val confidence = buffer.getFloat(confidenceIndex * 4).coerceIn(0f, 1f)
                            val index = y * source.width + x
                            val old = pixels[index]
                            val alpha = (confidence * 255f).toInt()
                            pixels[index] = (old and 0x00FFFFFF) or (alpha shl 24)
                        }
                    }
                    val cutout = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                    cutout.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
                    original = cutout
                    savedFile = null
                    updatePreview()
                    status.text = "Background removed from person. Save as PNG to preserve transparency."
                    Toast.makeText(this, "Person cutout ready.", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    status.text = "Cutout failed: " + (e.message ?: "Processing error")
                } finally {
                    segmenter.close()
                }
            }
            .addOnFailureListener { error ->
                segmenter.close()
                status.text = "AI cutout failed: " + (error.message ?: "Unknown error")
            }
    }

    private fun sharePhoto() {
        val file = savedFile
        if (file == null || !file.exists()) {
            Toast.makeText(this, "Save the edited photo first.", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, packageName + ".provider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Share edited photo"))
    }

    companion object { private const val PICK_PHOTO = 2001 }
}
