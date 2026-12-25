package com.crispvanelabs.silldocket.data.ingest

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductLinkFetcherTest {

    private fun buildStubClient(handler: (okhttp3.Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }

    @Test
    fun followsEbayRedirectSanitizesTrackingParamsAndMapsHttp403ToFriendlyFallback() = runBlocking {
        val client = buildStubClient { request ->
            when (request.url.toString()) {
                "https://ebay.io/m/WL0BDa" -> Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_2)
                    .code(301)
                    .message("Moved Permanently")
                    .header(
                        "Location",
                        "https://www.ebay.com.au/itm/237262829828?var=&mkevt=1&mkcid=16&mkrid=705-154756-20017-0&sssrc=4429486&ssuid=q_5a0z6drf6&ssspo=75H-tU2cTta&stype=1&widget_ver=artemis&media=COPY"
                    )
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()

                else -> Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_2)
                    .code(403)
                    .message("Forbidden")
                    .header("Content-Type", "text/html")
                    .body("<title>Error Page | eBay</title>".toResponseBody("text/html".toMediaType()))
                    .build()
            }
        }

        val fetcher = ProductLinkFetcher(clientOverride = client)
        val result = fetcher.fetchMetadata("https://ebay.io/m/WL0BDa")

        assertEquals("https://www.ebay.com.au/itm/237262829828", result.productUrl)
        assertEquals("eBay", result.merchantName)
        assertEquals("AUD", result.currencyCode)
        assertTrue(result.isPartialFallback)
        assertTrue(result.noticeMessage.orEmpty().contains("blocks automated background previews"))
        assertTrue(result.noticeMessage.orEmpty().contains("HTTP 403"))
        assertTrue(result.noticeMessage.orEmpty().contains("Open Link in Browser"))
    }

    @Test
    fun blocksRedirectToPrivateRfc1918Host() = runBlocking {
        val client = buildStubClient { request ->
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_2)
                .code(302)
                .message("Found")
                .header("Location", "http://172.16.0.10/internal-admin")
                .body("".toResponseBody("text/plain".toMediaType()))
                .build()
        }

        val fetcher = ProductLinkFetcher(clientOverride = client)
        val result = fetcher.fetchMetadata("https://short.example.com/item")

        assertEquals("https://short.example.com/item", result.productUrl)
        assertTrue(result.isPartialFallback)
        assertTrue(result.noticeMessage.orEmpty().contains("Blocked an unsafe redirect target"))
    }

    @Test
    fun capsRedirectChainsAtFiveHops() = runBlocking {
        var hop = 0
        val client = buildStubClient { request ->
            hop++
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_2)
                .code(302)
                .message("Found")
                .header("Location", "https://shop.example.com/hop/$hop")
                .body("".toResponseBody("text/plain".toMediaType()))
                .build()
        }

        val fetcher = ProductLinkFetcher(clientOverride = client)
        val result = fetcher.fetchMetadata("https://shop.example.com/start")

        assertEquals(ProductLinkFetcher.MAX_REDIRECTS + 1, hop)
        assertTrue(result.isPartialFallback)
        assertTrue(result.noticeMessage.orEmpty().contains("redirected too many times"))
    }

    @Test
    fun rejectsNonHtmlBinaryContentTypesWithoutParsingBody() = runBlocking {
        val client = buildStubClient { request ->
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_2)
                .code(200)
                .message("OK")
                .header("Content-Type", "application/pdf")
                .body("%PDF-1.7 binary".toResponseBody("application/pdf".toMediaType()))
                .build()
        }

        val fetcher = ProductLinkFetcher(clientOverride = client)
        val result = fetcher.fetchMetadata("https://shop.example.com/brochure.pdf")

        assertTrue(result.isPartialFallback)
        assertTrue(result.noticeMessage.orEmpty().contains("application/pdf"))
    }

    @Test
    fun rethrowsCancellationExceptionInsteadOfSwallowingIt() {
        val client = buildStubClient { _ ->
            throw CancellationException("Cancelled by caller")
        }
        val fetcher = ProductLinkFetcher(clientOverride = client)

        var caughtCancellation = false
        try {
            runBlocking {
                fetcher.fetchMetadata("https://shop.example.com/item")
            }
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertTrue(caughtCancellation)
    }

    @Test
    fun validatesHtmlContentTypesCorrectly() {
        assertTrue(ProductLinkFetcher.isSupportedHtmlContentType("text/html; charset=UTF-8"))
        assertTrue(ProductLinkFetcher.isSupportedHtmlContentType("application/xhtml+xml"))
        assertTrue(ProductLinkFetcher.isSupportedHtmlContentType(null))
        assertFalse(ProductLinkFetcher.isSupportedHtmlContentType("application/pdf"))
        assertFalse(ProductLinkFetcher.isSupportedHtmlContentType("application/octet-stream"))
        assertFalse(ProductLinkFetcher.isSupportedHtmlContentType("image/png"))
    }
}
