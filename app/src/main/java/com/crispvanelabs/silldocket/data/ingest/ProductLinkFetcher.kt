package com.crispvanelabs.silldocket.data.ingest

import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.URI
import java.nio.charset.Charset
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.Locale
import java.util.concurrent.TimeUnit

class ProductLinkFetcher(
    dnsResolver: Dns = SafePublicDns,
    clientOverride: OkHttpClient? = null
) {

    private val client: OkHttpClient = clientOverride ?: OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .dns(dnsResolver)
        .followRedirects(false)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val reqUrl = chain.request().url
            if (!isSafeFetchTarget(reqUrl.toString())) {
                throw IOException("Blocked unsafe redirect target.")
            }
            // Defence in depth against DNS rebinding and IP-literal hosts (which never reach
            // the Dns callback): verify the peer address of the socket that was really opened.
            // Skipped when a system proxy terminates the connection.
            val connection = chain.connection()
            if (connection != null && connection.route().proxy.type() == Proxy.Type.DIRECT) {
                val peer = connection.socket().inetAddress
                if (peer == null || WishlistValidators.isBlockedIpAddress(peer)) {
                    throw IOException("Blocked unsafe connected IP address.")
                }
            }
            chain.proceed(chain.request())
        }
        .build()

    suspend fun fetchMetadata(
        rawUrl: String,
        fallbackTitle: String? = null
    ): ParsedProductMetadata = withContext(Dispatchers.IO) {
        // Strip tracking / click identifiers BEFORE the first request so they never leave the device.
        val cleanInputUrl = WishlistValidators.sanitizeTrackingParams(rawUrl.trim())
        if (!isSafeFetchTarget(cleanInputUrl)) {
            return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                url = cleanInputUrl,
                fallbackTitle = fallbackTitle,
                reason = "Only public http:// or https:// product links can be fetched."
            )
        }

        var currentUrl = cleanInputUrl
        try {
            var redirectsFollowed = 0
            while (redirectsFollowed <= MAX_REDIRECTS) {
                val request = Request.Builder()
                    .url(currentUrl)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-AU,en;q=0.9")
                    .get()
                    .build()

                // Suspends instead of blocking, and aborts the socket I/O as soon as the calling
                // coroutine is cancelled (e.g. the user dismisses the composer mid-fetch).
                client.newCall(request).awaitResponse().use { response ->

                    val statusCode = response.code
                    val locationHeader = response.header("Location")?.trim()

                    if (statusCode in REDIRECT_STATUS_CODES && !locationHeader.isNullOrEmpty()) {
                        if (redirectsFollowed >= MAX_REDIRECTS) {
                            return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                                url = WishlistValidators.sanitizeTrackingParams(currentUrl),
                                fallbackTitle = fallbackTitle,
                                reason = "This link redirected too many times (more than $MAX_REDIRECTS hops). Enter or confirm the product details manually below."
                            )
                        }
                        val nextUrl = resolveRedirectUrl(currentUrl, locationHeader)
                        if (nextUrl == null || !isSafeFetchTarget(nextUrl)) {
                            return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                                url = WishlistValidators.sanitizeTrackingParams(currentUrl),
                                fallbackTitle = fallbackTitle,
                                reason = "Blocked an unsafe redirect target. Enter or confirm the product details manually below."
                            )
                        }
                        currentUrl = nextUrl
                        redirectsFollowed++
                        return@use
                    }

                    val finalUrl = WishlistValidators.sanitizeTrackingParams(response.request.url.toString())

                    if (!response.isSuccessful) {
                        return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                            url = finalUrl,
                            fallbackTitle = fallbackTitle,
                            reason = buildHttpErrorNotice(statusCode)
                        )
                    }

                    val contentType = response.header("Content-Type")
                    if (!isSupportedHtmlContentType(contentType)) {
                        val mediaType = contentType?.substringBefore(';')?.trim().orEmpty().ifEmpty { "non-HTML content" }
                        return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                            url = finalUrl,
                            fallbackTitle = fallbackTitle,
                            reason = "This link points to $mediaType rather than a product webpage. Enter the product details manually below."
                        )
                    }

                    val body = response.body ?: return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                        url = finalUrl,
                        fallbackTitle = fallbackTitle,
                        reason = "Merchant returned an empty page. Enter the product details manually below."
                    )

                    // Cap HTML read to 2 MB to protect memory P90 limits
                    val source = body.source()
                    source.request(MAX_HTML_BYTES)
                    val htmlBytes = source.buffer.clone()
                        .readByteArray(minOf(source.buffer.size, MAX_HTML_BYTES))
                    val html = decodeHtmlBytes(htmlBytes, contentType)

                    return@withContext ProductHtmlParser.parseHtml(
                        html = html,
                        finalUrl = finalUrl,
                        fallbackTitle = fallbackTitle
                    )
                }
            }
            return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                url = WishlistValidators.sanitizeTrackingParams(currentUrl),
                fallbackTitle = fallbackTitle,
                reason = "This link redirected too many times (more than $MAX_REDIRECTS hops). Enter or confirm the product details manually below."
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // call.cancel() surfaces as an IOException: never swallow a cancellation as a "fallback".
            coroutineContext.ensureActive()
            return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                url = WishlistValidators.sanitizeTrackingParams(currentUrl),
                fallbackTitle = fallbackTitle,
                reason = "Could not reach the merchant page (offline or blocked). Tap Open Link in Browser below or enter the product details manually."
            )
        }
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isActive) return
                // OkHttp wraps a non-IO failure raised inside the call; keep cancellation intact.
                val cancellation = e.suppressed.firstOrNull { it is CancellationException }
                cont.resumeWithException(cancellation ?: e)

            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response)
                } else {
                    response.close()
                }
            }
        })
    }

    object SafePublicDns : Dns {

        override fun lookup(hostname: String): List<InetAddress> {
            if (WishlistValidators.isBlockedLocalHost(hostname)) {
                throw IOException("Blocked unsafe local host.")
            }
            val resolved = Dns.SYSTEM.lookup(hostname)
            if (resolved.isEmpty() || resolved.any { WishlistValidators.isBlockedIpAddress(it) }) {
                throw IOException("Blocked unsafe resolved IP address.")
            }
            return resolved
        }
    }

    companion object {
        private const val MAX_HTML_BYTES = 2L * 1024L * 1024L
        internal const val MAX_REDIRECTS = 5
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)

        internal fun buildHttpErrorNotice(statusCode: Int): String {
            return when (statusCode) {
                403, 429, 503 ->
                    "This merchant blocks automated background previews (HTTP $statusCode). Tap Open Link in Browser below to copy any missing details, or enter them manually."
                404, 410 ->
                    "Merchant page was not found (HTTP $statusCode). Check the link or enter the product details manually below."
                else ->
                    "Merchant returned HTTP $statusCode. Enter or confirm the product details manually below."
            }
        }

        /**
         * A fetch target must be acceptable to BOTH URL parsers involved (java.net.URI used by the
         * validators and OkHttp's HttpUrl used on the wire) so a parser differential cannot smuggle
         * a loopback / private host past the SSRF guard.
         */
        internal fun isSafeFetchTarget(url: String): Boolean {
            if (!WishlistValidators.isSafeWebUrl(url)) return false
            val parsed = url.trim().toHttpUrlOrNull() ?: return false
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
            return !WishlistValidators.isBlockedLocalHost(parsed.host)
        }

        private val metaCharsetRegex = Regex(
            """<meta[^>]{0,200}?charset\s*=\s*["']?\s*([a-zA-Z0-9_.:-]{2,40})""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Decodes merchant HTML honouring the declared charset (HTTP header first, then an early
         * `<meta charset>`), defaulting to UTF-8. Unknown or unsupported names fall back to UTF-8.
         */
        internal fun decodeHtmlBytes(bytes: ByteArray, contentTypeHeader: String?): String {
            fun lookup(name: String?): Charset? {
                val clean = name?.trim()?.trim('"', '\'')?.takeIf { it.isNotEmpty() } ?: return null
                return runCatching { Charset.forName(clean) }.getOrNull()
            }
            val headerCharset = contentTypeHeader
                ?.split(';')
                ?.drop(1)
                ?.map { it.trim() }
                ?.firstOrNull { it.startsWith("charset=", ignoreCase = true) }
                ?.substringAfter('=')
                .let(::lookup)
            val charset = headerCharset ?: run {
                val head = String(bytes, 0, minOf(bytes.size, META_SNIFF_BYTES), Charsets.ISO_8859_1)
                lookup(metaCharsetRegex.find(head)?.groupValues?.get(1))
            } ?: Charsets.UTF_8
            return String(bytes, charset)
        }

        private const val META_SNIFF_BYTES = 4096

        internal fun isSupportedHtmlContentType(contentType: String?): Boolean {
            val raw = contentType?.trim().orEmpty()
            if (raw.isEmpty()) return true
            val mediaType = raw.substringBefore(';').trim().lowercase(Locale.ROOT)
            return mediaType == "text/html" || mediaType == "application/xhtml+xml"
        }

        private fun resolveRedirectUrl(baseUrl: String, location: String): String? {
            return try {
                URI(baseUrl).resolve(location).toString()
            } catch (_: Exception) {
                null
            }
        }
    }
}
