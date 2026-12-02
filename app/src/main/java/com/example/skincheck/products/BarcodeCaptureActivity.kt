package com.example.skincheck.products

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Size
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.example.skincheck.R
import com.example.skincheck.data.OpenBeautyFacts
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.oned.UPCEReader
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class BarcodeCaptureActivity : AppCompatActivity() {
    private val analyzer = Executors.newSingleThreadExecutor()
    private val delivered = AtomicBoolean()
    private var framePixels = ByteArray(0)

    private val reader = MultiFormatReader().apply {
        setHints(mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(
                BarcodeFormat.EAN_8, BarcodeFormat.EAN_13, BarcodeFormat.UPC_A,
                BarcodeFormat.UPC_E, BarcodeFormat.ITF, BarcodeFormat.CODE_128
            ),
            DecodeHintType.TRY_HARDER to true
        ))
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) startCamera() else finishWithMessage(R.string.scan_camera_permission)
    }
    private var imageAnalysis: ImageAnalysis? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_barcode_capture)
        val root = findViewById<View>(R.id.capture_root)
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }
        findViewById<MaterialToolbar>(R.id.capture_toolbar).setNavigationOnClickListener { finish() }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permission.launch(Manifest.permission.CAMERA)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCamera() {
        val cameraProvider = ProcessCameraProvider.getInstance(this)
        cameraProvider.addListener({
            if (isFinishing || isDestroyed) return@addListener
            try {
                val provider = cameraProvider.get()
                val previewView = findViewById<PreviewView>(R.id.capture_scanner)
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder().setResolutionStrategy(
                            ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                        ).build()
                    )
                    .setOutputImageRotationEnabled(true)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analyzer, ::decodeFrame)
                imageAnalysis = analysis

                val lens = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }
                val camera = provider.bindToLifecycle(this, lens, preview, analysis)
                val torch = findViewById<MaterialButton>(R.id.capture_torch)
                torch.isVisible = camera.cameraInfo.hasFlashUnit()
                camera.cameraInfo.torchState.observe(this) { state ->
                    torch.setText(if (state == TorchState.ON) R.string.scan_torch_off else R.string.scan_torch_on)
                }
                torch.setOnClickListener {
                    camera.cameraControl.enableTorch(camera.cameraInfo.torchState.value != TorchState.ON)
                }
            } catch (_: Exception) {
                finishWithMessage(R.string.scan_camera_unavailable)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun decodeFrame(image: ImageProxy) {
        try {
            if (delivered.get()) return
            val y = image.planes[0]
            val size = image.width * image.height
            if (framePixels.size != size) framePixels = ByteArray(size)
            val pixels = framePixels
            val buffer = y.buffer.duplicate()
            val offset = buffer.position()
            for (row in 0 until image.height) {
                buffer.position(offset + row * y.rowStride)
                buffer.get(pixels, row * image.width, image.width)
            }

            val source = PlanarYUVLuminanceSource(
                pixels, image.width, image.height, 0, 0, image.width, image.height, false
            )
            val result = decode(source) ?: decodeContrastedCenter(pixels, image.width, image.height) ?: return
            val text = if (result.barcodeFormat == BarcodeFormat.UPC_E) {
                UPCEReader.convertUPCEtoUPCA(result.text)
            } else {
                result.text
            }
            val code = OpenBeautyFacts.barcode(text) ?: return
            if (delivered.compareAndSet(false, true)) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_BARCODE, code))
                        finish()
                    }
                }
            }
        } finally {
            image.close()
        }
    }

    private fun decode(source: LuminanceSource): Result? = try {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
    } catch (_: ReaderException) {
        null
    } finally {
        reader.reset()
    }

    private fun decodeContrastedCenter(pixels: ByteArray, width: Int, height: Int): Result? {
        // Some cameras smooth the edges of narrow bars. Retry the area around the aiming
        // frame with a threshold based on its luminance range.
        val inset = height / 3
        val rows = height - 2 * inset
        val start = inset * width
        val end = start + rows * width
        var darkest = 255
        var brightest = 0
        for (index in start until end step 8) {
            val value = pixels[index].toInt() and 255
            darkest = minOf(darkest, value)
            brightest = maxOf(brightest, value)
        }
        if (brightest - darkest < 64) return null
        val threshold = (darkest + brightest) / 2
        val contrasted = ByteArray(rows * width) { index ->
            if ((pixels[start + index].toInt() and 255) < threshold) 0 else 255.toByte()
        }
        return decode(PlanarYUVLuminanceSource(contrasted, width, rows, 0, 0, width, rows, false))
    }

    private fun finishWithMessage(message: Int) {
        MaterialAlertDialogBuilder(this)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    override fun onDestroy() {
        imageAnalysis?.clearAnalyzer()
        analyzer.shutdown()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_BARCODE = "barcode"
    }
}
