package com.crispvanelabs.silldocket.data.blogger

import com.crispvanelabs.silldocket.domain.model.WishlistPost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit

data class BloggerBlogSummary(
    val id: String,
    val name: String,
    val url: String
)

data class BloggerTokenResult(
    val accessToken: String,
    val refreshToken: String?,
    val expiresInSeconds: Long
)

data class BloggerDraftSyncResult(
    val bloggerPostId: String,
    val bloggerBlogId: String,
    val dashboardUrl: String
)

/**
 * Pure OAuth 2.0 PKCE + Blogger API v3 Draft-Only client.
 * Strictly creates/updates private drafts (isDraft=true) and never publishes live posts.
 */
class BloggerApiV3Client {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun exchangeAuthorizationCode(
        clientId: String,
        authCode: String,
        codeVerifier: String
    ): Result<BloggerTokenResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("code", authCode.trim())
                .add("code_verifier", codeVerifier)
                .add("grant_type", "authorization_code")
                .add("redirect_uri", REDIRECT_URI)
                .build()

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("OAuth token exchange failed (HTTP ${response.code}).")
                }
                val json = JSONObject(raw)
                BloggerTokenResult(
                    accessToken = json.getString("access_token"),
                    refreshToken = json.optString("refresh_token").ifBlank { null },
                    expiresInSeconds = json.optLong("expires_in", 3600L)
                )
            }
        }
    }

    suspend fun refreshAccessToken(
        clientId: String,
        refreshToken: String
    ): Result<BloggerTokenResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("refresh_token", refreshToken)
                .add("grant_type", "refresh_token")
                .build()

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("OAuth token refresh failed (HTTP ${response.code}).")
                }
                val json = JSONObject(raw)
                BloggerTokenResult(
                    accessToken = json.getString("access_token"),
                    refreshToken = null,
                    expiresInSeconds = json.optLong("expires_in", 3600L)
                )
            }
        }
    }

    suspend fun listUserBlogs(accessToken: String): Result<List<BloggerBlogSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$BLOGGER_API_BASE/users/self/blogs")
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        error("Unable to fetch Blogger blogs (HTTP ${response.code}).")
                    }
                    val root = JSONObject(raw)
                    val items = root.optJSONArray("items") ?: return@use emptyList()
                    val blogs = mutableListOf<BloggerBlogSummary>()
                    for (i in 0 until items.length()) {
                        val obj = items.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        val name = obj.optString("name").trim()
                        val url = obj.optString("url").trim()
                        if (id.isNotEmpty()) {
                            blogs.add(BloggerBlogSummary(id = id, name = name.ifEmpty { id }, url = url))
                        }
                    }
                    blogs
                }
            }
        }

    suspend fun upsertDraftPost(
        accessToken: String,
        blogId: String,
        post: WishlistPost
    ): Result<BloggerDraftSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            val payloadJson = buildDraftPostPayload(post).toString()
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val existingBloggerPostId = post.bloggerPostId?.takeIf {
                it.isNotBlank() && post.bloggerBlogId == blogId
            }

            val request = if (existingBloggerPostId != null) {
                Request.Builder()
                    .url("$BLOGGER_API_BASE/blogs/$blogId/posts/$existingBloggerPostId?isDraft=true")
                    .header("Authorization", "Bearer $accessToken")
                    .put(payloadJson.toRequestBody(mediaType))
                    .build()
            } else {
                Request.Builder()
                    .url("$BLOGGER_API_BASE/blogs/$blogId/posts?isDraft=true")
                    .header("Authorization", "Bearer $accessToken")
                    .post(payloadJson.toRequestBody(mediaType))
                    .build()
            }

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Blogger draft sync failed (HTTP ${response.code}).")
                }
                val respObj = JSONObject(raw)
                val syncedId = respObj.getString("id")
                BloggerDraftSyncResult(
                    bloggerPostId = syncedId,
                    bloggerBlogId = blogId,
                    dashboardUrl = dashboardUrlForBlog(blogId)
                )
            }
        }
    }

    companion object {
        const val REDIRECT_URI = "com.crispvanelabs.silldocket://oauth2redirect"
        const val BLOGGER_SCOPE = "https://www.googleapis.com/auth/blogger"
        private const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val BLOGGER_API_BASE = "https://www.googleapis.com/blogger/v3"

        fun dashboardUrlForBlog(blogId: String): String {
            return "https://www.blogger.com/blog/posts/$blogId"
        }

        fun generateCodeVerifier(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun generateStateToken(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun computeS256CodeChallenge(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }

        fun buildAuthorizeUrl(
            clientId: String,
            codeChallenge: String,
            state: String
        ): String {
            fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
            return "$AUTH_ENDPOINT?" +
                "client_id=${enc(clientId.trim())}" +
                "&redirect_uri=${enc(REDIRECT_URI)}" +
                "&response_type=code" +
                "&scope=${enc(BLOGGER_SCOPE)}" +
                "&code_challenge=${enc(codeChallenge)}" +
                "&code_challenge_method=S256" +
                "&state=${enc(state)}" +
                "&access_type=offline"
        }

        fun buildDraftPostPayload(post: WishlistPost): JSONObject {
            val obj = JSONObject()
            obj.put("kind", "blogger#post")
            obj.put("title", post.title)
            obj.put("content", BloggerHtmlCodec.toBloggerHtml(post))
            if (post.tags.isNotEmpty()) {
                val labels = JSONArray()
                post.tags.forEach { labels.put(it) }
                obj.put("labels", labels)
            }
            return obj
        }
    }
}
