package com.crispvanelabs.silldocket.data.ingest

import com.crispvanelabs.silldocket.domain.model.WishlistValidators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class ProductLinkFetcher {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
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
        val cleanUrl = rawUrl.trim()
        if (!WishlistValidators.isSafeWebUrl(cleanUrl)) {
            return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                url = cleanUrl,
                fallbackTitle = fallbackTitle,
                reason = "Only public http:// or https:// product links can be fetched."
            )
        }

        try {
            val request = Request.Builder()
                .url(cleanUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-AU,en;q=0.9")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                if (!response.isSuccessful) {
                    return@withContext ProductHtmlParser.buildOfflineOrErrorFallback(
                        url = finalUrl,
                        fallbackTitle = fallbackTitle,
                        reason = "Merchant returned HTTP ${response.code}. Enter or confirm the product details manually below."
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

                ProductHtmlParser.parseHtml(
                    html = html,
                    finalUrl = finalUrl,
                    fallbackTitle = fallbackTitle
                )
            }
        } catch (_: Exception) {
            ProductHtmlParser.buildOfflineOrErrorFallback(
                url = cleanUrl,
                fallbackTitle = fallbackTitle,
                reason = "Could not reach the merchant page (offline or blocked). You can still save the post manually below."
            )
        }
    }

    companion object {
        private const val MAX_HTML_BYTES = 2L * 1024L * 1024L
    }
}
