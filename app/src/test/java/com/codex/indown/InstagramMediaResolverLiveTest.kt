package com.codex.indown

import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class InstagramMediaResolverLiveTest {
    @Test
    fun downloadsLiveReel() = runBlocking {
        // shortcut: Gradle does not track this env var; use --rerun-tasks when changing it.
        val link = System.getenv("INDOWN_LIVE_REEL_URL")
        assumeTrue("Set INDOWN_LIVE_REEL_URL to run the network check", !link.isNullOrBlank())

        val resolved = InstagramMediaResolver().resolve(requireNotNull(link))
        assertEquals(listOf(MediaKind.Video), resolved.items.map { it.kind })
        downloadMp4(resolved.items.single(), File("build/outputs/live-check/reel.mp4"))
    }

    @Test
    fun downloadsSecondSlideOfLivePhotoVideoPost() = runBlocking {
        val link = System.getenv("INDOWN_LIVE_CAROUSEL_URL")
        assumeTrue("Set INDOWN_LIVE_CAROUSEL_URL to a photo followed by a video", !link.isNullOrBlank())

        val resolved = InstagramMediaResolver().resolve(requireNotNull(link))
        assertEquals(listOf(MediaKind.Image, MediaKind.Video), resolved.items.map { it.kind })
        downloadMp4(resolved.items[1], File("build/outputs/live-check/carousel-2.mp4"))
    }

    private fun downloadMp4(item: MediaItem, output: File) {
        val request = Request.Builder()
            .url(item.url)
            .header("User-Agent", InstagramUserAgent)
            .header("Accept", "image/*,video/*,*/*;q=0.8")
            .header("Referer", "https://www.instagram.com/")
            .build()

        InDownHttp.client.newCall(request).execute().use { response ->
            assertTrue("HTTP ${response.code}", response.isSuccessful)
            assertEquals("video/mp4", response.body?.contentType()?.let { "${it.type}/${it.subtype}" })
            val bytes = requireNotNull(response.body).bytes()
            assertTrue(bytes.size > 12)
            assertEquals("ftyp", bytes.copyOfRange(4, 8).toString(Charsets.US_ASCII))
            output.parentFile?.mkdirs()
            output.writeBytes(bytes)
            println("Verified ${bytes.size} video bytes: ${output.absolutePath}")
        }
    }
}
