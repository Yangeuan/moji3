package com.example.domain

import com.example.data.model.ConversationSource
import com.example.data.model.ParsedConversation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Typed exception indicating a link hit login verification, Cloudflare, or JS-only dynamic rendering,
 * enabling ImportScreen to present one-tap fallback actions (Screenshot / Paste).
 */
class LinkNeedsFallbackException(message: String) : IllegalStateException(message)

/**
 * Fetches and extracts readable conversation transcripts from shared web links
 * (ChatGPT share links, DeepSeek share links, Claude/Kimi/web articles).
 * Includes strict URL scheme, pre-request & post-redirect private-network SSRF validation.
 */
object ConversationLinkFetcher {

    private val urlRegex = Regex("""https?://[^\s<>"{}|\\^\[\]`'）)】》]+""", RegexOption.IGNORE_CASE)

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Extracts the first HTTP/HTTPS URL from arbitrary text (such as a phone share blurb).
     */
    fun extractFirstUrl(text: String): String? {
        val match = urlRegex.find(text) ?: return null
        return match.value.trimEnd('.', ',', ';', '!', '?', ')', ']', '。', '，', '！', '？')
    }

    /**
     * Returns true if the input text is predominantly a single URL (or short share blurb + URL).
     */
    fun isPrimarilyLinkText(text: String): Boolean {
        val trimmed = text.trim()
        val url = extractFirstUrl(trimmed) ?: return false
        val remainder = trimmed.replace(url, "").trim()
        return remainder.length <= 80
    }

    suspend fun fetchConversationFromUrl(rawInput: String): Result<ParsedConversation> =
        withContext(Dispatchers.IO) {
            try {
                val extractedUrl = extractFirstUrl(rawInput.trim())
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("未识别到有效的 http/https 链接，请粘贴完整的分享网址。")
                    )

                val parsedUrl = extractedUrl.toHttpUrlOrNull()
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("链接格式无效，请检查后重试。")
                    )

                if (parsedUrl.scheme != "http" && parsedUrl.scheme != "https") {
                    return@withContext Result.failure(
                        IllegalArgumentException("仅支持 http 或 https 对话分享链接。")
                    )
                }

                if (isBlockedHost(parsedUrl.host)) {
                    return@withContext Result.failure(
                        IllegalArgumentException("出于安全限制，暂不支持访问局域网或本机地址。")
                    )
                }

                val request = Request.Builder()
                    .url(parsedUrl)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "text/html,application/json,text/plain;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .build()

