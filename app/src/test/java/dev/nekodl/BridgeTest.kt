package dev.nekodl

import org.junit.Assert.assertEquals
import org.junit.Test

class BridgeTest {
    @Test fun nativeLibraryRejectsCleartextBeforeOpeningStorage() {
        val code = NativeEngine.run("http://example.org/video.mp4", object : TransferSink {
            override fun open(kind: Int): Int = error("unexpected storage access")
            override fun progress(bytes: Long, total: Long): Boolean = error("unexpected progress")
        })
        assertEquals(1, code)
    }
}
