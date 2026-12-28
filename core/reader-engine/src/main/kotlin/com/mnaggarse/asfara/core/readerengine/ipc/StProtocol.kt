package com.mnaggarse.asfara.core.readerengine.ipc

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Wire-compatible protocol mirroring third_party/OpenReadEra/orebridge/include/StProtocol.h and StQueue.cpp.
 */
object StProtocol {
    const val CMD_MASK_CMD = 0x7F
    const val CMD_MASK_HAS_DATA = 0x80
    const val TYPE_MASK_TYPE = 0x7F
    const val TYPE_MASK_HAS_NEXT = 0x80

    const val TYPE_FIX_WORDS = 2
    const val TYPE_FIX_INT = 3
    const val TYPE_FIX_FLOAT = 4
    const val TYPE_ARRAY_POINTER = 5

    // Core commands
    const val CMD_NOTIF_READY = 1
    const val CMD_REQ_OPEN = 2
    const val CMD_RES_OPEN = 3
    const val CMD_REQ_QUIT = 4
    const val CMD_RES_QUIT = 5
    const val CMD_REQ_PAGE_INFO = 6
    const val CMD_RES_PAGE_INFO = 7
    const val CMD_REQ_PAGE = 8
    const val CMD_RES_PAGE = 9
    const val CMD_REQ_PAGE_RENDER = 10
    const val CMD_RES_PAGE_RENDER = 11
    const val CMD_REQ_PAGE_FREE = 12
    const val CMD_RES_PAGE_FREE = 13
    const val CMD_REQ_PAGE_TEXT = 14
    const val CMD_RES_PAGE_TEXT = 15
    const val CMD_REQ_OUTLINE = 16
    const val CMD_RES_OUTLINE = 17
    const val CMD_REQ_SET_CONFIG = 20
    const val CMD_RES_SET_CONFIG = 21
    const val CMD_REQ_SMART_CROP = 22
    const val CMD_RES_SMART_CROP = 23

    // Asfara extensions
    const val CMD_REQ_PDF_GET_ANNOTS = 94
    const val CMD_RES_PDF_GET_ANNOTS = 95
    const val CMD_REQ_PDF_ADD_ANNOT = 96
    const val CMD_RES_PDF_ADD_ANNOT = 97
    const val CMD_REQ_PDF_UPDATE_ANNOT = 98
    const val CMD_RES_PDF_UPDATE_ANNOT = 99
    const val CMD_REQ_PDF_DELETE_ANNOT = 100
    const val CMD_RES_PDF_DELETE_ANNOT = 101
    const val CMD_REQ_PDF_SAVE = 102
    const val CMD_RES_PDF_SAVE = 103
    const val CMD_REQ_PDF_META = 104
    const val CMD_RES_PDF_META = 105
    const val CMD_REQ_PDF_GET_DIRTY = 106
    const val CMD_RES_PDF_GET_DIRTY = 107
    const val CMD_REQ_PDF_SET_ANNOT_FONT = 108
    const val CMD_RES_PDF_SET_ANNOT_FONT = 109
    const val CMD_REQ_PDF_RENDER_CLEAN = 110
    const val CMD_RES_PDF_RENDER_CLEAN = 111

    // Results
    const val RES_OK = 0
    const val RES_UNKNOWN_CMD = 1
    const val RES_ILLEGAL_STATE = 2
    const val RES_BAD_REQ_DATA = 3
    const val RES_INTERNAL_ERROR = 4
    const val RES_MUPDF_PWD_WRONG = 251
    const val RES_MUPDF_PWD_NEED = 252
    const val RES_MUPDF_OOM = 253

    // Format & config keys (openreadera.h)
    const val DOC_FORMAT_PDF = 3
    const val CONFIG_CRE_FONT_COLOR = 105
    const val CONFIG_CRE_BACKGROUND_COLOR = 111
    const val CONFIG_MUPDF_INVERT_IMAGES = 200
    const val CONFIG_MUPDF_TWILIGHT_MODE = 202

    const val LINK_NONE = 0
    const val LINK_GOTO = 1
    const val LINK_URI = 2

    sealed class DataItem {
        data class IntItem(val value: Int) : DataItem()
        data class WordsItem(val w0: Int, val w1: Int) : DataItem()
        data class FloatItem(val value: Float) : DataItem()
        data class BytesItem(val bytes: ByteArray) : DataItem()

