package app.gov.uidai.capture.usecase

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import android.util.Size
import app.gov.uidai.capture.R
import app.gov.uidai.capture.domain.config.BrightnessConfig
import app.gov.uidai.capture.domain.config.GlareConfig
import app.gov.uidai.capture.domain.method.blur.LaplacianBlurMethod
import app.gov.uidai.capture.domain.model.CameraFrame
import app.gov.uidai.capture.domain.model.ImageDataProvider
import app.gov.uidai.capture.domain.model.ImageProcessingMethod
import app.gov.uidai.capture.domain.model.ProcessingResult
import app.gov.uidai.capture.domain.model.ProcessingStage
import app.gov.uidai.capture.domain.model.SegmentedFrame
import app.gov.uidai.capture.pref.PreferenceStore
import app.gov.uidai.capture.ui.camera.model.Error
import app.gov.uidai.capture.usecase.factory.BlurCheckFactory
import app.gov.uidai.capture.usecase.factory.FingerCheckFactory
import app.gov.uidai.capture.usecase.factory.SegmentationFactory
import app.gov.uidai.capture.usecase.single.FingerYoloAnalyzer
import app.gov.uidai.capture.utils.extension.rotate
import app.gov.uidai.capture.utils.extension.toBitmap
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import app.gov.uidai.capture.utils.extension.crop
import app.gov.uidai.capture.utils.extension.rotate
import app.gov.uidai.capture.utils.extension.toBitmap
import kotlinx.coroutines.launch

