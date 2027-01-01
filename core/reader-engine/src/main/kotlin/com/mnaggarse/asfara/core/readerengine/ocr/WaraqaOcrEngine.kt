package com.mnaggarse.asfara.core.readerengine.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * On-device offline Arabic OCR engine backed by the bundled Waraqa v1 INT8 ONNX line reader
 * (`assets/ocr/v1-int8.onnx`). The ONNX session is initialized lazily on first recognition call
 * so app startup and normal PDF reading pay zero memory or CPU cost.
 */
class WaraqaOcrEngine(
    private val context: Context,
) : ScannedTextRecognizer {

    private val mutex = Mutex()
    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var decoder: WaraqaCtcDecoder? = null
    private var lineHeight: Int = WaraqaLinePreprocessor.DEFAULT_LINE_HEIGHT
    private var maxWidth: Int = WaraqaLinePreprocessor.DEFAULT_MAX_WIDTH

    override suspend fun recognizeLines(lineBitmaps: List<Bitmap>): List<String> {
        if (lineBitmaps.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            currentCoroutineContext().ensureActive()
            val inputs = lineBitmaps.map { bmp ->
                currentCoroutineContext().ensureActive()
                val w = bmp.width
                val h = bmp.height
                if (w < 2 || h < 2 || bmp.isRecycled) {
                    null
                } else {
                    val pixels = IntArray(w * h)
                    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                    pixels to (w to h)
                }
            }

            mutex.withLock {
                ensureInitializedLocked()
                val activeEnv = env ?: return@withLock List(lineBitmaps.size) { "" }
                val activeSession = session ?: return@withLock List(lineBitmaps.size) { "" }
                val activeDecoder = decoder ?: return@withLock List(lineBitmaps.size) { "" }

                val preprocessed = inputs.map { entry ->
                    if (entry == null) {
                        null
                    } else {
                        val (pixels, dims) = entry
                        WaraqaLinePreprocessor.preprocessArgb(
                            argb = pixels,
                            width = dims.first,
                            height = dims.second,
                            lineHeight = lineHeight,
                            maxWidth = maxWidth,
                        )
                    }
                }

                val results = MutableList(preprocessed.size) { "" }
                val validIndices = preprocessed.indices.filter { preprocessed[it] != null }
                if (validIndices.isEmpty()) return@withLock results

                // Sort by width so similarly sized lines batch together with minimal right-padding.
                val sortedIndices = validIndices.sortedBy { preprocessed[it]!!.width }
                var start = 0
                while (start < sortedIndices.size) {
                    currentCoroutineContext().ensureActive()
                    var end = start + 1
                    while (end < sortedIndices.size) {
                        val count = end - start + 1
                        val paddedW = WaraqaLinePreprocessor.roundUpToMultiple(
                            preprocessed[sortedIndices[end]]!!.width + WaraqaLinePreprocessor.PAD_RIGHT,
                            4,
                        )
                        if (count > MAX_BATCH_SIZE || count * paddedW > BATCH_PIXELS) break
                        end++
                    }
                    val batchIndices = sortedIndices.subList(start, end)
                    val batchSize = batchIndices.size
                    val batchW = WaraqaLinePreprocessor.roundUpToMultiple(
                        batchIndices.maxOf { preprocessed[it]!!.width } + WaraqaLinePreprocessor.PAD_RIGHT,
                        4,
                    )
                    val imgBuf = FloatBuffer.allocate(batchSize * lineHeight * batchW)
                    val widthBuf = LongBuffer.allocate(batchSize)
                    batchIndices.forEachIndexed { row, origIdx ->
                        val line = preprocessed[origIdx]!!
                        val rowOffset = row * lineHeight * batchW
                        for (y in 0 until lineHeight) {
                            val srcOff = y * line.width
                            val dstOff = rowOffset + y * batchW
                            System.arraycopy(line.data, srcOff, imgBuf.array(), dstOff, line.width)
                        }
                        widthBuf.put(row, line.width.toLong())
                    }
                    imgBuf.rewind()
                    widthBuf.rewind()

                    OnnxTensor.createTensor(
                        activeEnv,
                        imgBuf,
                        longArrayOf(batchSize.toLong(), 1L, lineHeight.toLong(), batchW.toLong()),
                    ).use { imageTensor ->
                        OnnxTensor.createTensor(
                            activeEnv,
                            widthBuf,
                            longArrayOf(batchSize.toLong()),
                        ).use { widthsTensor ->
                            activeSession.run(
                                mapOf("image" to imageTensor, "widths" to widthsTensor),
                            ).use { output ->
                                @Suppress("UNCHECKED_CAST")
                                val logprobs = output[0].value as Array<Array<FloatArray>>
                                val lengths = output[1].value as LongArray
                                batchIndices.forEachIndexed { row, origIdx ->
                                    val validLen = lengths[row].toInt()
                                    results[origIdx] = activeDecoder.decode(logprobs[row], validLen)
                                }
                            }
                        }
                    }
                    start = end
                }
                results
            }
        }
    }

    private fun ensureInitializedLocked() {
        if (session != null && decoder != null) return
        val modelFile = materializeBundledModel()
        val ortEnv = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        }
        val ortSession = ortEnv.createSession(modelFile.absolutePath, opts)
        opts.close()

        val meta = ortSession.metadata.customMetadata
        val alphabetJson = requireNotNull(meta["alphabet"]) {
            "Bundled Waraqa ONNX model is missing 'alphabet' metadata."
        }
        val alphabet = Json.decodeFromString<List<String>>(alphabetJson)
        lineHeight = meta["line_height"]?.toIntOrNull() ?: WaraqaLinePreprocessor.DEFAULT_LINE_HEIGHT
        maxWidth = meta["max_width"]?.toIntOrNull() ?: WaraqaLinePreprocessor.DEFAULT_MAX_WIDTH
        env = ortEnv
        session = ortSession
        decoder = WaraqaCtcDecoder(alphabet)
    }

    private fun materializeBundledModel(): File {
        val dir = File(context.noBackupFilesDir, "ocr").apply { mkdirs() }
        val target = File(dir, MODEL_FILENAME)
        val versionMarker = File(dir, "$MODEL_FILENAME.ver")
        val assetLen = runCatching {
            context.assets.openFd(MODEL_ASSET_PATH).use { it.length }
        }.getOrDefault(-1L)
        val markerMatches = versionMarker.exists() && versionMarker.readText() == MODEL_ASSET_VERSION
        val lengthMatches = assetLen <= 0L || (target.exists() && target.length() == assetLen)
        if (!target.exists() || !markerMatches || !lengthMatches) {
            val tmp = File(dir, "$MODEL_FILENAME.tmp")
            context.assets.open(MODEL_ASSET_PATH).use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "Failed to stage bundled Waraqa model file." }
            versionMarker.writeText(MODEL_ASSET_VERSION)
        }
        return target
    }

    fun release() {
        runCatching { session?.close() }
        session = null
        decoder = null
    }

    private companion object {
        const val MODEL_FILENAME = "v1-int8.onnx"
        const val MODEL_ASSET_PATH = "ocr/$MODEL_FILENAME"
        const val MODEL_ASSET_VERSION = "v1-int8-37acb628"
        const val BATCH_PIXELS = 64 * 1024
        const val MAX_BATCH_SIZE = 32
    }
}
