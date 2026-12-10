package com.codex.indown

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class InstagramMediaResolverTest {
    @Test
    fun resolveUsesDirectMediaImageWhenApiFailsAndMetadataIsCropped() = runBlocking {
        val shortcode = "DZO-swVvu8e"
        val mediaId = "3913340880676646686"
        val croppedPreviewUrl =
            "https://scontent.cdninstagram.com/v/t51.29350-15/preview.jpg?stp=c288.0.864.864a_dst-jpg_e35_s640x640"
        val directMediaUrl = "https://www.instagram.com/p/$shortcode/media/?size=l"
        val client = OkHttpClient.Builder()
            .addInterceptor(
                StaticHtmlInterceptor(
                    listOf(
                        StubResponse("www.instagram.com", "/p/$shortcode/") to StubPayload(
                            """
                                <html><head>
                                    <meta property="og:image" content="$croppedPreviewUrl">
                                </head></html>
                            """.trimIndent(),
                        ),
                        StubResponse("www.instagram.com", "/p/$shortcode/embed/") to StubPayload(
                            """
                                <html><head>
                                    <meta property="og:image" content="$croppedPreviewUrl">
                                </head></html>
                            """.trimIndent(),
                        ),
                        StubResponse("www.instagram.com", "/api/v1/media/$mediaId/info/") to StubPayload("<html></html>"),
                        StubResponse("www.instagram.com", "/p/$shortcode/media/") to StubPayload(
                            "image-bytes",
                            "image/jpeg",
                        ),
                    ),
                ),
            )
            .build()

        val resolved = InstagramMediaResolver(client).resolve("https://www.instagram.com/p/$shortcode/?igsh=test")

        assertEquals(listOf(MediaKind.Image), resolved.items.map { it.kind })
        assertEquals(listOf(directMediaUrl), resolved.items.map { it.url })
    }

    @Test
    fun resolveUsesApiImageCandidateThatMatchesOriginalRatio() = runBlocking {
        val shortcode = "DZO-swVvu8e"
        val mediaId = "3913340880676646686"
        val croppedPreviewUrl =
            "https://scontent.cdninstagram.com/v/t51.29350-15/preview.jpg?stp=c288.0.864.864a_dst-jpg_e35_s640x640"
        val wrongLargeUrl = "https://scontent.cdninstagram.com/v/t51.29350-15/wrong.jpg?stp=dst-jpg_e35_p1440x1440"
        val originalRatioUrl = "https://scontent.cdninstagram.com/v/t51.29350-15/original.jpg?stp=dst-jpg_e35_p1440x1800"
        val client = OkHttpClient.Builder()
            .addInterceptor(
                StaticHtmlInterceptor(
                    listOf(
                        StubResponse("www.instagram.com", "/p/$shortcode/") to StubPayload(
                            """
                                <html><head>
                                    <meta property="og:image" content="$croppedPreviewUrl">
                                </head></html>
                            """.trimIndent(),
                        ),
                        StubResponse("www.instagram.com", "/p/$shortcode/embed/") to StubPayload(
                            """
                                <html><head>
                                    <meta property="og:image" content="$croppedPreviewUrl">
                                </head></html>
                            """.trimIndent(),
                        ),
                        StubResponse("www.instagram.com", "/api/v1/media/$mediaId/info/") to StubPayload(
                            """
                                {
                                  "status": "ok",
                                  "items": [{
                                    "original_width": 1440,
                                    "original_height": 1800,
                                    "image_versions2": {
                                      "candidates": [
                                        {"url": "$croppedPreviewUrl", "width": 640, "height": 640},
                                        {"url": "$wrongLargeUrl", "width": 1440, "height": 1440},
                                        {"url": "$originalRatioUrl", "width": 1440, "height": 1800}
                                      ]
                                    }
                                  }]
                                }
                            """.trimIndent(),
                            "application/json; charset=utf-8",
                        ),
                    ),
                ),
            )
            .build()

        val resolved = InstagramMediaResolver(client).resolve("https://www.instagram.com/p/$shortcode/")

        assertEquals(listOf(MediaKind.Image), resolved.items.map { it.kind })
        assertEquals(listOf(originalRatioUrl), resolved.items.map { it.url })
    }

    @Test
    fun resolveUsesApiVideoCandidateWithLargestDimensions() = runBlocking {
        val shortcode = "DZO-swVvu8e"
        val mediaId = "3913340880676646686"
        val previewUrl = "https://scontent.cdninstagram.com/v/t51.29350-15/cover.jpg?stp=dst-jpg_e35_p1080x1920"
        val lowVideoUrl = "https://scontent.cdninstagram.com/v/t50.16885-16/low.mp4"
        val highVideoUrl = "https://scontent.cdninstagram.com/v/t50.16885-16/high.mp4"
        val client = OkHttpClient.Builder()
            .addInterceptor(
                StaticHtmlInterceptor(
                    listOf(
                        StubResponse("www.instagram.com", "/p/$shortcode/") to StubPayload("<html></html>"),
                        StubResponse("www.instagram.com", "/p/$shortcode/embed/") to StubPayload("<html></html>"),
                        StubResponse("www.instagram.com", "/api/v1/media/$mediaId/info/") to StubPayload(
                            """
                                {
                                  "status": "ok",
                                  "items": [{
                                    "image_versions2": {
                                      "candidates": [
                                        {"url": "$previewUrl", "width": 1080, "height": 1920}
                                      ]
                                    },
                                    "video_versions": [
                                      {"url": "$lowVideoUrl", "width": 640, "height": 360},
                                      {"url": "$highVideoUrl", "width": 1080, "height": 1920}
                                    ]
                                  }]
                                }
                            """.trimIndent(),
                            "application/json; charset=utf-8",
                        ),
                    ),
                ),
            )
            .build()

        val resolved = InstagramMediaResolver(client).resolve("https://www.instagram.com/p/$shortcode/")

        assertEquals(listOf(MediaKind.Video), resolved.items.map { it.kind })
        assertEquals(listOf(highVideoUrl), resolved.items.map { it.url })
        assertEquals(listOf(previewUrl), resolved.items.map { it.previewUrl })
    }

    @Test
    fun resolveUsesVideoMetadataFallbackWhenInstagramOnlyReturnsPreviewImage() = runBlocking {
        val shortcode = "DePFvNmREot"
        val instagramImageUrl = "https://scontent.cdninstagram.com/v/t51.29350-15/preview.jpg?stp=dst-jpg"
        val mirrorVideoUrl = "https://oginstagram.com/offload/$shortcode/1?v=2&exp=123&sig=test"
        val client = OkHttpClient.Builder()
            .addInterceptor(
                StaticHtmlInterceptor(
                    listOf(
                        StubResponse("www.instagram.com", "/reel/$shortcode/") to StubPayload(
                            """
                            <html><head>
                                <meta property="og:image" content="$instagramImageUrl">
                            </head></html>
                            """.trimIndent(),
                        ),
                        StubResponse("www.instagram.com", "/reel/$shortcode/embed/") to StubPayload(
                            """
                            <html><head>
                                <meta property="og:image" content="$instagramImageUrl">
                            </head></html>
                            """.trimIndent(),
                        ),
                        StubResponse("oginstagram.com", "/reel/$shortcode/") to StubPayload(
                            """
                            <html><head>
                                <meta property="og:type" content="video.other">
                                <meta property="og:video" content="${mirrorVideoUrl.replace("&", "&amp;")}">
                                <meta property="og:video:secure_url" content="${mirrorVideoUrl.replace("&", "&amp;")}">
                                <meta property="og:video:type" content="video/mp4">
                                <meta property="og:video:width" content="720">
                                <meta property="og:video:height" content="1280">
                            </head></html>
                            """.trimIndent(),
                        ),
                    ),
                ),
            )
            .build()

        for (path in listOf("reel", "reels")) {
            val resolved = InstagramMediaResolver(client).resolve(
                "https://www.instagram.com/$path/$shortcode/?xtok=MW5jYXlwNG43MDFlcw==",
            )

            assertEquals(listOf(MediaKind.Video), resolved.items.map { it.kind })
            assertEquals(listOf(mirrorVideoUrl), resolved.items.map { it.url })
        }
    }

    @Test
    fun resolveRejectsReelPreviewWhenVideoLookupFails() = runBlocking {
        val shortcode = "DePFvNmREot"
        val previewUrl = "https://scontent.cdninstagram.com/v/t15.5256-10/preview.jpg"
        val client = OkHttpClient.Builder()
            .addInterceptor(
                StaticHtmlInterceptor(
                    listOf(
                        StubResponse("www.instagram.com", "/reel/$shortcode/") to StubPayload(
                            """<html><head>
                                <meta property="og:title" content="Reel preview">
                                <meta property="og:image" content="$previewUrl">
                            </head></html>""",
                        ),
                        StubResponse("oginstagram.com", "/reel/$shortcode/") to StubPayload(
                            "<html><title>Private Site</title></html>",
                            statusCode = 401,
                        ),
                    ),
                ),
            )
            .build()

        for (path in listOf("reel", "reels")) {
            val failure = runCatching {
                InstagramMediaResolver(client).resolve(
                    "https://www.instagram.com/$path/$shortcode/?xtok=MW5jYXlwNG43MDFlcw==",
                )
            }.exceptionOrNull()

            assertTrue("Reel preview must not be offered as a photo: $path", failure is IOException)
            assertTrue(failure?.message.orEmpty().contains("원본 영상"))
        }
    }

    @Test
    fun resolveReturnsOnlyVideoForReelWithEmbeddedCover() = runBlocking {
        val shortcode = "DePFvNmREot"
        val previewUrl = "https://scontent.cdninstagram.com/v/t15.5256-10/preview.jpg"
        val videoUrl = "https://scontent.cdninstagram.com/v/t50.16885-16/reel.mp4"
        val client = OkHttpClient.Builder()
            .addInterceptor(
                StaticHtmlInterceptor(
                    listOf(
                        StubResponse("www.instagram.com", "/reel/$shortcode/") to StubPayload(
                            """<html><script type="application/json">
                                {"shortcode":"$shortcode","__typename":"GraphVideo",
                                 "video_url":"$videoUrl","display_url":"$previewUrl"}
                            </script></html>""",
                        ),
                    ),
                ),
            )
            .build()

        val resolved = InstagramMediaResolver(client).resolve("https://www.instagram.com/reel/$shortcode/")

        assertEquals(listOf(videoUrl), resolved.items.map { it.url })
        assertEquals(listOf(MediaKind.Video), resolved.items.map { it.kind })
        assertEquals(listOf(previewUrl), resolved.items.map { it.previewUrl })
    }

    @Test
    fun resolvePreservesPhotosAndVideosInCarouselPost() = runBlocking {
        val shortcode = "DZO-swVvu8e"
        val photoUrl = "https://scontent.cdninstagram.com/v/t51.29350-15/photo.jpg"
        val previewUrl = "https://scontent.cdninstagram.com/v/t15.5256-10/preview.jpg"
        val videoUrl = "https://scontent.cdninstagram.com/v/t50.16885-16/reel.mp4"
        val client = OkHttpClient.Builder()
            .addInterceptor(
                StaticHtmlInterceptor(
                    listOf(
                        StubResponse("www.instagram.com", "/p/$shortcode/") to StubPayload(
                            """<html><script type="application/json">
                                {"edge_sidecar_to_children":{"edges":[
                                    {"node":{"__typename":"GraphImage","display_url":"$photoUrl"}},
                                    {"node":{"__typename":"GraphVideo","video_url":"$videoUrl",
                                             "display_url":"$previewUrl"}}
                                ]}}
                            </script></html>""",
                        ),
                    ),
                ),
            )
            .build()

        val resolved = InstagramMediaResolver(client).resolve("https://www.instagram.com/p/$shortcode/")

        assertEquals(listOf(photoUrl, videoUrl), resolved.items.map { it.url })
        assertEquals(listOf(MediaKind.Image, MediaKind.Video), resolved.items.map { it.kind })
    }

    @Test
    fun resolveReadsCarouselVideoFlagWithoutGraphType() = runBlocking {
        val shortcode = "DgucKQaIPci"
        val photo = "https://scontent.cdninstagram.com/first.heic"
        val cover = "https://scontent.cdninstagram.com/cover.jpg"
        val video = "https://scontent.cdninstagram.com/second.mp4"
        val embed = """{"edge_sidecar_to_children":{"edges":[
            {"node":{"is_video":false,"display_url":"$photo"}},
            {"node":{"is_video":true,"display_url":"$cover","video_url":"$video"}}
        ]}}"""
        val client = OkHttpClient.Builder()
            .addInterceptor(StaticHtmlInterceptor(listOf(
                StubResponse("www.instagram.com", "/p/$shortcode/embed/") to StubPayload(embed),
            )))
            .build()

        val result = InstagramMediaResolver(client).resolve("https://www.instagram.com/p/$shortcode/?img_index=2")

        assertEquals(listOf(photo, video), result.items.map { it.url })
        assertEquals(listOf(MediaKind.Image, MediaKind.Video), result.items.map { it.kind })
        assertEquals(cover, result.items.last().previewUrl)
    }

    @Test
    fun resolveLooksUpSelectedCarouselSlideWhenInstagramHasNoVideo() = runBlocking {
        val shortcode = "DgucKQaIPci"
        val photo = "https://scontent.cdninstagram.com/first.jpg"
        val video = "https://oginstagram.com/offload/$shortcode/2?v=2&sig=test"
        val client = OkHttpClient.Builder()
            .addInterceptor(StaticHtmlInterceptor(listOf(
                StubResponse("www.instagram.com", "/p/$shortcode/embed/") to StubPayload(
                    """{"edge_sidecar_to_children":{"edges":[
                        {"node":{"is_video":false,"display_url":"$photo"}},
                        {"node":{"is_video":true,"display_url":"https://scontent.cdninstagram.com/cover.jpg"}}
                    ]}}""",
                ),
                StubResponse("oginstagram.com", "/p/$shortcode/2") to StubPayload(
                    """<meta property="og:video" content="https://oginstagram.com/offload/$shortcode/1?v=2">
                       <meta property="og:video" content="$video"><meta property="og:video:type" content="video/mp4">""",
                ),
            )))
            .build()

        val result = InstagramMediaResolver(client).resolve("https://www.instagram.com/p/$shortcode/?img_index=2&gwpx=test")

        assertEquals(listOf(photo, video), result.items.map { it.url })
        assertEquals(listOf(MediaKind.Image, MediaKind.Video), result.items.map { it.kind })
    }

    @Test
    fun resolveRejectsUntrustedOrImageOnlyMirrorMetadata() = runBlocking {
        val shortcode = "DePFvNmREot"
        val videoUrl = "https://oginstagram.com/offload/$shortcode/1?v=2&sig=test"
        val cases = listOf(
            videoUrl to "",
            videoUrl to "image/jpeg",
            "$videoUrl&thumbnail=1" to "video/mp4",
            videoUrl.replace("https://", "http://") to "video/mp4",
            videoUrl.replace("oginstagram.com", "oginstagram.com.evil.example") to "video/mp4",
            videoUrl.replace(shortcode, "OtherPost") to "video/mp4",
            "https://oginstagram.com/offload/$shortcode/avatar" to "video/mp4",
        )
        for ((url, type) in cases) {
            val client = OkHttpClient.Builder()
                .addInterceptor(
                    StaticHtmlInterceptor(
                        listOf(
                            StubResponse("oginstagram.com", "/reel/$shortcode/") to StubPayload(
                                """<meta property="og:video" content="$url">
                                   <meta property="og:video:type" content="$type">""",
                            ),
                        ),
                    ),
                )
                .build()

            val failure = runCatching {
                InstagramMediaResolver(client).resolve("https://www.instagram.com/reel/$shortcode/")
            }.exceptionOrNull()
            assertTrue("Must reject $url ($type)", failure is IOException)
        }
    }

    private class StaticHtmlInterceptor(
        private val payloadByRequest: List<Pair<StubResponse, StubPayload>>,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (request.url.host == "oginstagram.com") {
                assertEquals("TelegramBot (like TwitterBot)", request.header("User-Agent"))
            }
            val payload = payloadByRequest
                .firstOrNull { (stub, _) ->
                    request.url.host == stub.host && request.url.encodedPath == stub.encodedPath
                }
                ?.second
                ?: StubPayload("<html></html>")

            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(payload.statusCode)
                .message("OK")
                .header("Content-Type", payload.contentType)
                .body(payload.body.toResponseBody(payload.contentType.toMediaType()))
                .build()
        }
    }

    private data class StubPayload(
        val body: String,
        val contentType: String = "text/html; charset=utf-8",
        val statusCode: Int = 200,
    )

    private data class StubResponse(
        val host: String,
        val encodedPath: String,
    )
}