class AutoCaptureImageProcessor @AssistedInject constructor(
    segmentationFactory: SegmentationFactory,
    fingerCheckFactory: FingerCheckFactory,
    blurCheckFactory: BlurCheckFactory,
    brightnessConfig: BrightnessConfig,
    glareConfig: GlareConfig,
    settingsManager: PreferenceStore,
    yoloAnalyzer: FingerYoloAnalyzer,
    @Assisted coroutineScope: CoroutineScope,
    @Assisted provider: Provider,
    @Assisted controller: Controller,
    @Assisted listener: Listener
) : ImageProcessor(
    preferenceStore = settingsManager,
    segmentationFactory = segmentationFactory,
    fingerCheckFactory = fingerCheckFactory,
    blurCheckFactory = blurCheckFactory,
    brightnessConfig = brightnessConfig,
    glareConfig = glareConfig,
    coroutineScope = coroutineScope,
    provider = provider,
    controller = controller,
    listener = listener
) {
    @AssistedFactory
    interface Factory {
        fun create(
            coroutineScope: CoroutineScope,
            provider: Provider,
            controller: Controller,
            listener: Listener
        ): AutoCaptureImageProcessor
    }

    companion object {
        private val TAG = AutoCaptureImageProcessor::class.simpleName
    }

    init {
        fingerYoloAnalyzer = yoloAnalyzer
    }

    private val blurExecutor = Executors.newFixedThreadPool(4) { r ->
        Thread(r, "BlurCheckThread")
    }

    private val stage2LaplacianCheck by lazy {
        LaplacianBlurMethod(minVariance = 300f)
    }

    private val stage2DensenetCheck by lazy {
        blurCheckFactory.createWithDebugCallback { bitmap, callId, label ->
            coroutineScope.launch {
                try {
                    val uri = saveBitmap(bitmap, "S2_DN_Call${callId}_$label")
                    Log.i(TAG, "STAGE2_DEBUG [DenseNet call=$callId] INTERNAL_CROP $label saved=$uri")
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to save Stage2 debug crop", e)
                }
            }
        }
    }

    private val stage2BlurChecks: List<ImageProcessingMethod<Unit>> by lazy {
        listOf(
            stage2DensenetCheck
//        ,stage2LaplacianCheck
        )
    }

    /**
     * Bundles one candidate's results across every check in
     * [stage2BlurChecks], in the same order. [allPassed] is the ONLY
     * pass/fail decision made about blur in Stage 2 -- no separate
     * threshold comparison happens anywhere else.
     */
    private data class Stage2BlurResult(val results: List<ProcessingResult<Unit>>) {
        val allPassed: Boolean get() = results.all { it.passed }

        // Reporting/ranking confidence -- see stage2BlurChecks doc above
        // for the "index 0 is primary" convention.
        val primaryConfidence: Float get() = results.firstOrNull()?.confidence ?: 0f
    }

    /** One line per configured check, e.g. "DensenetBlurMethod=0.94(passed=true), LaplacianBlurMethod=310.2(passed=true)" -- for logging only. */
    private fun Stage2BlurResult.describe(): String =
        stage2BlurChecks.indices.joinToString(", ") { i ->
            "${stage2BlurChecks[i]::class.simpleName}=${results[i].confidence}(passed=${results[i].passed})"
        }

    override val DELAY_IN_ACCUMULATION_OF_FRAMES: Long
        get() {
            val override = preferenceStore.get(ProcessingSettings.ACCUMULATION_DELAY_OVERRIDE_MS)
            return if (override >= 0) override.toLong() else strategyConfig.accumulationDelayMs
        }

    override val isReadyForAccumulation: Boolean
        get() = isStage1Passed.get() && provider.isFocusLockedForCapture

    private val isSegmentationEnabled = false
    private val flagSaveBitmap = true
    @SuppressLint("DefaultLocale")
    override suspend fun processStage2(candidateBatch: List<CameraFrame>) {
        val processingId = candidateBatch.first().processingId
        val stage2Start = SystemClock.uptimeMillis()
        Log.d(TAG, "Processing Stage 2 for batch #$processingId")

        try {
            listener.onStage2ProcessingStageUpdate(ProcessingStage.BLUR)

            val blurOnCrop = preferenceStore.get(ProcessingSettings.CROPPED_INPUT_TO_BLUR_MODEL)

            val imageDataProviders = candidateBatch.map { frame ->
                val (byteArray, byteArraySize) = frame.getByteArray(
                    requiresCropping = blurOnCrop,
                    cutoutRect = provider.getCutoutRectInImageCoordinates(
                        Size(frame.width, frame.height),
                        frame.rotationDegrees
                    )
                )

                ImageDataProvider(
                    byteArray,
                    byteArraySize.width,
                    byteArraySize.height,
                    frame.rotationDegrees
                )
            }

            val blurResults = withContext(blurExecutor.asCoroutineDispatcher()) {
                imageDataProviders.map { dataProvider ->
                    async {
                        Stage2BlurResult(
                            stage2BlurChecks.map { check ->
                                check.run(dataProvider)
                            }
                        )
                    }
                }.awaitAll()
            }

            imageDataProviders.forEachIndexed { i, dataProvider ->
                val conf = blurResults[i].primaryConfidence
                Log.i(TAG, "STAGE2_DEBUG [$i] RANK_INPUT confidence=$conf passed=${blurResults[i].allPassed}")
                saveBitmap(dataProvider.getAsUprightBitmap(), "S2_${i}_1_RankInput_conf${conf}")
            }

            if (preferenceStore.get(ProcessingSettings.SAVE_BLUR_INPUT)) {
                imageDataProviders.forEachIndexed { i, dataProvider ->
                    val conf = blurResults[i].primaryConfidence
                    val confFormatted = String.format("%.2f", conf).removePrefix("0")
                    saveBitmap(dataProvider.getAsUprightBitmap(), "BlurInput($confFormatted)")
                }
            }

            if (blurResults.none { it.allPassed }) {
                imageDataProviders.forEach { it.clearCache() }
                Log.w(
                    TAG,
                    "STAGE2_REJECT -- Blur failed. Per-candidate: " +
                            blurResults.mapIndexed { i, r ->
                                "candidate$i=[${r.describe()}]"
                            }.joinToString(" | ")
                )
                listener.onStage2Result(passed = false, errors = listOf(Error.Blur))
                return
            }

            val winnerIndex = blurResults.indices
                .filter { blurResults[it].allPassed }
                .maxBy { blurResults[it].primaryConfidence }
            val bestFrame = candidateBatch[winnerIndex]
            val winnerBlurScore = blurResults[winnerIndex].primaryConfidence
            Log.i(TAG, "STAGE2_DEBUG WINNER=candidate $winnerIndex of ${blurResults.size} conf=$winnerBlurScore")

            val cutoutRect = provider.getCutoutRectInImageCoordinates(
                Size(bestFrame.width, bestFrame.height),
                bestFrame.rotationDegrees
            )

            // The winner's crop was already converted during ranking, so reuse it.
            // Its bitmap becomes the delivered image, so it must never be clearCache()'d.
            val winnerProvider = if (blurOnCrop) {
                imageDataProviders[winnerIndex]
            } else {
                val (croppedByteArray, croppedSize) = bestFrame.getByteArray(
                    requiresCropping = true,
                    cutoutRect = cutoutRect
                )
                ImageDataProvider(croppedByteArray, croppedSize.width, croppedSize.height, bestFrame.rotationDegrees)
            }
            imageDataProviders.forEachIndexed { i, p ->
                if (!(blurOnCrop && i == winnerIndex)) p.clearCache()
            }
            val croppedBitmap = winnerProvider.getAsUprightBitmap()

            // ----------------------------------------------------------------------
            // SEGMENTATION (skipped when isSegmentationEnabled is false)
            // ----------------------------------------------------------------------

            val segmentedFrame = if (isSegmentationEnabled) {
                listener.onStage2ProcessingStageUpdate(ProcessingStage.SEGMENTATION)

                val (segCroppedByteArray, segCroppedByteArraySize) =
                    bestFrame.getByteArray(
                        requiresCropping = preferenceStore.get(
                            ProcessingSettings.CROPPED_INPUT_TO_SEGMENTATION_MODEL
                        ),
                        cutoutRect = cutoutRect
                    )

                val segmentationProvider = ImageDataProvider(
                    segCroppedByteArray,
                    segCroppedByteArraySize.width,
                    segCroppedByteArraySize.height,
                    bestFrame.rotationDegrees
                )

                Log.i(TAG, "STAGE2_DEBUG [$winnerIndex] SEG_INPUT")
                saveBitmap(segmentationProvider.getAsUprightBitmap(), "S2_${winnerIndex}_2_SegInput")

                val segmentationResult = segmentationCheck.run(segmentationProvider)

                if (preferenceStore.get(ProcessingSettings.SAVE_SEGMENTATION_INPUT)) {
                    saveBitmap(segmentationProvider.getAsUprightBitmap(), "SegInput")
                }

                Log.d(TAG, "Segmentation Result: $segmentationResult")

                when (segmentationResult) {
                    is ProcessingResult.Failed -> {
                        segmentationProvider.clearCache()
                        listener.onStage2Result(
                            passed = false,
                            errors = listOf(segmentationResult.cause as Error)
                        )
                        return
                    }

                    is ProcessingResult.Passed -> {
                        // Crop the ORIGINAL bitmap using the segmentation bounding box.
                        val finalBitmap = segmentationProvider
                            .getAsUprightBitmap()
                            .crop(segmentationResult.data.box)

                        segmentationProvider.clearCache()

                        if (preferenceStore.get(ProcessingSettings.SAVE_FINAL_OUTPUT)) {
                            saveBitmap(finalBitmap, "FinalOutput")
                            segmentationResult.data.mask?.let {
                                saveBitmap(it, "FinalOutputMask")
                            }
                        }

                        Log.i(TAG, "STAGE2_DEBUG [$winnerIndex] SEG_OUTPUT")
                        saveBitmap(finalBitmap, "S2_${winnerIndex}_3_SegOutput")

                        SegmentedFrame(
                            processingId = processingId,
                            finalBitmap = finalBitmap,
                            croppedBitmap = croppedBitmap,
                            timestamp = bestFrame.timestamp,
                            finalMask = segmentationResult.data.mask
                        )
                    }
                }
            } else {
                Log.i(TAG, "STAGE2_DEBUG [$winnerIndex] segmentation skipped, using cutout crop")
                SegmentedFrame(
                    processingId = processingId,
                    finalBitmap = croppedBitmap,
                    croppedBitmap = croppedBitmap,
                    timestamp = bestFrame.timestamp
                )
            }

            Log.i(TAG, "STAGE2_DEBUG [$winnerIndex] SEGMENTED_FRAME finalBitmap=${segmentedFrame.finalBitmap.width}x${segmentedFrame.finalBitmap.height}")
            saveBitmap(segmentedFrame.finalBitmap, "S2_${winnerIndex}_SF_finalBitmap")

            // ----------------------------------------------------------------------
            // BRIGHTNESS / GLARE on the delivered crop
            // ----------------------------------------------------------------------

            val (finalBrightnessResult, finalGlareResult) = coroutineScope {
                val brightnessDeferred = async {
                    stage1Methods[BRIGHTNESS_CHECK]!!.run(winnerProvider)
                }
                val glareDeferred = async {
                    stage1Methods[GLARE_CHECK]!!.run(winnerProvider)
                }
                brightnessDeferred.await() to glareDeferred.await()
            }

            addToFinalBuffer(
                segmentedFrame.copy(
                    blurScore = winnerBlurScore,
                    brightnessScore = finalBrightnessResult.confidence,
                    glareScore = finalGlareResult.confidence
                )
            )

            stopCaptureTimer()
            Log.i(TAG, "STAGE2_TIME total=${SystemClock.uptimeMillis() - stage2Start}ms")

            listener.onStage2Result(passed = true, listOf())

        } catch (e: Exception) {
            Log.e(TAG, "Error in Stage 2 processing", e)
            listener.onStage2Result(passed = false, listOf(Error.SomethingWentWrong))
        }
    }

    private fun drawScoreOverlay(
        source: Bitmap,
        blur: Float,
        brightness: Float,
        glare: Float
    ): Bitmap {
        val overlay = source.copy(source.config ?: Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(overlay)
        val paint = Paint().apply {
            color = Color.YELLOW
            textSize = overlay.width * 0.045f
            isAntiAlias = true
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
        }
        val lineHeight = paint.textSize * 1.3f
        var y = lineHeight
        canvas.drawText(
            "Strategy: ${preferenceStore.get(ProcessingSettings.CAPTURE_STRATEGY)}",
            20f,
            y,
            paint
        )
        y += lineHeight
        canvas.drawText(String.format("Blur: %.3f", blur), 20f, y, paint)
        y += lineHeight
        canvas.drawText(String.format("Brightness: %.3f", brightness), 20f, y, paint)
        y += lineHeight
        canvas.drawText(String.format("Glare: %.3f", glare), 20f, y, paint)
        return overlay
    }

    override fun unlockAccumulator() {
        // DO Nothing
    }

    override fun close() {
        super.close()
        blurExecutor.shutdown()
        Log.i(TAG, "close()")
    }

    suspend fun saveBitmap(bitmap: Bitmap, name: String) {
        if (flagSaveBitmap) {
            controller.saveBitmap(bitmap, name)
        }
    }
}