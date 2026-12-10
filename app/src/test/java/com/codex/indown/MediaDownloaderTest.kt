package com.codex.indown

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDownloaderTest {
    @Test
    fun videoDownloadRejectsImagesAndErrorPages() {
        val item = MediaItem("https://oginstagram.com/offload/DePFvNmREot/1", MediaKind.Video, "mirror")

        assertTrue(isMediaResponse("video/mp4", item))
        assertTrue(isMediaResponse("application/octet-stream", item))
        assertFalse(isMediaResponse("image/jpeg", item))
        assertFalse(isMediaResponse("image/webp", item))
        assertFalse(isMediaResponse("text/html", item))
        assertFalse(isMediaResponse("application/json", item))
        assertTrue(isMediaResponse("image/jpeg", item.copy(kind = MediaKind.Image)))
    }
}