        companion object {
            fun cString(value: String): BytesItem {
                val utf8 = value.toByteArray(StandardCharsets.UTF_8)
                val nullTerminated = ByteArray(utf8.size + 1)
                System.arraycopy(utf8, 0, nullTerminated, 0, utf8.size)
                return BytesItem(nullTerminated)
            }

            fun floatArray(values: FloatArray): BytesItem {
                val bb = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
                values.forEach { bb.putFloat(it) }
                return BytesItem(bb.array())
            }
        }

        fun asCString(): String {
            if (this !is BytesItem || bytes.isEmpty()) return ""
            val end = bytes.indexOf(0.toByte()).let { if (it < 0) bytes.size else it }
            return String(bytes, 0, end, StandardCharsets.UTF_8)
        }

        fun asFloatArray(): FloatArray {
            if (this !is BytesItem || bytes.size < 4) return FloatArray(0)
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(bytes.size / 4) { bb.getFloat() }
        }
    }

    data class Response(
        val cmd: Int,
        val result: Int,
        val items: List<DataItem>,
    )

    fun writeRequest(out: OutputStream, cmd: Int, items: List<DataItem>) {
        val header = (cmd and CMD_MASK_CMD) or (if (items.isNotEmpty()) CMD_MASK_HAS_DATA else 0)
        out.write(header)

        val scratch = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
        for (i in items.indices) {
            val hasNext = if (i < items.lastIndex) TYPE_MASK_HAS_NEXT else 0
            val item = items[i]
            scratch.clear()
            when (item) {
                is DataItem.WordsItem -> {
                    scratch.put((TYPE_FIX_WORDS or hasNext).toByte())
                    val packed = (item.w0 and 0xFFFF) or ((item.w1 and 0xFFFF) shl 16)
                    scratch.putInt(packed)
                    out.write(scratch.array(), 0, 5)
                }
                is DataItem.IntItem -> {
                    scratch.put((TYPE_FIX_INT or hasNext).toByte())
                    scratch.putInt(item.value)
                    out.write(scratch.array(), 0, 5)
                }
                is DataItem.FloatItem -> {
                    scratch.put((TYPE_FIX_FLOAT or hasNext).toByte())
                    scratch.putFloat(item.value)
                    out.write(scratch.array(), 0, 5)
                }
                is DataItem.BytesItem -> {
                    scratch.put((TYPE_ARRAY_POINTER or hasNext).toByte())
                    scratch.putInt(item.bytes.size)
                    out.write(scratch.array(), 0, 5)
                    if (item.bytes.isNotEmpty()) {
                        out.write(item.bytes)
                    }
                }
            }
        }
        out.flush()
    }

    fun readResponse(input: InputStream): Response {
        val cmdByte = input.read()
        if (cmdByte < 0) throw EOFException("erapdf response stream closed")
        val cmd = cmdByte and CMD_MASK_CMD
        var hasData = (cmdByte and CMD_MASK_HAS_DATA) != 0

        val result = input.read()
        if (result < 0) throw EOFException("erapdf result byte missing")

        val items = mutableListOf<DataItem>()
        val hdr = ByteArray(5)
        val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)

        while (hasData) {
            readFully(input, hdr, 5)
            val typeByte = hdr[0].toInt() and 0xFF
            hasData = (typeByte and TYPE_MASK_HAS_NEXT) != 0
            val dtype = typeByte and TYPE_MASK_TYPE
            bb.position(1)
            val val32 = bb.getInt()
            when (dtype) {
                TYPE_FIX_WORDS -> items.add(DataItem.WordsItem(val32 and 0xFFFF, (val32 ushr 16) and 0xFFFF))
                TYPE_FIX_INT -> items.add(DataItem.IntItem(val32))
                TYPE_FIX_FLOAT -> items.add(DataItem.FloatItem(Float.fromBits(val32)))
                TYPE_ARRAY_POINTER -> {
                    if (val32 < 0 || val32 > 128 * 1024 * 1024) {
                        throw IllegalStateException("Invalid IPC payload length: $val32")
                    }
                    val buf = ByteArray(val32)
                    if (val32 > 0) readFully(input, buf, val32)
                    items.add(DataItem.BytesItem(buf))
                }
                else -> throw IllegalStateException("Unknown IPC data type: $dtype")
            }
        }
        return Response(cmd, result, items)
    }

    private fun readFully(input: InputStream, buf: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val n = input.read(buf, offset, length - offset)
            if (n < 0) throw EOFException("Unexpected EOF reading $length bytes (got $offset)")
            offset += n
        }
    }
}
