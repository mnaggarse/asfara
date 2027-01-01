package com.mnaggarse.asfara.core.readerengine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.LruCache
import com.mnaggarse.asfara.core.model.AnnotCreateRequest
import com.mnaggarse.asfara.core.model.AnnotUpdateRequest
import com.mnaggarse.asfara.core.model.AnnotationType
import com.mnaggarse.asfara.core.model.DetectedWordBox
import com.mnaggarse.asfara.core.model.EraseMaskStroke
import com.mnaggarse.asfara.core.model.NormalizedPoint
import com.mnaggarse.asfara.core.model.NormalizedRect
import com.mnaggarse.asfara.core.model.PageDimensions
import com.mnaggarse.asfara.core.model.PdfAnnotation
import com.mnaggarse.asfara.core.model.PdfDocumentMeta
import com.mnaggarse.asfara.core.model.PdfOutlineItem
import com.mnaggarse.asfara.core.model.ReaderThemeConfig
import com.mnaggarse.asfara.core.model.ReflowParagraph
import com.mnaggarse.asfara.core.model.SaveResult
import com.mnaggarse.asfara.core.model.SearchHit
import com.mnaggarse.asfara.core.model.TextAlignment
import com.mnaggarse.asfara.core.model.TextHitbox
import com.mnaggarse.asfara.core.readerengine.ipc.EraPdfProcess
import com.mnaggarse.asfara.core.readerengine.ipc.StProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ShortBuffer
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Thread-safe session wrapping a single open PDF inside an isolated `erapdf` child process.
 * Reads directly from a seekable SAF file descriptor for instant opening, and materializes a
 * private working copy lazily before the first annotation edit or save.
 * Passwords remain strictly in memory for the session lifetime and are cleared on [close].
 */