                client.newCall(request).execute().use { response ->
                    // Post-redirect SSRF check: reject if redirect landed on private/local host
                    val finalHost = response.request.url.host
                    if (isBlockedHost(finalHost)) {
                        return@withContext Result.failure(
                            IllegalArgumentException("链接重定向至受限内网地址，已自动拦截。")
                        )
                    }

                    if (!response.isSuccessful) {
                        val code = response.code
                        return@withContext if (code == 401 || code == 403 || code == 429) {
                            Result.failure(
                                LinkNeedsFallbackException(
                                    "该分享页开启了登录校验或防抓取验证（HTTP $code）。你可以一键切换「截图识图」或「粘贴正文」直接提炼。"
                                )
                            )
                        } else {
                            Result.failure(
                                IllegalStateException("无法打开该链接（HTTP $code），请确认链接已设为「公开可分享」后重试。")
                            )
                        }
                    }

                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    val bodyBytes = response.body?.bytes()
                        ?: return@withContext Result.failure(IllegalStateException("网页返回为空，无法提取对话。"))
                    val limitedText = String(
                        bodyBytes,
                        0,
                        bodyBytes.size.coerceAtMost(1_500_000),
                        Charsets.UTF_8
                    )

                    val detectedSource = ConversationParser.detectSource(
                        text = "$extractedUrl\n${limitedText.take(4000)}",
                        fileName = finalHost
                    )

                    // 1. Direct JSON / Markdown / Plain text response
                    if (contentType.contains("json") || contentType.contains("text/plain") || contentType.contains("markdown")) {
                        val parsed = ConversationParser.parseContent(limitedText, finalHost).firstOrNull()
                        if (parsed != null && parsed.transcript.trim().length >= 25) {
                            return@withContext Result.success(
                                parsed.copy(
                                    source = if (parsed.source != ConversationSource.OTHER) parsed.source else detectedSource
                                )
                            )
                        }
                    }

                    // 2. Embedded structured conversation JSON (__NEXT_DATA__ / __INITIAL_STATE__ / JSON-LD)
                    val embedded = tryExtractEmbeddedConversationJson(limitedText, detectedSource)
                    if (embedded != null && embedded.transcript.trim().length >= 30) {
                        return@withContext Result.success(embedded)
                    }

                    // 3. Fallback: prefer <article>/<main> semantic region + title + OpenGraph metadata
                    val title = extractHtmlTitle(limitedText).ifBlank {
                        when (detectedSource) {
                            ConversationSource.CHATGPT -> "ChatGPT 分享对话"
                            ConversationSource.DEEPSEEK -> "DeepSeek 分享对话"
                            ConversationSource.OTHER -> "网页导入研习笔记"
                        }
                    }
                    val ogDescription = extractMetaContent(limitedText, "og:description")
                        .ifBlank { extractMetaContent(limitedText, "description") }
                    val primaryHtml = extractPrimaryArticleRegion(limitedText) ?: limitedText
                    val cleanBody = ConversationParser.cleanTranscriptNoise(stripHtmlToReadableText(primaryHtml))

                    val mergedContent = buildString {
                        if (title.isNotBlank()) appendLine("# $title")
                        if (ogDescription.isNotBlank() && !cleanBody.contains(ogDescription.take(30))) {
                            appendLine(ogDescription)
                            appendLine()
                        }
                        if (cleanBody.isNotBlank()) append(cleanBody.take(18_000))
                    }.trim()

                    if (looksLikeJsGateOrTooShort(mergedContent)) {
                        return@withContext Result.failure(
                            LinkNeedsFallbackException(
                                "该分享链接采用了动态前端渲染或人机校验，无法直接读取正文。建议一键切换「截图识图」或复制正文后粘贴提炼。"
                            )
                        )
                    }

                    val turnCount = ConversationParser.estimateTurnCount(mergedContent)
                    Result.success(
                        ParsedConversation(
                            title = title.take(80),
                            source = detectedSource,
                            transcript = mergedContent,
                            turnCount = turnCount
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(
                    IllegalStateException("读取链接失败：${e.localizedMessage ?: "请检查网络连接或改用粘贴/截图导入"}")
                )
            }
        }

    private fun isBlockedHost(host: String): Boolean {
        val lower = host.lowercase().trim()
        if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".internal") || lower == "169.254.169.254") {
            return true
        }
        return try {
            val addresses = InetAddress.getAllByName(lower)
            addresses.any { addr ->
                addr.isAnyLocalAddress ||
                    addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isMulticastAddress
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun tryExtractEmbeddedConversationJson(
        html: String,
        fallbackSource: ConversationSource
    ): ParsedConversation? {
        // 2a. __NEXT_DATA__ (ChatGPT / Next.js share pages)
        val nextDataMatch = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        ).find(html)
        if (nextDataMatch != null) {
            val rawJson = nextDataMatch.groupValues[1].trim()
            val extracted = runCatching {
                val root = JSONObject(rawJson)
                val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps")
                val serverResponse = pageProps?.optJSONObject("serverResponse")
                    ?.optJSONObject("data")
                    ?: pageProps?.optJSONObject("sharedConversation")
                    ?: pageProps?.optJSONObject("conversation")
                    ?: pageProps
                if (serverResponse != null) {
                    ConversationParser.parseContent(serverResponse.toString()).firstOrNull()
                } else {
                    null
                }
            }.getOrNull()
            if (extracted != null && extracted.transcript.trim().length >= 30) {
                return extracted.copy(
                    source = if (extracted.source != ConversationSource.OTHER) extracted.source else fallbackSource
                )
            }
        }

        // 2b. application/ld+json (structured articles / Q&A pages)
        val ldJsonMatches = Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        ).findAll(html)
        for (match in ldJsonMatches) {
            val raw = match.groupValues[1].trim()
            val extracted = runCatching {
                val obj = if (raw.startsWith("[")) JSONArray(raw).optJSONObject(0) else JSONObject(raw)
                val headline = obj?.optString("headline").orEmpty().ifBlank { obj?.optString("name").orEmpty() }
                val body = obj?.optString("articleBody").orEmpty().ifBlank { obj?.optString("text").orEmpty() }
                if (body.length >= 120) {
                    val merged = if (headline.isNotBlank()) "# $headline\n\n$body" else body
                    ParsedConversation(
                        title = headline.ifBlank { "网页研习笔记" }.take(80),
                        source = fallbackSource,
                        transcript = ConversationParser.cleanTranscriptNoise(merged),
                        turnCount = ConversationParser.estimateTurnCount(merged)
                    )
                } else null
            }.getOrNull()
            if (extracted != null) return extracted
        }

        return null
    }

