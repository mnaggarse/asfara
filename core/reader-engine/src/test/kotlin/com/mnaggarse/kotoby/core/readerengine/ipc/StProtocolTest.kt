package com.mnaggarse.kotoby.core.readerengine.ipc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class StProtocolTest {

    @Test
    fun writeAndReadResponse_roundTripsAllDataTypes() {
        val out = ByteArrayOutputStream()
        val items = listOf(
            StProtocol.DataItem.IntItem(42),
            StProtocol.DataItem.WordsItem(1, 317),
            StProtocol.DataItem.FloatItem(3.5f),
            StProtocol.DataItem.cString("مرحبا Kotoby"),
            StProtocol.DataItem.floatArray(floatArrayOf(0.1f, 0.25f, 0.9f)),
        )

        // Frame as a response packet (cmd | hasData, result byte, then items).
        val reqBytes = ByteArrayOutputStream().also {
            StProtocol.writeRequest(it, StProtocol.CMD_RES_PDF_GET_ANNOTS, items)
        }.toByteArray()
        out.write(reqBytes[0].toInt())
        out.write(StProtocol.RES_OK)
        out.write(reqBytes, 1, reqBytes.size - 1)

        val response = StProtocol.readResponse(ByteArrayInputStream(out.toByteArray()))
        assertEquals(StProtocol.CMD_RES_PDF_GET_ANNOTS, response.cmd)
        assertEquals(StProtocol.RES_OK, response.result)
        assertEquals(5, response.items.size)

        assertEquals(42, (response.items[0] as StProtocol.DataItem.IntItem).value)
        val w = response.items[1] as StProtocol.DataItem.WordsItem
        assertEquals(1, w.w0)
        assertEquals(317, w.w1)
        assertEquals(3.5f, (response.items[2] as StProtocol.DataItem.FloatItem).value, 0.0001f)
        assertEquals("مرحبا Kotoby", response.items[3].asCString())
        assertArrayEquals(floatArrayOf(0.1f, 0.25f, 0.9f), response.items[4].asFloatArray(), 0.0001f)
    }

    @Test
    fun writeEmptyCommand_setsNoHasDataBit() {
        val out = ByteArrayOutputStream()
        StProtocol.writeRequest(out, StProtocol.CMD_REQ_QUIT, emptyList())
        val raw = out.toByteArray()
        assertEquals(1, raw.size)
        assertEquals(StProtocol.CMD_REQ_QUIT, raw[0].toInt() and 0xFF)
        assertTrue((raw[0].toInt() and StProtocol.CMD_MASK_HAS_DATA) == 0)
    }
}
