package com.plantlens

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/*
 * 0.6 crashed on the phone with ClosedChannelException. It kept only the channel of a stream it had opened;
 * Android's memory cleanup later closed that stream, and the channel with it.
 */
class AssetPakTest {
    @Test fun recordsStillReadAfterEveryEarlierStreamHasBeenClosed() {
        // One record for plant 7, placed 5 bytes into the file the way an asset sits inside the APK.
        val pak = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(7).putInt(16).putInt(3).put(byteArrayOf(1, 2, 3)).array()
        val file = File.createTempFile("asset", ".pak").apply { writeBytes(ByteArray(5) + pak); deleteOnExit() }
        val opened = ArrayList<FileInputStream>()
        val reader = streamPak { FileInputStream(file).also { opened.add(it) } to 5L }
        opened.forEach { it.close() }           // what the phone's cleanup did
        assertArrayEquals(byteArrayOf(1, 2, 3), reader.record(7))
    }
}