    private fun extractPrimaryArticleRegion(html: String): String? {
        val articleMatch = Regex("""<article[^>]*>([\s\S]*?)</article>""", RegexOption.IGNORE_CASE).find(html)
        val articleText = articleMatch?.groupValues?.getOrNull(1)
        if (!articleText.isNullOrBlank() && articleText.length >= 250) return articleText

        val mainMatch = Regex("""<main[^>]*>([\s\S]*?)</main>""", RegexOption.IGNORE_CASE).find(html)
        val mainText = mainMatch?.groupValues?.getOrNull(1)
        if (!mainText.isNullOrBlank() && mainText.length >= 250) return mainText

        return null
    }

    private fun extractHtmlTitle(html: String): String {
        val ogTitle = extractMetaContent(html, "og:title")
        if (ogTitle.isNotBlank()) return decodeHtmlEntities(ogTitle).trim()
        val match = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE).find(html)
        return match?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it).trim() }.orEmpty()
    }

    private fun extractMetaContent(html: String, key: String): String {
        val pattern1 = Regex(
            """<meta[^>]+(?:property|name)=["']$key["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        val pattern2 = Regex(
            """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$key["']""",
            RegexOption.IGNORE_CASE
        )
        return pattern1.find(html)?.groupValues?.getOrNull(1)
            ?: pattern2.find(html)?.groupValues?.getOrNull(1)
            ?: ""
    }

    private fun stripHtmlToReadableText(html: String): String {
        var cleaned = html
            .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<noscript[\s\S]*?</noscript>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<svg[\s\S]*?</svg>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<nav[\s\S]*?</nav>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<footer[\s\S]*?</footer>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<(?:p|div|br|li|h[1-6]|tr|section|article|pre|blockquote)[^>]*>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), " ")
        cleaned = decodeHtmlEntities(cleaned)
        return cleaned.lines()
            .map { it.trim().replace(Regex("""\s+"""), " ") }
            .filter { it.length >= 2 }
            .distinct()
            .joinToString("\n")
    }

    private fun decodeHtmlEntities(input: String): String =
        input.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")

    private fun looksLikeJsGateOrTooShort(text: String): Boolean {
        val compact = text.replace(Regex("""\s+"""), "")
        if (compact.length < 45) return true
        val lower = text.lowercase()
        val jsWallPhrases = listOf(
            "enable javascript",
            "just a moment",
            "checking your browser",
            "attention required",
            "请开启 javascript",
            "verify you are human",
            "please log in",
            "sign in to continue"
        )
        return compact.length < 220 && jsWallPhrases.any { lower.contains(it) }
    }
}
