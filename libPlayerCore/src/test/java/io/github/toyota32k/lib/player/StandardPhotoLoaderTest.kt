package io.github.toyota32k.lib.player

import io.github.toyota32k.lib.player.model.IMediaSource
import io.github.toyota32k.lib.player.model.Range
import io.github.toyota32k.lib.player.model.StandardPhotoLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

class StandardPhotoLoaderTest {
    private class Source(override val uri: String, override val type: String) : IMediaSource {
        override val id = uri
        override val name = uri
        override val trimming = Range.empty
        override val startPosition = AtomicLong(0)
    }

    /** サーバー上の GIF で "invalid uri" 例外が出て落ちていた問題の再発防止 */
    @Test
    fun gifIsLeftToDefaultLoaderRegardlessOfScheme() = runBlocking {
        for (uri in listOf("https://example.com/a.gif", "http://example.com/a.gif", "file:///sdcard/a.gif", "content://media/1")) {
            val info = StandardPhotoLoader().loadBitmap(Source(uri, "gif"))
            assertNotNull(uri, info)
            assertNull(uri, info!!.bitmap)
            assertFalse(uri, info.error)
        }
    }
}
