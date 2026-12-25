package com.crispvanelabs.silldocket.data.ingest

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Audit regression tests for the on-device metadata fetcher. */
class ProductLinkFetcherHardeningTest {

    private fun stubClient(handler: (Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }

    private fun html(request: Request, body: String, contentType: String = "text/html; charset=utf-8"): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(200)
            .message("OK")
            .header("Content-Type", contentType)
            .body(body.toResponseBody(contentType.toMediaType()))
            .build()
    }

    private fun redirect(request: Request, location: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(302)
            .message("Found")
            .header("Location", location)
            .body("".toResponseBody("text/plain".toMediaType()))
            .build()
    }

    @Test
    fun trackingIdentifiersAreStrippedBeforeTheFirstRequestLeavesTheDevice() = runBlocking {
        val requested = CopyOnWriteArrayList<String>()
        val client = stubClient { request ->
            requested.add(request.url.toString())
            html(request, "<html><head><title>Desk Lamp</title></head></html>")
        }

        val result = ProductLinkFetcher(clientOverride = client).fetchMetadata(
            "https://shop.example.com/p/lamp?colour=black&utm_source=newsletter&fbclid=AbC123&gclid=XyZ"
        )

        assertEquals(listOf("https://shop.example.com/p/lamp?colour=black"), requested.toList())
        assertEquals("https://shop.example.com/p/lamp?colour=black", result.productUrl)
        assertEquals("Desk Lamp", result.title)
    }

    @Test
    fun redirectsToNonCanonicalLoopbackOrMetadataLiteralsAreNeverRequested() = runBlocking {
        listOf(
            "http://[0::1]:8080/admin",
            "http://[::ffff:7f00:1]/admin",
            "http://[::ffff:169.254.169.254]/latest/meta-data/",
            "http://0177.0.0.1/admin",
            "http://2130706433/admin",
            "http://localhost./admin",
            "https://shop.example.com@127.0.0.1/admin"
        ).forEach { target ->
            val requested = CopyOnWriteArrayList<String>()
            val client = stubClient { request ->
                requested.add(request.url.toString())
                redirect(request, target)
            }
            val result = ProductLinkFetcher(clientOverride = client)
                .fetchMetadata("https://short.example.com/item")

            assertEquals("only the first hop may be requested for $target", 1, requested.size)
            assertTrue(result.isPartialFallback)
            assertTrue(result.noticeMessage.orEmpty().contains("Blocked an unsafe redirect target"))
        }
    }

    @Test
    fun fetchTargetMustSatisfyBothUrlParsers() {
        assertTrue(ProductLinkFetcher.isSafeFetchTarget("https://www.example.com.au/item?id=1"))
        assertFalse(ProductLinkFetcher.isSafeFetchTarget("https://[::1]/"))
        assertFalse(ProductLinkFetcher.isSafeFetchTarget("http://[::ffff:10.0.0.1]/"))
        assertFalse(ProductLinkFetcher.isSafeFetchTarget("https://user@shop.example.com/"))
        assertFalse(ProductLinkFetcher.isSafeFetchTarget("ftp://shop.example.com/"))
        assertFalse(ProductLinkFetcher.isSafeFetchTarget("https://exa mple.com/"))
    }

    @Test
    fun declaredCharsetIsHonouredFromHeaderThenMetaThenUtf8() {
        val latin1 = "<html><head><title>Café Crème £5</title></head></html>".toByteArray(Charsets.ISO_8859_1)
        assertTrue(
            ProductLinkFetcher.decodeHtmlBytes(latin1, "text/html; charset=ISO-8859-1").contains("Café Crème £5")
        )

        val sjis = "<html><head><meta charset=\"Shift_JIS\"><title>日本語の商品</title></head></html>"
            .toByteArray(charset("Shift_JIS"))
        assertTrue(ProductLinkFetcher.decodeHtmlBytes(sjis, "text/html").contains("日本語の商品"))

        val utf8 = "<title>Ünïcödé ✓</title>".toByteArray(Charsets.UTF_8)
        assertTrue(ProductLinkFetcher.decodeHtmlBytes(utf8, null).contains("Ünïcödé ✓"))
        assertTrue(ProductLinkFetcher.decodeHtmlBytes(utf8, "text/html; charset=not-a-real-charset").contains("Ünïcödé ✓"))
    }

    @Test
    fun cancellingTheCallerAbortsTheHttpCallAndPropagatesCancellation() = runBlocking {
        val entered = CountDownLatch(1)
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .addInterceptor(Interceptor { chain ->
                entered.countDown()
                // Simulates a stalled merchant: wait until OkHttp reports the call as cancelled.
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (!chain.call().isCanceled() && System.nanoTime() < deadline) {
                    Thread.sleep(10)
                }
                throw java.io.IOException("Canceled")
            })
            .build()

        val startedAt = System.nanoTime()
        val deferred = async(Dispatchers.IO) {
            ProductLinkFetcher(clientOverride = client).fetchMetadata("https://slow.example.com/item")
        }
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        deferred.cancel()
        try {
            deferred.await()
            fail("A cancelled fetch must not return a fallback result")
        } catch (_: CancellationException) {
            // expected
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
        assertTrue("cancel must abort the blocking call promptly, took $elapsedMs ms", elapsedMs < 5_000)
    }
}
