package com.mnaggarse.asfara.core.readerengine.ipc

import android.content.Context
import android.net.LocalServerSocket
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Manages a single isolated OpenReadEra `erapdf` subprocess communicating over owner-only FIFO pipes.
 */
class EraPdfProcess(
    private val context: Context,
) : Closeable {

    private var process: java.lang.Process? = null
    private var inFifo: File? = null
    private var outFifo: File? = null
    private var reqStream: BufferedOutputStream? = null
    private var resStream: BufferedInputStream? = null

    val isAlive: Boolean
        get() = process?.let { runCatching { it.exitValue(); false }.getOrDefault(true) } == true

    fun start() {
        close()
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val executable = File(nativeDir, "liberapdf.so")
        if (!executable.exists()) {
            throw IOException("erapdf executable not found at ${executable.absolutePath}")
        }

        val ipcDir = File(context.cacheDir, "ipc").apply { mkdirs() }
        val id = "${Process.myPid()}_${seq.incrementAndGet()}"
        val reqFile = File(ipcDir, "req_$id.fifo")
        val resFile = File(ipcDir, "res_$id.fifo")
        reqFile.delete()
        resFile.delete()

        // 0600 owner-only permissions for IPC security.
        Os.mkfifo(reqFile.absolutePath, 0x180)
        Os.mkfifo(resFile.absolutePath, 0x180)

        inFifo = reqFile
        outFifo = resFile

        val pb = ProcessBuilder(
            executable.absolutePath,
            reqFile.absolutePath,
            resFile.absolutePath,
        )
        pb.redirectErrorStream(false)
        val proc = pb.start()
        process = proc

        // Drain child stderr silently for crash diagnostics without blocking child.
        Thread({
            runCatching {
                proc.errorStream.bufferedReader().forEachLine { line ->
                    Log.w(TAG, "erapdf: $line")
                }
            }
        }, "erapdf-stderr-$id").apply { isDaemon = true; start() }

        // Child opens argv[2] (outFifo) O_WRONLY first and writes CMD_NOTIF_READY,
        // then opens argv[1] (inFifo) O_RDONLY. Match that exact order with a timeout to avoid hangs
        // if the subprocess crashes before opening the FIFO.
        val readyRef = AtomicReference<StProtocol.Response?>()
        val fisRef = AtomicReference<BufferedInputStream?>()
        val reqOutRef = AtomicReference<BufferedOutputStream?>()
        val startErrRef = AtomicReference<Throwable?>()
        val handshakeThread = Thread({
            try {
                val fis = BufferedInputStream(FileInputStream(resFile), 64 * 1024)
                fisRef.set(fis)
                val ready = StProtocol.readResponse(fis)
                if (ready.cmd != StProtocol.CMD_NOTIF_READY) {
                    throw IOException("Unexpected startup notification: cmd=${ready.cmd}, result=${ready.result}")
                }
                readyRef.set(ready)
                reqOutRef.set(BufferedOutputStream(FileOutputStream(reqFile), 16 * 1024))
            } catch (t: Throwable) {
                startErrRef.set(t)
            }
        }, "erapdf-start-$id").apply { isDaemon = true; start() }

        handshakeThread.join(STARTUP_TIMEOUT_MS)
        if (handshakeThread.isAlive || startErrRef.get() != null || readyRef.get() == null) {
            val cause = startErrRef.get()
            runCatching { fisRef.get()?.close() }
            runCatching { reqOutRef.get()?.close() }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { proc.destroyForcibly() }
            } else {
                runCatching { proc.destroy() }
            }
            handshakeThread.interrupt()
            close()
            if (cause is IOException) throw cause
            throw IOException(cause?.message ?: "erapdf startup timed out after ${STARTUP_TIMEOUT_MS}ms", cause)
        }
        resStream = fisRef.get()
        reqStream = reqOutRef.get()
    }

    fun sendCommand(cmd: Int, items: List<StProtocol.DataItem> = emptyList()): StProtocol.Response {
        val out = reqStream ?: throw IOException("erapdf process not started")
        val inp = resStream ?: throw IOException("erapdf process not started")
        StProtocol.writeRequest(out, cmd, items)
        return StProtocol.readResponse(inp)
    }

    /**
     * Opens a document by transferring a ParcelFileDescriptor over an abstract AF_UNIX socket (SCM_RIGHTS).
     */
    fun openWithFd(pfd: ParcelFileDescriptor, password: String): StProtocol.Response {
        val socketName = "asfara.fd.${Process.myPid()}.${seq.incrementAndGet()}"
        val server = LocalServerSocket(socketName)
        var senderError: Throwable? = null
        val senderThread = Thread({
            try {
                server.use { srv ->
                    srv.accept().use { client ->
                        client.setFileDescriptorsForSend(arrayOf(pfd.fileDescriptor))
                        client.outputStream.write('I'.code)
                        client.outputStream.flush()
                    }
                }
            } catch (t: Throwable) {
                senderError = t
            }
        }, "erapdf-fd-$socketName")
        senderThread.start()

        return try {
            sendCommand(
                StProtocol.CMD_REQ_OPEN,
                listOf(
                    StProtocol.DataItem.cString(socketName),
                    StProtocol.DataItem.IntItem(StProtocol.DOC_FORMAT_PDF),
                    StProtocol.DataItem.cString(""), // non-empty C string required by StProtocol
                    StProtocol.DataItem.IntItem(0),
                    StProtocol.DataItem.cString(password),
                ),
            )
        } finally {
            runCatching { server.close() }
            senderThread.join(1500)
            senderError?.let { Log.w(TAG, "FD sender warning", it) }
        }
    }

    override fun close() {
        val req = reqStream
        val res = resStream
        val proc = process
        reqStream = null
        resStream = null
        process = null
        if (req != null && res != null && proc != null &&
            runCatching { proc.exitValue(); false }.getOrDefault(true)
        ) {
            runCatching {
                StProtocol.writeRequest(req, StProtocol.CMD_REQ_QUIT, emptyList())
                StProtocol.readResponse(res)
            }
        }
        runCatching { req?.close() }
        runCatching { res?.close() }
        if (proc != null) {
            runCatching { proc.destroy() }
            val deadline = System.currentTimeMillis() + 500L
            while (System.currentTimeMillis() < deadline) {
                val exited = runCatching { proc.exitValue(); true }.getOrDefault(false)
                if (exited) break
                runCatching { Thread.sleep(25L) }
            }
            if (runCatching { proc.exitValue(); false }.getOrDefault(true)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching { proc.destroyForcibly() }
                } else {
                    runCatching { proc.destroy() }
                }
            }
        }
        runCatching { inFifo?.delete() }
        runCatching { outFifo?.delete() }
        inFifo = null
        outFifo = null
    }

    companion object {
        private const val TAG = "EraPdfProcess"
        private const val STARTUP_TIMEOUT_MS = 10_000L
        private val seq = AtomicInteger(0)

        fun ensureAnnotationFontFile(context: Context): File? {
            return runCatching {
                val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }
                val dest = File(fontsDir, "IBMPlexSansArabic-Regular.ttf")
                if (!dest.exists() || dest.length() < 10_000L) {
                    context.assets.open("fonts/IBMPlexSansArabic-Regular.ttf").use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                dest
            }.getOrNull()
        }
    }
}
