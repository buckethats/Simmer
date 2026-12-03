package com.example.data

import android.util.Log
import com.example.util.RecipeMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class FetchedSourceMetadata(
    val sourceUrl: String,
    val platform: String,
    val title: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val creator: String = "",
    val structuredJsonLd: String = "",
    val pageTextSnippet: String = "",
    val warningMessage: String? = null
)

class WebContentFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    suspend fun fetchMetadata(rawUrl: String): FetchedSourceMetadata = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        val platform = RecipeMath.detectPlatform(url)
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return@withContext FetchedSourceMetadata(
                sourceUrl = url,
                platform = platform,
                warningMessage = "Invalid URL format. Please include http:// or https://, or paste the recipe caption directly."
            )
        }

        // First check public oEmbed for YouTube / TikTok where available
        var oembedTitle = ""
        var oembedAuthor = ""
        var oembedThumb = ""
        if (platform == "youtube" || platform == "tiktok") {
            try {
                val encoded = URLEncoder.encode(url, "UTF-8")
                val oembedEndpoint = when (platform) {
                    "youtube" -> "https://www.youtube.com/oembed?url=$encoded&format=json"
                    "tiktok" -> "https://www.tiktok.com/oembed?url=$encoded"
                    else -> null
                }
                if (oembedEndpoint != null) {
                    val req = Request.Builder()
                        .url(oembedEndpoint)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/130.0 Mobile Safari/537.36")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            if (body.isNotBlank()) {
                                val json = JSONObject(body)
                                oembedTitle = json.optString("title", "")
                                oembedAuthor = json.optString("author_name", "")
                                oembedThumb = json.optString("thumbnail_url", "")
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("WebContentFetcher", "oEmbed lookup failed for $platform: ${e.message}")
            }
        }

        // Fetch page HTML for JSON-LD Recipe schema, OpenGraph tags, and body text
        try {
            val request = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()

            client.newCall(request).execute().use { response ->
                val code = response.code
                if (code == 404 || code == 410) {
                    return@withContext FetchedSourceMetadata(
                        sourceUrl = url,
                        platform = platform,
                        title = oembedTitle,
                        creator = oembedAuthor,
                        imageUrl = oembedThumb,
                        warningMessage = "This link returned HTTP $code (post or page may have been deleted). You can paste the caption or upload a screenshot instead."
                    )
                }
                if (code == 401 || code == 403 || code == 429) {
                    return@withContext FetchedSourceMetadata(
                        sourceUrl = url,
                        platform = platform,
                        title = oembedTitle,
                        creator = oembedAuthor,
                        imageUrl = oembedThumb,
                        warningMessage = "Access restricted by ${RecipeMath.platformDisplayName(platform)} (HTTP $code — private or login-walled). Paste the caption or upload a screenshot to extract."
                    )
                }

                val html = response.body?.string().orEmpty().take(350_000)
                if (html.isBlank()) {
                    return@withContext FetchedSourceMetadata(
                        sourceUrl = url,
                        platform = platform,
                        title = oembedTitle,
                        creator = oembedAuthor,
                        imageUrl = oembedThumb,
                        warningMessage = if (oembedTitle.isBlank()) "No readable content returned from link. Paste the caption or upload a screenshot." else null
                    )
                }

                val ogTitle = extractMetaContent(html, "og:title")
                    ?: extractMetaContent(html, "twitter:title")
                    ?: extractHtmlTitle(html)
                    ?: ""
                val ogDesc = extractMetaContent(html, "og:description")
                    ?: extractMetaContent(html, "description")
                    ?: extractMetaContent(html, "twitter:description")
                    ?: ""
                val ogImage = extractMetaContent(html, "og:image")
                    ?: extractMetaContent(html, "twitter:image")
                    ?: ""
                val author = extractMetaContent(html, "author")
                    ?: extractMetaContent(html, "article:author")
                    ?: ""

                val recipeJsonLd = extractRecipeJsonLd(html)
                val cleanBodyText = stripHtmlToText(html).take(6500)

                val finalTitle = oembedTitle.ifBlank { ogTitle }
                val finalAuthor = oembedAuthor.ifBlank { author }
                val finalImage = oembedThumb.ifBlank { ogImage }

                val isSocialLimited = platform in listOf("tiktok", "instagram", "facebook") &&
                    recipeJsonLd.isBlank() &&
                    ogDesc.length < 40 &&
                    finalTitle.length < 30

                return@withContext FetchedSourceMetadata(
                    sourceUrl = url,
                    platform = platform,
                    title = finalTitle,
                    description = ogDesc,
                    imageUrl = finalImage,
                    creator = finalAuthor,
                    structuredJsonLd = recipeJsonLd,
                    pageTextSnippet = cleanBodyText,
                    warningMessage = if (isSocialLimited) {
                        "${RecipeMath.platformDisplayName(platform)} limits automated video/caption access. Paste the post caption or upload a screenshot/video clip below for complete extraction."
                    } else null
                )
            }
        } catch (e: Exception) {
            Log.w("WebContentFetcher", "Failed fetching URL $url", e)
            return@withContext FetchedSourceMetadata(
                sourceUrl = url,
                platform = platform,
                title = oembedTitle,
                creator = oembedAuthor,
                imageUrl = oembedThumb,
                warningMessage = "Could not load page (${e.localizedMessage ?: "network error"}). Your URL is preserved—you can retry or paste the recipe caption."
            )
        }
    }

    private fun extractHtmlTitle(html: String): String? {
        val match = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
        return match?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)?.trim()
    }

    private fun extractMetaContent(html: String, key: String): String? {
        val escaped = Regex.escape(key)
        val pattern1 = Regex(
            """<meta[^>]+(?:property|name)\s*=\s*["']$escaped["'][^>]+content\s*=\s*["']([^"']*)["']""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val pattern2 = Regex(
            """<meta[^>]+content\s*=\s*["']([^"']*)["'][^>]+(?:property|name)\s*=\s*["']$escaped["']""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val raw = pattern1.find(html)?.groupValues?.getOrNull(1)
            ?: pattern2.find(html)?.groupValues?.getOrNull(1)
        return raw?.let(::decodeHtmlEntities)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun extractRecipeJsonLd(html: String): String {
        val scriptRegex = Regex(
            """<script[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val candidates = mutableListOf<String>()
        scriptRegex.findAll(html).forEach { match ->
            val rawJson = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (rawJson.contains("Recipe", ignoreCase = true) || rawJson.contains("recipeIngredient", ignoreCase = true)) {
                val found = findRecipeNode(rawJson)
                if (found != null) {
                    candidates.add(found)
                }
            }
        }
        return candidates.firstOrNull().orEmpty().take(7000)
    }

    private fun findRecipeNode(rawJson: String): String? {
        return try {
            val trimmed = rawJson.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (isRecipeObject(obj)) return obj.toString()
                }
                null
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                if (isRecipeObject(obj)) return obj.toString()
                val graph = obj.optJSONArray("@graph")
                if (graph != null) {
                    for (i in 0 until graph.length()) {
                        val node = graph.optJSONObject(i) ?: continue
                        if (isRecipeObject(node)) return node.toString()
                    }
                }
                null
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun isRecipeObject(obj: JSONObject): Boolean {
        val typeVal = obj.opt("@type")
        return when (typeVal) {
            is String -> typeVal.equals("Recipe", ignoreCase = true)
            is JSONArray -> (0 until typeVal.length()).any {
                typeVal.optString(it).equals("Recipe", ignoreCase = true)
            }
            else -> obj.has("recipeIngredient") || obj.has("recipeInstructions")
        }
    }

    private fun stripHtmlToText(html: String): String {
        return html
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<[^>]+>"), " ")
            .let(::decodeHtmlEntities)
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }
}