class PdfDocumentSession internal constructor(
    private val context: Context,
    val sourceUri: Uri,
    private var workingFile: File?,
    private var passwordChars: CharArray?,
) : Closeable {

    private val mutex = Mutex()
    private var proc: EraPdfProcess? = null
    private var pageCountInternal: Int = 0
    private val dimsCache = HashMap<Int, PageDimensions>()
    private val smartCropCache = HashMap<Int, NormalizedRect>()
    private val textCache = LruCache<Int, List<TextHitbox>>(32)
    private val visualTextCache = LruCache<Int, List<DetectedWordBox>>(32)
    private val textBoxDetector: TextBoxDetector = ScannedTextBoxDetector()
    private var activeTheme: ReaderThemeConfig = ReaderThemeConfig()
    private var loadedPages = HashSet<Int>()
    private var reusableRgb565Shorts = ShortArray(0)

    val pageCount: Int get() = pageCountInternal

    internal suspend fun openInitial(): OpenError? = mutex.withLock {
        withContext(Dispatchers.IO) {
            startAndOpenInternal()
        }
    }

    private fun startAndOpenInternal(): OpenError? {
        runCatching { proc?.close() }
        loadedPages.clear()
        val p = EraPdfProcess(context)
        return try {
            p.start()
            // Send theme config before opening document so MuPDF context initializes cleanly.
            sendThemeConfigLocked(p, activeTheme)

            val wf = workingFile
            val pfd = if (wf != null && wf.exists()) {
                ParcelFileDescriptor.open(wf, ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(sourceUri, "r")
            } ?: run {
                p.close()
                return OpenError.Failed("Unable to open PDF descriptor")
            }
            val pwd = passwordChars?.let { String(it) }.orEmpty()
            val res = pfd.use { p.openWithFd(it, pwd) }

            when (res.result) {
                StProtocol.RES_OK -> {
                    val count = (res.items.firstOrNull() as? StProtocol.DataItem.IntItem)?.value ?: 0
                    if (count <= 0) {
                        p.close()
                        OpenError.Failed("Document has 0 pages")
                    } else {
                        pageCountInternal = count
                        proc = p
                        // Register bundled IBM Plex Sans Arabic font for FreeText /AP generation.
                        EraPdfProcess.ensureAnnotationFontFile(context)?.let { font ->
                            runCatching {
                                p.sendCommand(
                                    StProtocol.CMD_REQ_PDF_SET_ANNOT_FONT,
                                    listOf(StProtocol.DataItem.cString(font.absolutePath)),
                                )
                            }
                        }
                        null
                    }
                }
                StProtocol.RES_MUPDF_PWD_NEED -> {
                    p.close()
                    OpenError.NeedsPassword
                }
                StProtocol.RES_MUPDF_PWD_WRONG -> {
                    p.close()
                    OpenError.WrongPassword
                }
                else -> {
                    p.close()
                    val msg = res.items.firstOrNull()?.asCString().orEmpty().ifBlank { "Open failed (${res.result})" }
                    OpenError.Failed(msg)
                }
            }
        } catch (t: Throwable) {
            runCatching { p.close() }
            OpenError.Failed(t.message ?: "Engine error")
        }
    }

    private fun ensureProcess(): EraPdfProcess {
        val current = proc
        if (current != null && current.isAlive) return current
        val err = startAndOpenInternal()
        if (err != null) throw IllegalStateException("Failed to restart erapdf: $err")
        return proc ?: throw IllegalStateException("erapdf unavailable")
    }

    private fun sendThemeConfigLocked(p: EraPdfProcess, theme: ReaderThemeConfig) {
        val twilight = if (theme.colorMode.twilightEnabled) "1" else "0"
        val invert = if (theme.invertImages) "1" else "0"
        val fg = (theme.effectiveFontRgb and 0xFFFFFF).toString()
        val bg = (theme.effectiveBgRgb and 0xFFFFFF).toString()
        runCatching {
            p.sendCommand(
                StProtocol.CMD_REQ_SET_CONFIG,
                listOf(
                    StProtocol.DataItem.IntItem(StProtocol.CONFIG_MUPDF_TWILIGHT_MODE),
                    StProtocol.DataItem.cString(twilight),
                    StProtocol.DataItem.IntItem(StProtocol.CONFIG_CRE_FONT_COLOR),
                    StProtocol.DataItem.cString(fg),
                    StProtocol.DataItem.IntItem(StProtocol.CONFIG_CRE_BACKGROUND_COLOR),
                    StProtocol.DataItem.cString(bg),
                    StProtocol.DataItem.IntItem(StProtocol.CONFIG_MUPDF_INVERT_IMAGES),
                    StProtocol.DataItem.cString(invert),
                ),
            )
        }
    }

    suspend fun setThemeConfig(theme: ReaderThemeConfig) = mutex.withLock {
        withContext(Dispatchers.IO) {
            activeTheme = theme
            val p = ensureProcess()
            sendThemeConfigLocked(p, theme)
        }
    }

    suspend fun getMetadata(): PdfDocumentMeta = mutex.withLock {
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val res = p.sendCommand(StProtocol.CMD_REQ_PDF_META)
            if (res.result != StProtocol.RES_OK) return@withContext PdfDocumentMeta(pageCount = pageCountInternal)
            PdfDocumentMeta(
                title = res.items.getOrNull(0)?.asCString().orEmpty(),
                author = res.items.getOrNull(1)?.asCString().orEmpty(),
                subject = res.items.getOrNull(2)?.asCString().orEmpty(),
                pageCount = pageCountInternal,
            )
        }
    }

    suspend fun getPageDimensions(pageIndex: Int): PageDimensions = mutex.withLock {
        dimsCache[pageIndex]?.let { return@withLock it }
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val res = p.sendCommand(
                StProtocol.CMD_REQ_PAGE_INFO,
                listOf(StProtocol.DataItem.IntItem(pageIndex)),
            )
            val dims = if (res.result == StProtocol.RES_OK && res.items.isNotEmpty()) {
                val arr = res.items[0].asFloatArray()
                if (arr.size >= 2 && arr[0] > 0f && arr[1] > 0f) {
                    PageDimensions(arr[0], arr[1])
                } else {
                    PageDimensions(595f, 842f)
                }
            } else {
                PageDimensions(595f, 842f)
            }
            dimsCache[pageIndex] = dims
            dims
        }
    }

    /**
     * Ensures a private writable working copy exists before mutating or saving annotations.
     * Returns true when the session is backed by a local working file.
     */
    suspend fun prepareForEditing(): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            ensureWorkingCopyLocked() != null
        }
    }

    private fun ensureWorkingCopyLocked(): File? {
        val existing = workingFile
        if (existing != null && existing.exists() && existing.length() > 0L) {
            return existing
        }
        val sessionsDir = File(context.cacheDir, "sessions").apply { mkdirs() }
        val digest = MessageDigest.getInstance("SHA-256").digest(sourceUri.toString().toByteArray())
        val shortHash = digest.take(12).joinToString("") { "%02x".format(it) }
        val copied = File(sessionsDir, "work_${shortHash}_${System.nanoTime()}.pdf")
        return try {
            val input = context.contentResolver.openInputStream(sourceUri) ?: return null
            input.use { stream ->
                FileOutputStream(copied).use { out -> stream.copyTo(out, bufferSize = 64 * 1024) }
            }
            if (!copied.exists() || copied.length() == 0L) {
                copied.delete()
                return null
            }
            val previous = workingFile
            workingFile = copied
            val reopenErr = startAndOpenInternal()
            if (reopenErr != null) {
                workingFile = previous
                runCatching { copied.delete() }
                null
            } else {
                copied
            }
        } catch (_: Throwable) {
            runCatching { copied.delete() }
            null
        }
    }

    suspend fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        cropRect: NormalizedRect = NormalizedRect(0f, 0f, 1f, 1f),
        preview: Boolean = false,
        useRgb565: Boolean = false,
    ): Bitmap? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val dims = dimsCache[pageIndex] ?: run {
                val info = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE_INFO,
                    listOf(StProtocol.DataItem.IntItem(pageIndex)),
                )
                val arr = info.items.firstOrNull()?.asFloatArray()
                val d = if (arr != null && arr.size >= 2 && arr[0] > 0f && arr[1] > 0f) {
                    PageDimensions(arr[0], arr[1])
                } else {
                    PageDimensions(595f, 842f)
                }
                dimsCache[pageIndex] = d
                d
            }

            if (pageIndex !in loadedPages) {
                val loadRes = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE,
                    listOf(
                        StProtocol.DataItem.IntItem(pageIndex),
                        StProtocol.DataItem.IntItem(if (preview) 1 else 0),
                    ),
                )
                if (loadRes.result != StProtocol.RES_OK) return@withContext null
                loadedPages.add(pageIndex)
                evictDistantPagesLocked(p, pageIndex)
            }

            val sliceL = cropRect.left.coerceIn(0f, 0.45f)
            val sliceT = cropRect.top.coerceIn(0f, 0.45f)
            val sliceR = cropRect.right.coerceIn(sliceL + 0.15f, 1f)
            val sliceB = cropRect.bottom.coerceIn(sliceT + 0.15f, 1f)
            val sliceW = sliceR - sliceL
            val sliceH = sliceB - sliceT

            val croppedRatio = (dims.heightPt * sliceH) / (dims.widthPt * sliceW)
            val (w, h) = computePageBitmapSize(targetWidthPx, croppedRatio)

            val sx = w / (dims.widthPt * sliceW)
            val sy = h / (dims.heightPt * sliceH)
            val tx = -sliceL * dims.widthPt * sx
            val ty = -sliceT * dims.heightPt * sy
            val matrix = floatArrayOf(sx, 0f, 0f, sy, tx, ty)

            val res = p.sendCommand(
                StProtocol.CMD_REQ_PAGE_RENDER,
                listOf(
                    StProtocol.DataItem.IntItem(pageIndex),
                    StProtocol.DataItem.IntItem(w),
                    StProtocol.DataItem.IntItem(h),
                    StProtocol.DataItem.floatArray(matrix),
                    StProtocol.DataItem.IntItem(if (preview) 1 else 0),
                ),
            )
            if (res.result != StProtocol.RES_OK) return@withContext null
            val bytes = (res.items.firstOrNull() as? StProtocol.DataItem.BytesItem)?.bytes ?: return@withContext null
            if (bytes.size != w * h * 4) return@withContext null

            if (useRgb565) {
                rgbaBytesToRgb565BitmapLocked(bytes, w, h)
            } else {
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
                bitmap
            }
        }
    }

    private fun rgbaBytesToRgb565BitmapLocked(bytes: ByteArray, w: Int, h: Int): Bitmap {
        val pixelCount = w * h
        if (reusableRgb565Shorts.size < pixelCount) {
            reusableRgb565Shorts = ShortArray(pixelCount)
        }
        val shorts = reusableRgb565Shorts
        var bi = 0
        for (pi in 0 until pixelCount) {
            val r = bytes[bi].toInt() and 0xF8
            val g = bytes[bi + 1].toInt() and 0xFC
            val b = (bytes[bi + 2].toInt() and 0xFF) ushr 3
            shorts[pi] = ((r shl 8) or (g shl 3) or b).toShort()
            bi += 4
        }
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        bitmap.copyPixelsFromBuffer(ShortBuffer.wrap(shorts, 0, pixelCount))
        return bitmap
    }

    /**
     * Renders an arbitrary normalized sub-rectangle of the full page at the requested pixel size
     * so zoomed viewports stay razor-sharp without allocating full-page high-DPI bitmaps.
     */
    suspend fun renderPageRegion(
        pageIndex: Int,
        region: NormalizedRect,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Bitmap? = mutex.withLock {
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            val p = ensureProcess()
            val dims = dimsCache[pageIndex] ?: run {
                val info = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE_INFO,
                    listOf(StProtocol.DataItem.IntItem(pageIndex)),
                )
                val arr = info.items.firstOrNull()?.asFloatArray()
                val d = if (arr != null && arr.size >= 2 && arr[0] > 0f && arr[1] > 0f) {
                    PageDimensions(arr[0], arr[1])
                } else {
                    PageDimensions(595f, 842f)
                }
                dimsCache[pageIndex] = d
                d
            }

            if (pageIndex !in loadedPages) {
                val loadRes = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE,
                    listOf(
                        StProtocol.DataItem.IntItem(pageIndex),
                        StProtocol.DataItem.IntItem(0),
                    ),
                )
                if (loadRes.result != StProtocol.RES_OK) return@withContext null
                loadedPages.add(pageIndex)
                evictDistantPagesLocked(p, pageIndex)
            }

            val rL = region.left.coerceIn(0f, 0.9999f)
            val rT = region.top.coerceIn(0f, 0.9999f)
            val rR = region.right.coerceIn(rL + 0.0001f, 1f)
            val rB = region.bottom.coerceIn(rT + 0.0001f, 1f)
            val regW = rR - rL
            val regH = rB - rT

            val (w, h) = clampBitmapSize(targetWidthPx, targetHeightPx)
            val sx = w / (dims.widthPt * regW)
            val sy = h / (dims.heightPt * regH)
            val tx = -rL * dims.widthPt * sx
            val ty = -rT * dims.heightPt * sy
            val matrix = floatArrayOf(sx, 0f, 0f, sy, tx, ty)

            val res = p.sendCommand(
                StProtocol.CMD_REQ_PAGE_RENDER,
                listOf(
                    StProtocol.DataItem.IntItem(pageIndex),
                    StProtocol.DataItem.IntItem(w),
                    StProtocol.DataItem.IntItem(h),
                    StProtocol.DataItem.floatArray(matrix),
                    StProtocol.DataItem.IntItem(0),
                ),
            )
            currentCoroutineContext().ensureActive()
            if (res.result != StProtocol.RES_OK) return@withContext null
            val bytes = (res.items.firstOrNull() as? StProtocol.DataItem.BytesItem)?.bytes ?: return@withContext null
            if (bytes.size != w * h * 4) return@withContext null

            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
            bitmap
        }
    }

    /**
     * Renders a clean page bitmap with one annotation temporarily hidden (without mutating PDF dirty state)
     * so interactive move/resize previews run at 60fps on Compose Canvas.
     */
    suspend fun renderPageWithoutAnnotation(
        pageIndex: Int,
        hiddenObjNum: Int,
        targetWidthPx: Int,
        cropRect: NormalizedRect = NormalizedRect(0f, 0f, 1f, 1f),
    ): Bitmap? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val dims = dimsCache[pageIndex] ?: run {
                val info = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE_INFO,
                    listOf(StProtocol.DataItem.IntItem(pageIndex)),
                )
                val arr = info.items.firstOrNull()?.asFloatArray()
                val d = if (arr != null && arr.size >= 2 && arr[0] > 0f && arr[1] > 0f) {
                    PageDimensions(arr[0], arr[1])
                } else {
                    PageDimensions(595f, 842f)
                }
                dimsCache[pageIndex] = d
                d
            }
            val sliceL = cropRect.left.coerceIn(0f, 0.45f)
            val sliceT = cropRect.top.coerceIn(0f, 0.45f)
            val sliceR = cropRect.right.coerceIn(sliceL + 0.15f, 1f)
            val sliceB = cropRect.bottom.coerceIn(sliceT + 0.15f, 1f)
            val sliceW = sliceR - sliceL
            val sliceH = sliceB - sliceT

            val croppedRatio = (dims.heightPt * sliceH) / (dims.widthPt * sliceW)
            val (w, h) = computePageBitmapSize(targetWidthPx, croppedRatio)

            val sx = w / (dims.widthPt * sliceW)
            val sy = h / (dims.heightPt * sliceH)
            val tx = -sliceL * dims.widthPt * sx
            val ty = -sliceT * dims.heightPt * sy
            val matrix = floatArrayOf(sx, 0f, 0f, sy, tx, ty)

            val res = p.sendCommand(
                StProtocol.CMD_REQ_PDF_RENDER_CLEAN,
                listOf(
                    StProtocol.DataItem.IntItem(pageIndex),
                    StProtocol.DataItem.IntItem(hiddenObjNum),
                    StProtocol.DataItem.IntItem(w),
                    StProtocol.DataItem.IntItem(h),
                    StProtocol.DataItem.floatArray(matrix),
                ),
            )
            if (res.result != StProtocol.RES_OK) return@withContext null
            loadedPages.add(pageIndex)
            evictDistantPagesLocked(p, pageIndex)
            val bytes = (res.items.firstOrNull() as? StProtocol.DataItem.BytesItem)?.bytes ?: return@withContext null
            if (bytes.size != w * h * 4) return@withContext null
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
            }
        }
    }

    /**
     * Renders an uncropped page-0 thumbnail in standard Day colors (independent of twilight/night mode)
     * so library covers reflect saved or in-session edits on page 0 without distorting colors.
     */
    suspend fun renderCoverBitmap(targetWidthPx: Int = 360): Bitmap? = mutex.withLock {
        if (pageCountInternal <= 0) return@withLock null
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val needsThemeSwap = activeTheme.colorMode.twilightEnabled || activeTheme.invertImages
            if (needsThemeSwap) {
                sendThemeConfigLocked(p, ReaderThemeConfig())
                if (loadedPages.remove(0)) {
                    runCatching { p.sendCommand(StProtocol.CMD_REQ_PAGE_FREE, listOf(StProtocol.DataItem.IntItem(0))) }
                }
            }
            try {
                val dims = dimsCache[0] ?: run {
                    val info = p.sendCommand(
                        StProtocol.CMD_REQ_PAGE_INFO,
                        listOf(StProtocol.DataItem.IntItem(0)),
                    )
                    val arr = info.items.firstOrNull()?.asFloatArray()
                    val d = if (arr != null && arr.size >= 2 && arr[0] > 0f && arr[1] > 0f) {
                        PageDimensions(arr[0], arr[1])
                    } else {
                        PageDimensions(595f, 842f)
                    }
                    dimsCache[0] = d
                    d
                }
                if (0 !in loadedPages) {
                    val loadRes = p.sendCommand(
                        StProtocol.CMD_REQ_PAGE,
                        listOf(StProtocol.DataItem.IntItem(0), StProtocol.DataItem.IntItem(0)),
                    )
                    if (loadRes.result != StProtocol.RES_OK) return@withContext null
                    loadedPages.add(0)
                }
                val w = targetWidthPx.coerceIn(120, 640)
                val h = (w * (dims.heightPt / dims.widthPt)).toInt().coerceIn(120, 960)
                val matrix = floatArrayOf(w / dims.widthPt, 0f, 0f, h / dims.heightPt, 0f, 0f)
                val res = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE_RENDER,
                    listOf(
                        StProtocol.DataItem.IntItem(0),
                        StProtocol.DataItem.IntItem(w),
                        StProtocol.DataItem.IntItem(h),
                        StProtocol.DataItem.floatArray(matrix),
                        StProtocol.DataItem.IntItem(0),
                    ),
                )
                if (res.result != StProtocol.RES_OK) return@withContext null
                val bytes = (res.items.firstOrNull() as? StProtocol.DataItem.BytesItem)?.bytes ?: return@withContext null
                if (bytes.size != w * h * 4) return@withContext null
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                    copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
                }
            } finally {
                if (needsThemeSwap) {
                    if (loadedPages.remove(0)) {
                        runCatching { p.sendCommand(StProtocol.CMD_REQ_PAGE_FREE, listOf(StProtocol.DataItem.IntItem(0))) }
                    }
                    sendThemeConfigLocked(p, activeTheme)
                }
            }
        }
    }

    private fun evictDistantPagesLocked(p: EraPdfProcess, keepPage: Int) {
        if (loadedPages.size <= 16) return
        val toFree = loadedPages.filter { abs(it - keepPage) > 8 }
        for (old in toFree) {
            runCatching {
                p.sendCommand(StProtocol.CMD_REQ_PAGE_FREE, listOf(StProtocol.DataItem.IntItem(old)))
            }
            loadedPages.remove(old)
        }
    }

    suspend fun computeSmartCrop(pageIndex: Int): NormalizedRect? = mutex.withLock {
        smartCropCache[pageIndex]?.let { return@withLock it }
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val dims = dimsCache[pageIndex] ?: run {
                val info = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE_INFO,
                    listOf(StProtocol.DataItem.IntItem(pageIndex)),
                )
                val arr = info.items.firstOrNull()?.asFloatArray()
                val d = if (arr != null && arr.size >= 2 && arr[0] > 0f && arr[1] > 0f) {
                    PageDimensions(arr[0], arr[1])
                } else {
                    PageDimensions(595f, 842f)
                }
                dimsCache[pageIndex] = d
                d
            }
            val res = p.sendCommand(
                StProtocol.CMD_REQ_SMART_CROP,
                listOf(
                    StProtocol.DataItem.IntItem(pageIndex),
                    StProtocol.DataItem.FloatItem(dims.widthPt),
                    StProtocol.DataItem.FloatItem(dims.heightPt),
                    StProtocol.DataItem.FloatItem(0f),
                    StProtocol.DataItem.FloatItem(0f),
                    StProtocol.DataItem.FloatItem(1f),
                    StProtocol.DataItem.FloatItem(1f),
                ),
            )
            // processSmartCrop calls renderPage() -> getPage(index, true), so track and evict
            // distant pages here to avoid unbounded native display list growth on large books.
            if (res.result == StProtocol.RES_OK || res.result == StProtocol.RES_INTERNAL_ERROR) {
                loadedPages.add(pageIndex)
                evictDistantPagesLocked(p, pageIndex)
            }
            if (res.result != StProtocol.RES_OK || res.items.isEmpty()) return@withContext null
            val arr = res.items[0].asFloatArray()
            if (arr.size < 4) return@withContext null
            NormalizedRect(
                left = arr[0].coerceIn(0f, 0.35f),
                top = arr[1].coerceIn(0f, 0.35f),
                right = arr[2].coerceIn(0.65f, 1f),
                bottom = arr[3].coerceIn(0.65f, 1f),
            ).also { smartCropCache[pageIndex] = it }
        }
    }

    suspend fun getOutline(): List<PdfOutlineItem> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val res = p.sendCommand(StProtocol.CMD_REQ_OUTLINE)
            if (res.result != StProtocol.RES_OK) return@withContext emptyList()
            val result = mutableListOf<PdfOutlineItem>()
            // EraPdfBridge::processOutline prepends a leading dummy IntItem(0) before outline entries.
            var idx = if (res.items.firstOrNull() is StProtocol.DataItem.IntItem) 1 else 0
            while (idx + 2 < res.items.size) {
                val words = res.items[idx] as? StProtocol.DataItem.WordsItem ?: break
                val kind = words.w0
                val pageNo = words.w1.toShort().toInt()
                val level = (res.items[idx + 1] as? StProtocol.DataItem.IntItem)?.value ?: 0
                val title = res.items[idx + 2].asCString()
                idx += 3
                var uri: String? = null
                when (kind) {
                    StProtocol.LINK_URI -> {
                        if (idx < res.items.size) {
                            uri = res.items[idx].asCString()
                            idx += 1
                        }
                    }
                    StProtocol.LINK_GOTO -> {
                        idx += 2 // skip x, y floats
                    }
                }
                if (title.isNotBlank() && pageNo in 0 until pageCountInternal) {
                    result.add(PdfOutlineItem(level = level, title = title, pageIndex = pageNo, uri = uri))
                }
            }
            result
        }
    }

    suspend fun getPageTextHitboxes(pageIndex: Int): List<TextHitbox> = mutex.withLock {
        textCache.get(pageIndex)?.let { return@withLock it }
        withContext(Dispatchers.IO) {
            val list = fetchTextHitboxesLocked(ensureProcess(), pageIndex)
            textCache.put(pageIndex, list)
            list
        }
    }

    /**
     * Detects visual word bounding boxes on a scanned/image-only page using standard Day colors
     * (independent of twilight/night/invert display modes) and caches normalized [0..1] full-page boxes.
     * Pixel analysis runs outside [mutex] so scrolling and rendering stay responsive.
     */
    suspend fun getScannedTextBoxes(pageIndex: Int): List<DetectedWordBox> {
        if (pageIndex !in 0 until pageCountInternal) return emptyList()
        visualTextCache.get(pageIndex)?.let { return it }

        val bitmap = mutex.withLock {
            visualTextCache.get(pageIndex)?.let { return it }
            withContext(Dispatchers.IO) {
                renderDayPageForDetectionLocked(ensureProcess(), pageIndex, targetWidthPx = 1280)
            }
        } ?: return emptyList()

        val detected = try {
            withContext(Dispatchers.Default) {
                textBoxDetector.detect(bitmap)
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        visualTextCache.put(pageIndex, detected)
        return detected
    }

    /**
     * Renders an arbitrary normalized sub-rectangle of the full page in standard Day colors
     * (independent of twilight/night/invert modes) as ARGB_8888 for crisp on-demand OCR cropping.
     */
    suspend fun renderDayPageRegion(
        pageIndex: Int,
        region: NormalizedRect,
        targetWidthPx: Int,
        targetHeightPx: Int,
    ): Bitmap? = mutex.withLock {
        if (pageIndex !in 0 until pageCountInternal) return@withLock null
        currentCoroutineContext().ensureActive()
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            val p = ensureProcess()
            val needsThemeSwap = activeTheme.colorMode.twilightEnabled || activeTheme.invertImages
            if (needsThemeSwap) {
                sendThemeConfigLocked(p, ReaderThemeConfig())
                if (loadedPages.remove(pageIndex)) {
                    runCatching { p.sendCommand(StProtocol.CMD_REQ_PAGE_FREE, listOf(StProtocol.DataItem.IntItem(pageIndex))) }
                }
            }
            try {
                val dims = dimsCache[pageIndex] ?: run {
                    val info = p.sendCommand(
                        StProtocol.CMD_REQ_PAGE_INFO,
                        listOf(StProtocol.DataItem.IntItem(pageIndex)),
                    )
                    val arr = info.items.firstOrNull()?.asFloatArray()
                    val d = if (arr != null && arr.size >= 2 && arr[0] > 0f && arr[1] > 0f) {
                        PageDimensions(arr[0], arr[1])
                    } else {
                        PageDimensions(595f, 842f)
                    }
                    dimsCache[pageIndex] = d
                    d
                }
                if (pageIndex !in loadedPages) {
                    val loadRes = p.sendCommand(
                        StProtocol.CMD_REQ_PAGE,
                        listOf(StProtocol.DataItem.IntItem(pageIndex), StProtocol.DataItem.IntItem(0)),
                    )
                    if (loadRes.result != StProtocol.RES_OK) return@withContext null
                    loadedPages.add(pageIndex)
                    if (!needsThemeSwap) evictDistantPagesLocked(p, pageIndex)
                }
                val rL = region.left.coerceIn(0f, 0.9999f)
                val rT = region.top.coerceIn(0f, 0.9999f)
                val rR = region.right.coerceIn(rL + 0.0001f, 1f)
                val rB = region.bottom.coerceIn(rT + 0.0001f, 1f)
                val regW = rR - rL
                val regH = rB - rT

                val (w, h) = clampBitmapSize(targetWidthPx, targetHeightPx)
                val sx = w / (dims.widthPt * regW)
                val sy = h / (dims.heightPt * regH)
                val tx = -rL * dims.widthPt * sx
                val ty = -rT * dims.heightPt * sy
                val matrix = floatArrayOf(sx, 0f, 0f, sy, tx, ty)

                val res = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE_RENDER,
                    listOf(
                        StProtocol.DataItem.IntItem(pageIndex),
                        StProtocol.DataItem.IntItem(w),
                        StProtocol.DataItem.IntItem(h),
                        StProtocol.DataItem.floatArray(matrix),
                        StProtocol.DataItem.IntItem(0),
                    ),
                )
                if (res.result != StProtocol.RES_OK) return@withContext null
                val bytes = (res.items.firstOrNull() as? StProtocol.DataItem.BytesItem)?.bytes ?: return@withContext null
                if (bytes.size != w * h * 4) return@withContext null
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                    copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
                }
            } finally {
                if (needsThemeSwap) {
                    if (loadedPages.remove(pageIndex)) {
                        runCatching { p.sendCommand(StProtocol.CMD_REQ_PAGE_FREE, listOf(StProtocol.DataItem.IntItem(pageIndex))) }
                    }
                    sendThemeConfigLocked(p, activeTheme)
                }
            }
        }
    }

    private fun renderDayPageForDetectionLocked(
        p: EraPdfProcess,
        pageIndex: Int,
        targetWidthPx: Int,
    ): Bitmap? {
        val needsThemeSwap = activeTheme.colorMode.twilightEnabled || activeTheme.invertImages
        if (needsThemeSwap) {
            sendThemeConfigLocked(p, ReaderThemeConfig())
            if (loadedPages.remove(pageIndex)) {
                runCatching { p.sendCommand(StProtocol.CMD_REQ_PAGE_FREE, listOf(StProtocol.DataItem.IntItem(pageIndex))) }
            }
        }
        return try {
            val dims = dimsCache[pageIndex] ?: run {
                val info = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE_INFO,
                    listOf(StProtocol.DataItem.IntItem(pageIndex)),
                )
                val arr = info.items.firstOrNull()?.asFloatArray()
                val d = if (arr != null && arr.size >= 2 && arr[0] > 0f && arr[1] > 0f) {
                    PageDimensions(arr[0], arr[1])
                } else {
                    PageDimensions(595f, 842f)
                }
                dimsCache[pageIndex] = d
                d
            }
            if (pageIndex !in loadedPages) {
                val loadRes = p.sendCommand(
                    StProtocol.CMD_REQ_PAGE,
                    listOf(StProtocol.DataItem.IntItem(pageIndex), StProtocol.DataItem.IntItem(0)),
                )
                if (loadRes.result != StProtocol.RES_OK) return null
                loadedPages.add(pageIndex)
                if (!needsThemeSwap) evictDistantPagesLocked(p, pageIndex)
            }
            val (w, h) = computePageBitmapSize(targetWidthPx, dims.heightPt / dims.widthPt)
            val matrix = floatArrayOf(w / dims.widthPt, 0f, 0f, h / dims.heightPt, 0f, 0f)
            val res = p.sendCommand(
                StProtocol.CMD_REQ_PAGE_RENDER,
                listOf(
                    StProtocol.DataItem.IntItem(pageIndex),
                    StProtocol.DataItem.IntItem(w),
                    StProtocol.DataItem.IntItem(h),
                    StProtocol.DataItem.floatArray(matrix),
                    StProtocol.DataItem.IntItem(0),
                ),
            )
            if (res.result != StProtocol.RES_OK) return null
            val bytes = (res.items.firstOrNull() as? StProtocol.DataItem.BytesItem)?.bytes ?: return null
            if (bytes.size != w * h * 4) return null
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
            }
        } finally {
            if (needsThemeSwap) {
                if (loadedPages.remove(pageIndex)) {
                    runCatching { p.sendCommand(StProtocol.CMD_REQ_PAGE_FREE, listOf(StProtocol.DataItem.IntItem(pageIndex))) }
                }
                sendThemeConfigLocked(p, activeTheme)
            }
        }
    }

    /**
     * Checks whether the PDF exposes selectable/extractable text without scanning the whole file.
     * Samples the active page, leading pages (skipping image-only covers), and the midpoint page.
     */
    suspend fun hasExtractableText(preferredPage: Int = 0): Boolean = mutex.withLock {
        if (pageCountInternal <= 0) return@withLock false
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val candidates = buildList {
                add(preferredPage.coerceIn(0, pageCountInternal - 1))
                for (idx in 0 until minOf(pageCountInternal, 10)) add(idx)
                add(pageCountInternal / 2)
            }.distinct()
            for (page in candidates) {
                val boxes = textCache.get(page) ?: fetchTextHitboxesLocked(p, page).also { textCache.put(page, it) }
                if (boxes.any { box -> box.text.any { ch -> !ch.isWhitespace() } }) {
                    return@withContext true
                }
            }
            false
        }
    }

    private fun fetchTextHitboxesLocked(p: EraPdfProcess, pageIndex: Int): List<TextHitbox> {
        val res = p.sendCommand(
            StProtocol.CMD_REQ_PAGE_TEXT,
            listOf(StProtocol.DataItem.IntItem(pageIndex)),
        )
        if (res.result != StProtocol.RES_OK) return emptyList()
        val list = mutableListOf<TextHitbox>()
        var i = 0
        while (i + 4 < res.items.size) {
            val l = (res.items[i] as? StProtocol.DataItem.FloatItem)?.value ?: break
            val t = (res.items[i + 1] as? StProtocol.DataItem.FloatItem)?.value ?: break
            val r = (res.items[i + 2] as? StProtocol.DataItem.FloatItem)?.value ?: break
            val b = (res.items[i + 3] as? StProtocol.DataItem.FloatItem)?.value ?: break
            val txt = res.items[i + 4].asCString()
            if (txt.isNotEmpty()) {
                list.add(TextHitbox(NormalizedRect(l, t, r, b), txt))
            }
            i += 5
        }
        return assignNativeTextLineKeys(list)
    }

    suspend fun searchDocument(query: String, maxResults: Int = 80): List<SearchHit> {
        val (q, _) = normalizeArabicSearchWithMap(query.trim())
        if (q.isEmpty()) return emptyList()
        val hits = mutableListOf<SearchHit>()
        val totalPages = pageCountInternal
        for (page in 0 until totalPages) {
            currentCoroutineContext().ensureActive()
            if (hits.size >= maxResults) break
            // Acquire mutex only per page so rendering, cropping, and saving are never blocked for the whole search.
            val boxes = getPageTextHitboxes(page)
            if (boxes.isEmpty()) continue
            val full = buildString { boxes.forEach { append(it.text) } }
            val (normFull, origIndices) = normalizeArabicSearchWithMap(full)
            var pos = normFull.indexOf(q)
            while (pos >= 0 && hits.size < maxResults) {
                val origMatchStart = origIndices.getOrElse(pos) { 0 }
                val origMatchEnd = origIndices.getOrElse((pos + q.length - 1).coerceAtLeast(pos)) { full.lastIndex } + 1
                val start = (origMatchStart - 32).coerceAtLeast(0)
                val end = (origMatchEnd + 48).coerceAtMost(full.length)
                val preview = full.substring(start, end).replace('\n', ' ').trim()
                hits.add(SearchHit(pageIndex = page, preview = preview, query = query))
                pos = normFull.indexOf(q, pos + q.length)
            }
        }
        return hits
    }

    suspend fun extractReflowParagraphs(pageIndex: Int): List<ReflowParagraph> {
        val boxes = getPageTextHitboxes(pageIndex)
        if (boxes.isEmpty()) return emptyList()
        val lines = mutableListOf<Pair<Float, String>>()
        val current = StringBuilder()
        var currentLineTop = -1f
        var currentLineKey = Long.MIN_VALUE
        var currentLineHeightSum = 0f
        var currentCount = 0

        fun flushLine() {
            val txt = current.toString().trim()
            if (txt.isNotEmpty()) {
                val avgH = if (currentCount > 0) currentLineHeightSum / currentCount else 0f
                lines.add(avgH to txt)
            }
            current.clear()
            currentLineHeightSum = 0f
            currentCount = 0
        }

        for (box in boxes) {
            if (box.text == "\n") {
                flushLine()
                currentLineTop = -1f
                currentLineKey = Long.MIN_VALUE
                continue
            }
            val newLine = if (box.lineKey >= 0L && currentLineKey >= 0L) {
                box.lineKey != currentLineKey
            } else {
                currentLineTop >= 0f && abs(box.rect.top - currentLineTop) > 0.018f
            }
            if (newLine) {
                flushLine()
            }
            currentLineTop = box.rect.top
            currentLineKey = box.lineKey
            current.append(box.text)
            if (box.text.isNotBlank()) {
                currentLineHeightSum += box.rect.height
                currentCount++
            }
        }
        flushLine()
        if (lines.isEmpty()) return emptyList()

        val medianH = lines.map { it.first }.sorted()[lines.size / 2]
        return lines.map { (h, text) ->
            val isHeading = medianH > 0f && h > medianH * 1.25f && text.length < 90
            val isRtl = isFirstStrongCharRtl(text)
            ReflowParagraph(text = text, isHeading = isHeading, isRtl = isRtl)
        }
    }

    suspend fun getAnnotations(pageIndexOrAll: Int = -1): List<PdfAnnotation> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val p = ensureProcess()
            val arg = if (pageIndexOrAll < 0) -1 else pageIndexOrAll
            val res = p.sendCommand(
                StProtocol.CMD_REQ_PDF_GET_ANNOTS,
                listOf(StProtocol.DataItem.IntItem(arg)),
            )
            if (res.result != StProtocol.RES_OK || res.items.isEmpty()) return@withContext emptyList()
            val count = (res.items[0] as? StProtocol.DataItem.IntItem)?.value ?: 0
            val out = mutableListOf<PdfAnnotation>()
            var i = 1
            repeat(count) {
                if (i + 12 >= res.items.size) return@withContext out
                val objNum = (res.items[i++] as? StProtocol.DataItem.IntItem)?.value ?: return@withContext out
                val pageIdx = (res.items[i++] as? StProtocol.DataItem.IntItem)?.value ?: return@withContext out
                val typeCode = (res.items[i++] as? StProtocol.DataItem.IntItem)?.value ?: return@withContext out
                val rectArr = res.items[i++].asFloatArray()
                val colorArr = res.items[i++].asFloatArray()
                val opacity = (res.items[i++] as? StProtocol.DataItem.FloatItem)?.value ?: 0.5f
                val borderWidth = (res.items[i++] as? StProtocol.DataItem.FloatItem)?.value ?: 2f
                val fontSize = (res.items[i++] as? StProtocol.DataItem.FloatItem)?.value ?: 14f
                val contents = res.items[i++].asCString()
                val author = res.items[i++].asCString()
                val modDate = res.items[i++].asCString()
                val quadLen = (res.items[i++] as? StProtocol.DataItem.IntItem)?.value ?: 0
                val quadArr = if (quadLen > 0 && i < res.items.size) res.items[i++].asFloatArray() else FloatArray(0)
                val inkLen = (res.items[i++] as? StProtocol.DataItem.IntItem)?.value ?: 0
                val inkArr = if (inkLen > 0 && i < res.items.size) res.items[i++].asFloatArray() else FloatArray(0)

                val hasFill = (res.items.getOrNull(i++) as? StProtocol.DataItem.IntItem)?.value ?: 0
                val fillRgb = if (hasFill != 0 && i < res.items.size) {
                    val fa = res.items[i++].asFloatArray()
                    if (fa.size >= 3) floatRgbToInt(fa[0], fa[1], fa[2]) else null
                } else null
                val hasBorderColor = (res.items.getOrNull(i++) as? StProtocol.DataItem.IntItem)?.value ?: 0
                val borderRgb = if (hasBorderColor != 0 && i < res.items.size) {
                    val ba = res.items[i++].asFloatArray()
                    if (ba.size >= 3) floatRgbToInt(ba[0], ba[1], ba[2]) else null
                } else null
                val alignCode = (res.items.getOrNull(i++) as? StProtocol.DataItem.IntItem)?.value ?: 2
                val hasLinePts = (res.items.getOrNull(i++) as? StProtocol.DataItem.IntItem)?.value ?: 0
                val lineArr = if (hasLinePts != 0 && i < res.items.size) res.items[i++].asFloatArray() else FloatArray(0)
                val rawIrt = (res.items.getOrNull(i++) as? StProtocol.DataItem.IntItem)?.value ?: -1
                val replyType = res.items.getOrNull(i++)?.asCString().orEmpty()
                val maskLen = (res.items.getOrNull(i++) as? StProtocol.DataItem.IntItem)?.value ?: 0
                val maskArr = if (maskLen > 0 && i < res.items.size) res.items[i++].asFloatArray() else FloatArray(0)
                val eraseMaskStrokes = unpackEraseMaskStrokes(maskArr)

                val type = AnnotationType.fromIpcCode(typeCode) ?: return@repeat
                val rect = if (rectArr.size >= 4) NormalizedRect(rectArr[0], rectArr[1], rectArr[2], rectArr[3])
                else NormalizedRect(0f, 0f, 0f, 0f)
                val rgb = if (colorArr.size >= 3) floatRgbToInt(colorArr[0], colorArr[1], colorArr[2]) else 0xFEF08A

                val quads = mutableListOf<NormalizedRect>()
                var q = 0
                while (q + 3 < quadArr.size) {
                    quads.add(NormalizedRect(quadArr[q], quadArr[q + 1], quadArr[q + 2], quadArr[q + 3]))
                    q += 4
                }

                val strokes = mutableListOf<List<NormalizedPoint>>()
                if (inkArr.isNotEmpty()) {
                    var k = 0
                    val sCount = inkArr[k++].toInt().coerceIn(0, MAX_DECODED_STROKES)
                    repeat(sCount) {
                        if (k >= inkArr.size) return@repeat
                        val maxPairs = (inkArr.size - k - 1) / 2
                        val pCount = inkArr[k++].toInt().coerceIn(0, maxPairs)
                        val pts = mutableListOf<NormalizedPoint>()
                        repeat(pCount) {
                            pts.add(NormalizedPoint(inkArr[k], inkArr[k + 1]))
                            k += 2
                        }
                        if (pts.isNotEmpty()) strokes.add(pts)
                    }
                }

                val lineStart = if (lineArr.size >= 4) NormalizedPoint(lineArr[0], lineArr[1]) else null
                val lineEnd = if (lineArr.size >= 4) NormalizedPoint(lineArr[2], lineArr[3]) else null

                out.add(
                    PdfAnnotation(
                        objNum = objNum,
                        pageIndex = pageIdx,
                        type = type,
                        rect = rect,
                        colorRgb = rgb,
                        opacity = if (type.isHighlighter) 1f else opacity,
                        borderWidth = borderWidth,
                        fontSize = fontSize,
                        contents = contents,
                        author = author,
                        modDate = modDate,
                        quadRects = quads,
                        inkStrokes = strokes,
                        fillColorRgb = fillRgb,
                        borderColorRgb = borderRgb,
                        alignment = TextAlignment.fromPdfQuadding(alignCode),
                        lineStart = lineStart,
                        lineEnd = lineEnd,
                        inReplyToObjNum = if (rawIrt > 0) rawIrt else null,
                        replyType = replyType,
                        eraseMaskStrokes = eraseMaskStrokes,
                    ),
                )
            }
            out
        }
    }

    private fun unpackEraseMaskStrokes(arr: FloatArray): List<EraseMaskStroke> {
        if (arr.size < 4) return emptyList()
        val strokes = mutableListOf<EraseMaskStroke>()
        var k = 0
        val sCount = arr[k++].toInt().coerceIn(0, MAX_DECODED_STROKES)
        repeat(sCount) {
            if (k + 2 >= arr.size) return strokes
            val rx = arr[k++]
            val ry = arr[k++]
            val maxPairs = (arr.size - k - 1) / 2
            val pCount = arr[k++].toInt().coerceIn(0, maxPairs)
            val pts = mutableListOf<NormalizedPoint>()
            repeat(pCount) {
                pts.add(NormalizedPoint(arr[k], arr[k + 1]))
                k += 2
            }
            if (pts.isNotEmpty()) strokes.add(EraseMaskStroke(rx, ry, pts))
        }
        return strokes
    }

    private fun packEraseMaskStrokes(strokes: List<EraseMaskStroke>): FloatArray {
        val valid = strokes.filter { it.points.isNotEmpty() }
        if (valid.isEmpty()) return FloatArray(0)
        val out = mutableListOf<Float>()
        out.add(valid.size.toFloat())
        valid.forEach { st ->
            out.add(st.radiusX)
            out.add(st.radiusY)
            out.add(st.points.size.toFloat())
            st.points.forEach { pt ->
                out.add(pt.x)
                out.add(pt.y)
            }
        }
        return out.toFloatArray()
    }

    private fun packInkStrokes(inkStrokes: List<List<NormalizedPoint>>): FloatArray {
        val inkList = mutableListOf<Float>()
        val nonEmpty = inkStrokes.filter { it.isNotEmpty() }
        if (nonEmpty.isNotEmpty()) {
            inkList.add(nonEmpty.size.toFloat())
            nonEmpty.forEach { stroke ->
                inkList.add(stroke.size.toFloat())
                stroke.forEach { pt ->
                    inkList.add(pt.x)
                    inkList.add(pt.y)
                }
            }
        }
        return inkList.toFloatArray()
    }

    suspend fun addAnnotation(req: AnnotCreateRequest): Int? = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (ensureWorkingCopyLocked() == null) return@withContext null
            val p = ensureProcess()
            val quadFloats = FloatArray(req.quadRects.size * 4)
            req.quadRects.forEachIndexed { idx, r ->
                quadFloats[idx * 4] = r.left
                quadFloats[idx * 4 + 1] = r.top
                quadFloats[idx * 4 + 2] = r.right
                quadFloats[idx * 4 + 3] = r.bottom
            }
            val inkFloats = packInkStrokes(req.inkStrokes)

            val items = mutableListOf<StProtocol.DataItem>(
                StProtocol.DataItem.IntItem(req.pageIndex),
                StProtocol.DataItem.IntItem(req.type.ipcCode),
                StProtocol.DataItem.floatArray(floatArrayOf(req.rect.left, req.rect.top, req.rect.right, req.rect.bottom)),
                StProtocol.DataItem.floatArray(intRgbToFloat(req.colorRgb)),
                StProtocol.DataItem.FloatItem(req.effectiveOpacity),
                StProtocol.DataItem.FloatItem(req.borderWidth),
                StProtocol.DataItem.FloatItem(req.fontSize),
                StProtocol.DataItem.cString(req.contents),
                StProtocol.DataItem.cString(req.author),
                StProtocol.DataItem.IntItem(quadFloats.size),
            )
            if (quadFloats.isNotEmpty()) items.add(StProtocol.DataItem.floatArray(quadFloats))
            items.add(StProtocol.DataItem.IntItem(inkFloats.size))
            if (inkFloats.isNotEmpty()) items.add(StProtocol.DataItem.floatArray(inkFloats))
            val fillRgb = req.fillColorRgb
            items.add(StProtocol.DataItem.IntItem(if (fillRgb != null) 1 else 0))
            if (fillRgb != null) items.add(StProtocol.DataItem.floatArray(intRgbToFloat(fillRgb)))
            val borderRgb = req.borderColorRgb
            items.add(StProtocol.DataItem.IntItem(if (borderRgb != null) 1 else 0))
            if (borderRgb != null) items.add(StProtocol.DataItem.floatArray(intRgbToFloat(borderRgb)))
            items.add(StProtocol.DataItem.IntItem(req.alignment.pdfQuadding))
            val ls = req.lineStart
            val le = req.lineEnd
            items.add(StProtocol.DataItem.IntItem(if (ls != null && le != null) 1 else 0))
            if (ls != null && le != null) {
                items.add(StProtocol.DataItem.floatArray(floatArrayOf(ls.x, ls.y, le.x, le.y)))
            }
            items.add(StProtocol.DataItem.IntItem(req.inReplyToObjNum ?: -1))
            val maskFloats = packEraseMaskStrokes(req.eraseMaskStrokes)
            items.add(StProtocol.DataItem.IntItem(maskFloats.size))
            if (maskFloats.isNotEmpty()) items.add(StProtocol.DataItem.floatArray(maskFloats))

            val res = p.sendCommand(StProtocol.CMD_REQ_PDF_ADD_ANNOT, items)
            if (res.result != StProtocol.RES_OK) return@withContext null
            loadedPages.remove(req.pageIndex)
            (res.items.firstOrNull() as? StProtocol.DataItem.IntItem)?.value
        }
    }

    suspend fun updateAnnotation(req: AnnotUpdateRequest): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (ensureWorkingCopyLocked() == null) return@withContext false
            val p = ensureProcess()
            val items = mutableListOf<StProtocol.DataItem>(
                StProtocol.DataItem.IntItem(req.pageIndex),
                StProtocol.DataItem.IntItem(req.objNum),
                StProtocol.DataItem.floatArray(intRgbToFloat(req.colorRgb)),
                StProtocol.DataItem.FloatItem(req.opacity),
                StProtocol.DataItem.FloatItem(req.borderWidth),
                StProtocol.DataItem.FloatItem(req.fontSize),
                StProtocol.DataItem.cString(req.contents),
            )
            val fillRgb = req.fillColorRgb
            items.add(StProtocol.DataItem.IntItem(if (fillRgb != null) 1 else 0))
            if (fillRgb != null) items.add(StProtocol.DataItem.floatArray(intRgbToFloat(fillRgb)))
            val borderRgb = req.borderColorRgb
            items.add(StProtocol.DataItem.IntItem(if (borderRgb != null) 1 else 0))
            if (borderRgb != null) items.add(StProtocol.DataItem.floatArray(intRgbToFloat(borderRgb)))
            items.add(StProtocol.DataItem.IntItem(req.alignment.pdfQuadding))
            val r = req.rect
            items.add(StProtocol.DataItem.IntItem(if (r != null) 1 else 0))
            if (r != null) items.add(StProtocol.DataItem.floatArray(floatArrayOf(r.left, r.top, r.right, r.bottom)))
            val ls = req.lineStart
            val le = req.lineEnd
            items.add(StProtocol.DataItem.IntItem(if (ls != null && le != null) 1 else 0))
            if (ls != null && le != null) {
                items.add(StProtocol.DataItem.floatArray(floatArrayOf(ls.x, ls.y, le.x, le.y)))
            }
            val inkFloats = req.inkStrokes?.let { packInkStrokes(it) } ?: FloatArray(0)
            items.add(StProtocol.DataItem.IntItem(inkFloats.size))
            if (inkFloats.isNotEmpty()) items.add(StProtocol.DataItem.floatArray(inkFloats))
            val quadFloats = req.quadRects?.let { qList ->
                FloatArray(qList.size * 4).also { arr ->
                    qList.forEachIndexed { idx, qr ->
                        arr[idx * 4] = qr.left
                        arr[idx * 4 + 1] = qr.top
                        arr[idx * 4 + 2] = qr.right
                        arr[idx * 4 + 3] = qr.bottom
                    }
                }
            } ?: FloatArray(0)
            items.add(StProtocol.DataItem.IntItem(quadFloats.size))
            if (quadFloats.isNotEmpty()) items.add(StProtocol.DataItem.floatArray(quadFloats))
            val maskReq = req.eraseMaskStrokes
            if (maskReq == null) {
                items.add(StProtocol.DataItem.IntItem(-1))
            } else {
                val maskFloats = packEraseMaskStrokes(maskReq)
                items.add(StProtocol.DataItem.IntItem(maskFloats.size))
                if (maskFloats.isNotEmpty()) items.add(StProtocol.DataItem.floatArray(maskFloats))
            }

            val res = p.sendCommand(StProtocol.CMD_REQ_PDF_UPDATE_ANNOT, items)
            if (res.result == StProtocol.RES_OK) {
                loadedPages.remove(req.pageIndex)
                true
            } else {
                false
            }
        }
    }

    suspend fun deleteAnnotation(pageIndex: Int, objNum: Int): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (ensureWorkingCopyLocked() == null) return@withContext false
            val p = ensureProcess()
            val res = p.sendCommand(
                StProtocol.CMD_REQ_PDF_DELETE_ANNOT,
                listOf(
                    StProtocol.DataItem.IntItem(pageIndex),
                    StProtocol.DataItem.IntItem(objNum),
                ),
            )
            if (res.result == StProtocol.RES_OK) {
                loadedPages.remove(pageIndex)
                true
            } else {
                false
            }
        }
    }

    suspend fun isDirty(): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val p = proc ?: return@withContext false
            if (!p.isAlive) return@withContext false
            val res = runCatching { p.sendCommand(StProtocol.CMD_REQ_PDF_GET_DIRTY) }.getOrNull()
            (res?.items?.firstOrNull() as? StProtocol.DataItem.IntItem)?.value == 1
        }
    }

    /**
     * Performs an incremental write to a temporary file cloned from [workingFile], then atomically
     * writes the verified bytes back to [sourceUri]. Falls back to [SaveResult.ReadOnlyNeedsCopy]
     * if the SAF provider rejects writes.
     */
    suspend fun saveToOriginalUri(preferIncremental: Boolean = true): SaveResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val outFile = writeToTempFileLocked(preferIncremental, clearDirty = true)
                ?: return@withContext SaveResult.Error("Failed to serialize PDF")
            val (savedFile, incremental) = outFile

            val wf = ensureWorkingCopyLocked()
                ?: return@withContext SaveResult.Error("Failed to prepare working copy")
            try {
                val writeResult = writeFileToUri(savedFile, sourceUri)
                if (writeResult is SaveResult.Saved) {
                    // Swap working copy cleanly and reload process to stay aligned with saved xref offsets.
                    val copyError = runCatching {
                        savedFile.copyTo(wf, overwrite = true)
                    }.exceptionOrNull()
                    if (copyError != null) {
                        return@withContext SaveResult.Error(copyError.message ?: "Failed to update working copy")
                    }
                    val reopenErr = startAndOpenInternal()
                    if (reopenErr != null) {
                        return@withContext SaveResult.Error("Saved to file, but reload failed: $reopenErr")
                    }
                    SaveResult.Saved(incremental)
                } else {
                    writeResult
                }
            } finally {
                runCatching { savedFile.delete() }
            }
        }
    }

    suspend fun saveCopyToUri(destUri: Uri): SaveResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val outFile = writeToTempFileLocked(preferIncremental = true, clearDirty = false)
                ?: return@withContext SaveResult.Error("Failed to serialize PDF")
            val (savedFile, incremental) = outFile
            try {
                val writeResult = writeFileToUri(savedFile, destUri)
                if (writeResult is SaveResult.Saved) SaveResult.Saved(incremental) else writeResult
            } finally {
                runCatching { savedFile.delete() }
            }
        }
    }

    private fun writeToTempFileLocked(preferIncremental: Boolean, clearDirty: Boolean): Pair<File, Boolean>? {
        val wf = ensureWorkingCopyLocked() ?: return null
        val p = ensureProcess()
        val tempSave = File(wf.parentFile, "${wf.nameWithoutExtension}_save_${System.nanoTime()}.pdf")
        return try {
            // Incremental save appends to the existing bytes, so seed tempSave from workingFile first.
            wf.copyTo(tempSave, overwrite = true)
            val res = p.sendCommand(
                StProtocol.CMD_REQ_PDF_SAVE,
                listOf(
                    StProtocol.DataItem.cString(tempSave.absolutePath),
                    StProtocol.DataItem.IntItem(if (preferIncremental) 1 else 0),
                    StProtocol.DataItem.IntItem(if (clearDirty) 1 else 0),
                ),
            )
            if (res.result != StProtocol.RES_OK || !tempSave.exists() || tempSave.length() < 64L) {
                tempSave.delete()
                null
            } else {
                val incremental = (res.items.firstOrNull() as? StProtocol.DataItem.IntItem)?.value == 1
                tempSave to incremental
            }
        } catch (_: Throwable) {
            tempSave.delete()
            null
        }
    }

    private fun writeFileToUri(file: File, targetUri: Uri): SaveResult {
        return try {
            if (targetUri.scheme == "file") {
                val path = targetUri.path ?: return SaveResult.Error("Invalid destination path")
                val dest = File(path)
                val sibling = File(dest.parentFile, ".${dest.name}.tmp_${System.nanoTime()}")
                try {
                    FileOutputStream(sibling).use { os ->
                        file.inputStream().use { input -> input.copyTo(os, bufferSize = 64 * 1024) }
                        os.flush()
                        os.fd.sync()
                    }
                    if (!sibling.renameTo(dest)) {
                        sibling.copyTo(dest, overwrite = true)
                    }
                } finally {
                    if (sibling.exists()) runCatching { sibling.delete() }
                }
                return SaveResult.Saved(incremental = true)
            }

            // Prefer "rw" + ftruncate after full write & sync so mid-write I/O errors do not
            // truncate the user's original SAF document to 0 bytes beforehand.
            val pfd = runCatching { context.contentResolver.openFileDescriptor(targetUri, "rw") }.getOrElse { e ->
                if (e is SecurityException || e is UnsupportedOperationException) {
                    return SaveResult.ReadOnlyNeedsCopy
                }
                null
            }
            if (pfd != null) {
                pfd.use { fd ->
                    FileOutputStream(fd.fileDescriptor).use { os ->
                        val expectedLen = file.length()
                        file.inputStream().use { input -> input.copyTo(os, bufferSize = 64 * 1024) }
                        os.flush()
                        Os.ftruncate(fd.fileDescriptor, expectedLen)
                        fd.fileDescriptor.sync()
                    }
                }
                return SaveResult.Saved(incremental = true)
            }

            val out = context.contentResolver.openOutputStream(targetUri, "rwt")
                ?: context.contentResolver.openOutputStream(targetUri, "wt")
                ?: return SaveResult.ReadOnlyNeedsCopy
            out.use { os ->
                file.inputStream().use { input ->
                    input.copyTo(os, bufferSize = 64 * 1024)
                }
                os.flush()
            }
            SaveResult.Saved(incremental = true)
        } catch (_: SecurityException) {
            SaveResult.ReadOnlyNeedsCopy
        } catch (_: UnsupportedOperationException) {
            SaveResult.ReadOnlyNeedsCopy
        } catch (e: Exception) {
            SaveResult.Error(e.message ?: "Write error")
        }
    }

    override fun close() {
        runCatching { proc?.close() }
        proc = null
        // Wipe password from memory.
        passwordChars?.fill('\u0000')
        passwordChars = null
        dimsCache.clear()
        smartCropCache.clear()
        textCache.evictAll()
        visualTextCache.evictAll()
        loadedPages.clear()
        reusableRgb565Shorts = ShortArray(0)
        workingFile?.let { runCatching { it.delete() } }
        workingFile = null
    }

    companion object {
        private const val MAX_DECODED_STROKES = 10_000

        private fun intRgbToFloat(rgb: Int): FloatArray = floatArrayOf(
            ((rgb shr 16) and 0xFF) / 255f,
            ((rgb shr 8) and 0xFF) / 255f,
            (rgb and 0xFF) / 255f,
        )

        private fun floatRgbToInt(r: Float, g: Float, b: Float): Int {
            val ri = (r.coerceIn(0f, 1f) * 255f).toInt()
            val gi = (g.coerceIn(0f, 1f) * 255f).toInt()
            val bi = (b.coerceIn(0f, 1f) * 255f).toInt()
            return (ri shl 16) or (gi shl 8) or bi
        }

        private fun normalizeArabicSearchWithMap(input: String): Pair<String, IntArray> {
            val sb = StringBuilder(input.length)
            val indexMap = IntArray(input.length)
            var outLen = 0
            for (i in input.indices) {
                val ch = input[i].lowercaseChar()
                when (ch) {
                    in '\u064B'..'\u065F', '\u0670', '\u0640' -> continue // Strip tashkeel & tatweel
                    '\u0622', '\u0623', '\u0625', '\u0671' -> {
                        sb.append('\u0627')
                        indexMap[outLen++] = i
                    }
                    '\u0629' -> {
                        sb.append('\u0647')
                        indexMap[outLen++] = i
                    }
                    '\u0649' -> {
                        sb.append('\u064A')
                        indexMap[outLen++] = i
                    }
                    else -> {
                        sb.append(ch)
                        indexMap[outLen++] = i
                    }
                }
            }
            return sb.toString() to indexMap.copyOf(outLen)
        }

        private fun clampBitmapSize(
            targetW: Int,
            targetH: Int,
            maxW: Int = 3600,
            maxH: Int = 4096,
            maxPixels: Long = 12_000_000L,
        ): Pair<Int, Int> {
            var w = targetW.coerceAtLeast(1)
            var h = targetH.coerceAtLeast(1)
            if (w > maxW) {
                val scale = maxW.toDouble() / w.toDouble()
                w = maxW
                h = (h * scale).toInt().coerceAtLeast(1)
            }
            if (h > maxH) {
                val scale = maxH.toDouble() / h.toDouble()
                h = maxH
                w = (w * scale).toInt().coerceAtLeast(1)
            }
            val pixels = w.toLong() * h.toLong()
            if (pixels > maxPixels) {
                val scale = sqrt(maxPixels.toDouble() / pixels.toDouble())
                w = (w * scale).toInt().coerceAtLeast(1)
                h = (h * scale).toInt().coerceAtLeast(1)
            }
            return w to h
        }

        private fun computePageBitmapSize(targetWidthPx: Int, croppedRatio: Float): Pair<Int, Int> {
            val safeRatio = if (croppedRatio.isFinite() && croppedRatio > 0f) croppedRatio else 1.414f
            val rawW = targetWidthPx.coerceIn(64, 3600)
            val rawH = (rawW * safeRatio).toInt().coerceAtLeast(64)
            val (w, h) = clampBitmapSize(rawW, rawH)
            return w.coerceAtLeast(64) to h.coerceAtLeast(64)
        }

        private fun isFirstStrongCharRtl(text: String): Boolean {
            for (ch in text) {
                if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' ||
                    ch in '\u08A0'..'\u08FF' || ch in '\uFB50'..'\uFDFF' ||
                    ch in '\uFE70'..'\uFEFC' || ch in '\u0590'..'\u05FF'
                ) return true
                if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '\u00C0'..'\u024F') return false
            }
            return false
        }

        private fun isCombiningArabicMarkOnly(text: String): Boolean {
            if (text.isEmpty()) return false
            return text.all { ch ->
                ch in '\u0610'..'\u061A' ||
                    ch in '\u064B'..'\u065F' ||
                    ch == '\u0670' ||
                    ch in '\u06D6'..'\u06ED' ||
                    ch in '\uFE70'..'\uFE7F'
            }
        }

        /**
         * Assigns stable per-line [TextHitbox.lineKey] IDs to native PDF character/word hitboxes so
         * closely spaced lines (< 1.8% page height) never fuse together, while inline superscripts
         * (e.g. footnote markers "(١)") and separate tashkeel glyphs stay attached to their host line.
         */
        internal fun assignNativeTextLineKeys(boxes: List<TextHitbox>): List<TextHitbox> {
            if (boxes.isEmpty()) return boxes
            val heightSamples = boxes.asSequence()
                .filter { b ->
                    b.text != "\n" &&
                        b.text.any { !it.isWhitespace() } &&
                        !isCombiningArabicMarkOnly(b.text) &&
                        b.rect.height in 0.004f..0.12f
                }
                .map { it.rect.height }
                .sorted()
                .toList()
            val medCharH = if (heightSamples.isNotEmpty()) {
                heightSamples[heightSamples.size / 2]
            } else {
                0.018f
            }

            val out = ArrayList<TextHitbox>(boxes.size)
            var nextLineId = 0L
            var activeLineId = -1L
            var coreTop = 0f
            var coreBottom = 0f
            var startedWithSmallBox = false
            var startedOnlyWithCombining = false
            var lineMinLeft = 1f
            var lineMaxRight = 0f
            var prevLeft = Float.NaN
            var prevRight = Float.NaN
            var lineDir = 0 // -1 = RTL, +1 = LTR, 0 = unknown

            fun resetLine() {
                activeLineId = -1L
                startedWithSmallBox = false
                startedOnlyWithCombining = false
                lineMinLeft = 1f
                lineMaxRight = 0f
                prevLeft = Float.NaN
                prevRight = Float.NaN
                lineDir = 0
            }

            for (box in boxes) {
                if (box.text == "\n") {
                    out.add(box.copy(lineKey = -1L))
                    resetLine()
                    continue
                }
                val r = box.rect
                val bh = r.height.coerceAtLeast(1e-4f)
                val bCenterY = (r.top + r.bottom) * 0.5f
                val isWhitespace = box.text.all { it.isWhitespace() }
                val isCombining = !isWhitespace && isCombiningArabicMarkOnly(box.text)

                if (activeLineId < 0L) {
                    activeLineId = nextLineId++
                    coreTop = r.top
                    coreBottom = r.bottom
                    startedWithSmallBox = bh < medCharH * 0.78f
                    startedOnlyWithCombining = isCombining
                    if (!isWhitespace && !isCombining) {
                        lineMinLeft = r.left
                        lineMaxRight = r.right
                        prevLeft = r.left
                        prevRight = r.right
                        if (isFirstStrongCharRtl(box.text)) lineDir = -1
                    }
                    out.add(box.copy(lineKey = activeLineId))
                    continue
                }

                val coreH = (coreBottom - coreTop).coerceAtLeast(medCharH * 0.5f).coerceAtLeast(1e-4f)
                val coreCenterY = (coreTop + coreBottom) * 0.5f

                if (isCombining) {
                    if (startedOnlyWithCombining || abs(bCenterY - coreCenterY) <= max(coreH, medCharH) * 1.8f) {
                        if (startedOnlyWithCombining) {
                            coreTop = min(coreTop, r.top)
                            coreBottom = max(coreBottom, r.bottom)
                        }
                        out.add(box.copy(lineKey = activeLineId))
                    } else {
                        // Combining batch sits far from the previous line; hold it on a fresh
                        // combining-only line so the upcoming host baseline claims it.
                        resetLine()
                        activeLineId = nextLineId++
                        coreTop = r.top
                        coreBottom = r.bottom
                        startedWithSmallBox = bh < medCharH * 0.78f
                        startedOnlyWithCombining = true
                        out.add(box.copy(lineKey = activeLineId))
                    }
                    continue
                }

                val overlapY = min(coreBottom, r.bottom) - max(coreTop, r.top)
                val minH = min(coreH, bh)

                // Detect reading-order carriage return (X jumping back toward the start margin).
                val lineSpanX = (lineMaxRight - lineMinLeft).coerceAtLeast(0f)
                val xWrapped = !isWhitespace && !prevLeft.isNaN() && lineSpanX >= medCharH * 2.5f && when {
                    lineDir < 0 -> r.right - prevRight > max(medCharH * 2.2f, lineSpanX * 0.45f)
                    lineDir > 0 -> prevLeft - r.left > max(medCharH * 2.2f, lineSpanX * 0.45f)
                    else -> false
                }

                // Upgrade anchor when MuPDF emits a line's tashkeel run before its base letters.
                val upgradesCombiningOnly = startedOnlyWithCombining &&
                    !isWhitespace &&
                    r.top <= coreBottom + bh * 1.15f &&
                    r.bottom >= coreTop - bh * 1.15f

                // Upgrade baseline anchor if the line opened with a leading superscript (e.g. "(١) ابن قيم...").
                val upgradesLeadingSuperscript = startedWithSmallBox &&
                    !xWrapped &&
                    bh >= coreH * 1.22f &&
                    r.top <= coreBottom + bh * 0.25f &&
                    r.bottom >= coreTop

                val isInlineSuperscript = !xWrapped &&
                    bh <= max(coreH * 0.84f, medCharH * 0.84f) &&
                    r.bottom >= coreTop - coreH * 0.32f &&
                    bCenterY <= coreBottom + coreH * 0.15f &&
                    (prevLeft.isNaN() || min( abs(r.left - prevRight), abs(prevLeft - r.right) ) <= max(0.08f, coreH * 3.2f))

                val sameNormalBaseline = !xWrapped &&
                    overlapY >= minH * 0.40f &&
                    abs(bCenterY - coreCenterY) <= max(coreH, bh) * 0.54f

                val staysOnCurrentLine = upgradesCombiningOnly || upgradesLeadingSuperscript ||
                    isInlineSuperscript || sameNormalBaseline ||
                    (isWhitespace && abs(bCenterY - coreCenterY) <= coreH * 0.65f)

                if (!staysOnCurrentLine) {
                    resetLine()
                    activeLineId = nextLineId++
                    coreTop = r.top
                    coreBottom = r.bottom
                    startedWithSmallBox = bh < medCharH * 0.78f
                } else if (upgradesCombiningOnly || upgradesLeadingSuperscript) {
                    coreTop = r.top
                    coreBottom = r.bottom
                    startedWithSmallBox = if (upgradesCombiningOnly) bh < medCharH * 0.78f else false
                    startedOnlyWithCombining = false
                } else if (!isWhitespace && !isInlineSuperscript && bh >= coreH * 0.80f) {
                    // Gently blend normal-height baseline glyphs without letting superscripts pull coreTop up.
                    coreTop = coreTop * 0.75f + r.top * 0.25f
                    coreBottom = coreBottom * 0.75f + r.bottom * 0.25f
                }

                if (!isWhitespace) {
                    if (lineDir == 0) {
                        if (isFirstStrongCharRtl(box.text)) {
                            lineDir = -1
                        } else if (box.text.any { it in 'A'..'Z' || it in 'a'..'z' }) {
                            lineDir = 1
                        } else if (!prevLeft.isNaN()) {
                            val stepX = ((r.left + r.right) - (prevLeft + prevRight)) * 0.5f
                            if (abs(stepX) > medCharH * 0.4f) lineDir = if (stepX < 0f) -1 else 1
                        }
                    }
                    lineMinLeft = min(lineMinLeft, r.left)
                    lineMaxRight = max(lineMaxRight, r.right)
                    prevLeft = r.left
                    prevRight = r.right
                }
                out.add(box.copy(lineKey = activeLineId))
            }
            return out
        }
    }
}

sealed interface OpenError {
    data object NeedsPassword : OpenError
    data object WrongPassword : OpenError
    data class Failed(val message: String) : OpenError
}
