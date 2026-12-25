package com.crispvanelabs.silldocket.data.ingest

import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.InetAddress
import java.net.URI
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
            val reqUrl = chain.request().url.toString()
            if (!WishlistValidators.isSafeWebUrl(reqUrl)) {
                throw IOException("Blocked unsafe redirect target.")
            }
            chain.proceed(chain.request())
        }
        .build()

    suspend fun fetchMetadata(
        rawUrl: String,
        fallbackTitle: String? = null
    ): ParsedProductMetadata = withContext(Dispatchers.IO) {
        val cleanInputUrl = rawUrl.trim()
        if (!WishlistValidators.isSafeWebUrl(cleanInputUrl)) {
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

                client.newCall(request).execute().use { response ->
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
                        if (nextUrl == null || !WishlistValidators.isSafeWebUrl(nextUrl)) {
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
                    val html = source.buffer.clone().readUtf8(minOf(source.buffer.size, MAX_HTML_BYTES))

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
            return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                url = WishlistValidators.sanitizeTrackingParams(currentUrl),
                fallbackTitle = fallbackTitle,
                reason = "Could not reach the merchant page (offline or blocked). Tap Open Link in Browser below or enter the product details manually."
            )
        }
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
