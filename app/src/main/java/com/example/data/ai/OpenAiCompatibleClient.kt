package com.example.data.ai

import android.graphics.Bitmap
import android.util.Base64
import com.example.data.model.SocraticMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Multi-protocol HTTP client for user-configured BYOK AI providers:
 * - [AiApiProtocol.OPENAI_COMPATIBLE]: DeepSeek, OpenAI, SiliconFlow, OpenRouter, One-API / New-API relays
 * - [AiApiProtocol.ANTHROPIC_NATIVE]: Anthropic Claude native `/v1/messages` API
 * - [AiApiProtocol.GEMINI_NATIVE]: Google Gemini native `/v1beta/models/{model}:generateContent` API (key via x-goog-api-key header, never in URL)
 *
 * Enforces HTTPS-only endpoints, blocks private/link-local metadata hosts, and never logs credentials.
 */
object OpenAiCompatibleClient {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private const val ANTHROPIC_VERSION = "2023-06-01"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun normalizeBaseUrl(raw: String): String {
        var url = raw.trim().trimEnd('/')
        val suffixes = listOf(
            "/chat/completions",
            "/v1/messages",
            "/messages",
            "/v1beta/models",
            "/models"
        )
        suffixes.forEach { suffix ->
            if (url.endsWith(suffix, ignoreCase = true)) {
                url = url.dropLast(suffix.length).trimEnd('/')
            }
        }
        return url
    }

    /**
     * Validates a user-supplied API Base URL. Returns null if valid, or a Chinese error reason if invalid.
     */
    fun validateBaseUrl(raw: String): String? {
        val normalized = normalizeBaseUrl(raw)
        val parsed = normalized.toHttpUrlOrNull()
            ?: return "Base URL 格式无效，请输入完整的 https:// 接口地址。"
        if (!parsed.scheme.equals("https", ignoreCase = true)) {
            return "为保护你的 API Key 传输安全，仅支持 https:// 加密接口地址。"
        }
        val host = parsed.host.lowercase()
        if (host.isBlank() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
            return "暂不支持本机或局域网地址，请输入公网 https:// API 地址。"
        }
        val isPrivateIp = runCatching {
            InetAddress.getAllByName(host).any { addr ->
                addr.isAnyLocalAddress ||
                    addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isMulticastAddress
            }
        }.getOrDefault(false)
        if (isPrivateIp) {
            return "出于网络安全限制，禁止访问内网或元数据 IP 地址。"
        }
        return null
    }

    suspend fun fetchAvailableModels(
        rawBaseUrl: String,
        apiKey: String,
        protocol: AiApiProtocol = AiApiProtocol.OPENAI_COMPATIBLE
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(rawBaseUrl)
            validateBaseUrl(baseUrl)?.let { return@withContext Result.failure(IllegalArgumentException(it)) }
            val cleanKey = apiKey.trim()
            if (cleanKey.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("请先填写 API Key 再拉取模型列表。"))
            }

            val request = when (protocol) {
                AiApiProtocol.OPENAI_COMPATIBLE -> Request.Builder()
                    .url("$baseUrl/models")
                    .get()
                    .header("Authorization", "Bearer $cleanKey")
                    .header("Accept", "application/json")
                    .build()

                AiApiProtocol.ANTHROPIC_NATIVE -> {
                    val endpoint = if (baseUrl.endsWith("/v1")) "$baseUrl/models" else "$baseUrl/v1/models"
                    Request.Builder()
                        .url(endpoint)
                        .get()
                        .header("x-api-key", cleanKey)
                        .header("anthropic-version", ANTHROPIC_VERSION)
                        .header("Accept", "application/json")
                        .build()
                }

                AiApiProtocol.GEMINI_NATIVE -> {
                    val endpoint = if (baseUrl.endsWith("/v1beta")) "$baseUrl/models" else "$baseUrl/v1beta/models"
                    Request.Builder()
                        .url(endpoint)
                        .get()
                        .header("x-goog-api-key", cleanKey)
                        .header("Accept", "application/json")
                        .build()
                }
            }

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("拉取模型失败（HTTP ${response.code}）：${extractApiError(body)}")
                    )
                }
                val root = JSONObject(body)
                val models = when (protocol) {
                    AiApiProtocol.GEMINI_NATIVE -> {
                        val arr = root.optJSONArray("models") ?: JSONArray()
                        buildList {
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val name = obj.optString("name").removePrefix("models/").trim()
                                val methods = obj.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                                if (name.isNotBlank() && (methods.isBlank() || methods.contains("generateContent"))) {
                                    add(name)
                                }
                            }
                        }.distinct().sorted()
                    }
                    else -> {
                        val dataArr = root.optJSONArray("data") ?: JSONArray()
                        buildList {
                            for (i in 0 until dataArr.length()) {
                                val id = dataArr.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                                if (id.isNotBlank()) add(id)
                            }
                        }.distinct().sorted()
                    }
                }

                if (models.isEmpty()) {
                    Result.failure(IllegalStateException("接口返回成功但模型列表为空，请手动输入模型 ID。"))
                } else {
                    Result.success(models.take(80))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("拉取模型列表出错：${e.localizedMessage ?: "请检查地址与网络"}"))
        }
    }

    suspend fun testConnection(profile: AiProviderProfile): Result<String> = withContext(Dispatchers.IO) {
        try {
            val baseUrl = normalizeBaseUrl(profile.baseUrl)
            validateBaseUrl(baseUrl)?.let { return@withContext Result.failure(IllegalArgumentException(it)) }
            if (profile.apiKey.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("请先填写 API Key。"))
            }
            if (profile.modelId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("请先填写或选择一个模型 ID。"))
            }

            val startMs = System.currentTimeMillis()
            val request = when (profile.protocol) {
                AiApiProtocol.OPENAI_COMPATIBLE -> {
                    val payload = JSONObject().apply {
                        put("model", profile.modelId.trim())
                        put(
                            "messages",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("role", "user")
                                    put("content", "Reply with OK")
                                }
                            )
                        )
                        put("max_tokens", 12)
                    }
                    Request.Builder()
                        .url("$baseUrl/chat/completions")
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .header("Authorization", "Bearer ${profile.apiKey.trim()}")
                        .header("Content-Type", "application/json")
                        .build()
                }

                AiApiProtocol.ANTHROPIC_NATIVE -> {
                    val payload = JSONObject().apply {
                        put("model", profile.modelId.trim())
                        put("max_tokens", 16)
                        put(
                            "messages",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("role", "user")
                                    put("content", "Reply with OK")
                                }
                            )
                        )
                    }
                    Request.Builder()
                        .url(anthropicMessagesUrl(baseUrl))
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .header("x-api-key", profile.apiKey.trim())
                        .header("anthropic-version", ANTHROPIC_VERSION)
                        .header("Content-Type", "application/json")
                        .build()
                }

                AiApiProtocol.GEMINI_NATIVE -> {
                    val payload = JSONObject().apply {
                        put(
                            "contents",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("role", "user")
                                    put(
                                        "parts",
                                        JSONArray().put(JSONObject().apply { put("text", "Reply with OK") })
                                    )
                                }
                            )
                        )
                        put("generationConfig", JSONObject().apply { put("maxOutputTokens", 16) })
                    }
                    Request.Builder()
                        .url(geminiGenerateUrl(baseUrl, profile.modelId.trim(), stream = false))
                        .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .header("x-goog-api-key", profile.apiKey.trim())
                        .header("Content-Type", "application/json")
                        .build()
                }
            }

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("连接失败（HTTP ${response.code}）：${extractApiError(body)}")
                    )
                }
                val elapsed = System.currentTimeMillis() - startMs
                Result.success("连接成功（${profile.protocol.label}）！模型 ${profile.modelId} 响应正常（${elapsed} ms）")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("测试连接异常：${e.localizedMessage ?: "请检查网络与接口地址"}"))
        }
    }

    suspend fun completeJson(
        profile: AiProviderProfile,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double = 0.35
    ): String = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(profile.baseUrl)
        validateBaseUrl(baseUrl)?.let { throw IllegalStateException(it) }
        require(profile.apiKey.isNotBlank()) { "当前自定义引擎未配置 API Key，请前往「档案」完善配置。" }

        val rawContent = when (profile.protocol) {
            AiApiProtocol.OPENAI_COMPATIBLE -> completeOpenAiJson(
                baseUrl = baseUrl,
                apiKey = profile.apiKey.trim(),
                modelId = profile.modelId.trim(),
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                temperature = temperature
            )
            AiApiProtocol.ANTHROPIC_NATIVE -> executeAnthropicMessage(
                baseUrl = baseUrl,
                apiKey = profile.apiKey.trim(),
                modelId = profile.modelId.trim(),
                systemPrompt = systemPrompt,
                userContent = userPrompt,
                temperature = temperature
            )
            AiApiProtocol.GEMINI_NATIVE -> executeGeminiGenerate(
                baseUrl = baseUrl,
                apiKey = profile.apiKey.trim(),
                modelId = profile.modelId.trim(),
                systemPrompt = systemPrompt,
                parts = JSONArray().put(JSONObject().apply { put("text", userPrompt) }),
                temperature = temperature,
                jsonMode = true
            )
        }
        extractCleanJsonObject(rawContent)
    }

    suspend fun completeVisionJson(
        profile: AiProviderProfile,
        bitmaps: List<Bitmap>,
        systemPrompt: String,
        userPrompt: String
    ): String = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(profile.baseUrl)
        validateBaseUrl(baseUrl)?.let { throw IllegalStateException(it) }
        require(profile.apiKey.isNotBlank()) { "当前自定义引擎未配置 API Key。" }

        val encodedImages = bitmaps.take(5).map { bmp ->
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }

        val rawContent = when (profile.protocol) {
            AiApiProtocol.OPENAI_COMPATIBLE -> {
                val userParts = JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "text")
                        put("text", userPrompt)
                    })
                    encodedImages.forEach { b64 ->
                        put(JSONObject().apply {
                            put("type", "image_url")
                            put("image_url", JSONObject().apply {
                                put("url", "data:image/jpeg;base64,$b64")
                            })
                        })
                    }
                }
                val messages = JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userParts)
                    })
                }
                executeOpenAiChatCompletion(
                    baseUrl = baseUrl,
                    apiKey = profile.apiKey.trim(),
                    modelId = profile.modelId.trim(),
                    messages = messages,
                    useJsonObjectFormat = false,
                    temperature = 0.35
                ).getOrThrow()
            }

            AiApiProtocol.ANTHROPIC_NATIVE -> {
                val blocks = JSONArray().apply {
                    encodedImages.forEach { b64 ->
                        put(JSONObject().apply {
                            put("type", "image")
                            put("source", JSONObject().apply {
                                put("type", "base64")
                                put("media_type", "image/jpeg")
                                put("data", b64)
                            })
                        })
                    }
                    put(JSONObject().apply {
                        put("type", "text")
                        put("text", userPrompt)
                    })
                }
                executeAnthropicMessage(
                    baseUrl = baseUrl,
                    apiKey = profile.apiKey.trim(),
                    modelId = profile.modelId.trim(),
                    systemPrompt = systemPrompt,
                    userContent = blocks,
                    temperature = 0.35
                )
            }

            AiApiProtocol.GEMINI_NATIVE -> {
                val parts = JSONArray().apply {
                    encodedImages.forEach { b64 ->
                        put(JSONObject().apply {
                            put("inline_data", JSONObject().apply {
                                put("mime_type", "image/jpeg")
                                put("data", b64)
                            })
                        })
                    }
                    put(JSONObject().apply { put("text", userPrompt) })
                }
                executeGeminiGenerate(
                    baseUrl = baseUrl,
                    apiKey = profile.apiKey.trim(),
                    modelId = profile.modelId.trim(),
                    systemPrompt = systemPrompt,
                    parts = parts,
                    temperature = 0.35,
                    jsonMode = true
                )
            }
        }
        extractCleanJsonObject(rawContent)
    }

    fun streamChatCompletion(
        profile: AiProviderProfile,
        systemPrompt: String,
        history: List<SocraticMessage>,
        userMessage: String
    ): Flow<String> = flow {
        val baseUrl = normalizeBaseUrl(profile.baseUrl)
        validateBaseUrl(baseUrl)?.let { throw IllegalStateException(it) }
        require(profile.apiKey.isNotBlank()) { "当前自定义引擎未配置 API Key。" }

        when (profile.protocol) {
            AiApiProtocol.OPENAI_COMPATIBLE -> {
                val messages = JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    history.takeLast(12).forEach { msg ->
                        put(JSONObject().apply {
                            put("role", if (msg.role == "user") "user" else "assistant")
                            put("content", msg.text)
                        })
                    }
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userMessage.trim())
                    })
                }
                val payload = JSONObject().apply {
                    put("model", profile.modelId.trim())
                    put("messages", messages)
                    put("stream", true)
                }
                val request = Request.Builder()
                    .url("$baseUrl/chat/completions")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .header("Authorization", "Bearer ${profile.apiKey.trim()}")
                    .header("Accept", "text/event-stream")
                    .header("Content-Type", "application/json")
                    .build()

                streamSseResponse(request) { data ->
                    val obj = JSONObject(data)
                    val choices = obj.optJSONArray("choices")
                    choices?.optJSONObject(0)?.optJSONObject("delta")?.optString("content").orEmpty()
                }.collect { emit(it) }
            }

            AiApiProtocol.ANTHROPIC_NATIVE -> {
                val messages = JSONArray().apply {
                    history.takeLast(12).forEach { msg ->
                        put(JSONObject().apply {
                            put("role", if (msg.role == "user") "user" else "assistant")
                            put("content", msg.text)
                        })
                    }
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userMessage.trim())
                    })
                }
                val payload = JSONObject().apply {
                    put("model", profile.modelId.trim())
                    put("max_tokens", 1200)
                    put("system", systemPrompt)
                    put("messages", messages)
                    put("stream", true)
                }
                val request = Request.Builder()
                    .url(anthropicMessagesUrl(baseUrl))
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .header("x-api-key", profile.apiKey.trim())
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .header("Accept", "text/event-stream")
                    .header("Content-Type", "application/json")
                    .build()

                streamSseResponse(request) { data ->
                    val obj = JSONObject(data)
                    if (obj.optString("type") == "content_block_delta") {
                        obj.optJSONObject("delta")?.optString("text").orEmpty()
                    } else ""
                }.collect { emit(it) }
            }

            AiApiProtocol.GEMINI_NATIVE -> {
                val contents = JSONArray().apply {
                    history.takeLast(12).forEach { msg ->
                        put(JSONObject().apply {
                            put("role", if (msg.role == "user") "user" else "model")
                            put("parts", JSONArray().put(JSONObject().apply { put("text", msg.text) }))
                        })
                    }
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().apply { put("text", userMessage.trim()) }))
                    })
                }
                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().apply { put("text", systemPrompt) }))
                    })
                    put("contents", contents)
                    put("generationConfig", JSONObject().apply { put("temperature", 0.55) })
                }
                val request = Request.Builder()
                    .url(geminiGenerateUrl(baseUrl, profile.modelId.trim(), stream = true))
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .header("x-goog-api-key", profile.apiKey.trim())
                    .header("Accept", "text/event-stream")
                    .header("Content-Type", "application/json")
                    .build()

                streamSseResponse(request) { data ->
                    val obj = JSONObject(data)
                    val parts = obj.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                    buildString {
                        if (parts != null) {
                            for (i in 0 until parts.length()) {
                                append(parts.optJSONObject(i)?.optString("text").orEmpty())
                            }
                        }
                    }
                }.collect { emit(it) }
            }
        }
    }.flowOn(Dispatchers.IO)

    // --- Protocol Implementations ---

    private fun anthropicMessagesUrl(baseUrl: String): String =
        if (baseUrl.endsWith("/v1")) "$baseUrl/messages" else "$baseUrl/v1/messages"

    private fun geminiGenerateUrl(baseUrl: String, modelId: String, stream: Boolean): String {
        val cleanModel = modelId.removePrefix("models/").trim()
        val prefix = if (baseUrl.endsWith("/v1beta")) baseUrl else "$baseUrl/v1beta"
        return if (stream) {
            "$prefix/models/$cleanModel:streamGenerateContent?alt=sse"
        } else {
            "$prefix/models/$cleanModel:generateContent"
        }
    }

    private fun completeOpenAiJson(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double
    ): String {
        val messages = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", systemPrompt)
            })
            put(JSONObject().apply {
                put("role", "user")
                put("content", userPrompt)
            })
        }
        val isReasoningModel = modelId.contains("reasoner", ignoreCase = true) ||
            modelId.startsWith("o1", ignoreCase = true) ||
            modelId.startsWith("o3", ignoreCase = true)

        val firstTry = executeOpenAiChatCompletion(
            baseUrl = baseUrl,
            apiKey = apiKey,
            modelId = modelId,
            messages = messages,
            useJsonObjectFormat = !isReasoningModel,
            temperature = if (isReasoningModel) null else temperature
        )

        return firstTry.getOrElse { err ->
            if (!isReasoningModel && (err.message?.contains("HTTP 400") == true || err.message?.contains("response_format") == true)) {
                executeOpenAiChatCompletion(
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    modelId = modelId,
                    messages = messages,
                    useJsonObjectFormat = false,
                    temperature = null
                ).getOrThrow()
            } else {
                throw err
            }
        }
    }

    private fun executeOpenAiChatCompletion(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        messages: JSONArray,
        useJsonObjectFormat: Boolean,
        temperature: Double?
    ): Result<String> {
        val payload = JSONObject().apply {
            put("model", modelId)
            put("messages", messages)
            if (temperature != null) {
                put("temperature", temperature)
            }
            if (useJsonObjectFormat) {
                put("response_format", JSONObject().apply { put("type", "json_object") })
            }
        }

        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException("自定义 API 请求失败（HTTP ${response.code}）：${extractApiError(body)}")
                )
            }
            val root = JSONObject(body)
            val content = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
            if (content.isBlank()) {
                return Result.failure(IllegalStateException("自定义模型返回了空内容，请检查模型配置或额度。"))
            }
            return Result.success(content)
        }
    }

    private fun executeAnthropicMessage(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userContent: Any,
        temperature: Double
    ): String {
        val payload = JSONObject().apply {
            put("model", modelId)
            put("max_tokens", 4096)
            put("temperature", temperature)
            put("system", systemPrompt)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", userContent)
                    }
                )
            )
        }

        val request = Request.Builder()
            .url(anthropicMessagesUrl(baseUrl))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("x-api-key", apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Content-Type", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Anthropic API 请求失败（HTTP ${response.code}）：${extractApiError(body)}")
            }
            val root = JSONObject(body)
            val blocks = root.optJSONArray("content")
            val text = buildString {
                if (blocks != null) {
                    for (i in 0 until blocks.length()) {
                        val b = blocks.optJSONObject(i) ?: continue
                        if (b.optString("type") == "text") {
                            append(b.optString("text"))
                        }
                    }
                }
            }.trim()
            if (text.isBlank()) {
                throw IllegalStateException("Claude 模型返回了空内容，请检查额度或重试。")
            }
            return text
        }
    }

    private fun executeGeminiGenerate(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        parts: JSONArray,
        temperature: Double,
        jsonMode: Boolean
    ): String {
        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().apply { put("text", systemPrompt) }))
            })
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", parts)
                    }
                )
            )
            put("generationConfig", JSONObject().apply {
                put("temperature", temperature)
                if (jsonMode) put("responseMimeType", "application/json")
            })
        }

        val request = Request.Builder()
            .url(geminiGenerateUrl(baseUrl, modelId, stream = false))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Gemini API 请求失败（HTTP ${response.code}）：${extractApiError(body)}")
            }
            val root = JSONObject(body)
            val candParts = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
            val text = buildString {
                if (candParts != null) {
                    for (i in 0 until candParts.length()) {
                        append(candParts.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
            }.trim()
            if (text.isBlank()) {
                throw IllegalStateException("Gemini 模型返回了空内容，请检查模型名称与额度。")
            }
            return text
        }
    }

    private fun streamSseResponse(
        request: Request,
        extractDelta: (String) -> String
    ): Flow<String> = flow {
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw IllegalStateException("追问请求失败（HTTP ${response.code}）：${extractApiError(errBody)}")
            }
            val source = response.body?.charStream()?.buffered()
                ?: throw IllegalStateException("模型未返回流式数据。")

            val acc = StringBuilder()
            while (true) {
                val line = source.readLine() ?: break
                val trimmed = line.trim()
                if (!trimmed.startsWith("data:")) continue
                val data = trimmed.removePrefix("data:").trim()
                if (data == "[DONE]") break
                if (data.isBlank()) continue
                val chunk = runCatching { extractDelta(data) }.getOrDefault("")
                if (chunk.isNotEmpty()) {
                    acc.append(chunk)
                    emit(acc.toString())
                }
            }
            if (acc.isBlank()) {
                throw IllegalStateException("模型暂时没有返回内容，请重试。")
            }
        }
    }

    /**
     * Strips reasoning tags (<think>...</think>) and Markdown fences (```json ... ```)
     * and extracts the outermost JSON object cleanly.
     */
    fun extractCleanJsonObject(raw: String): String {
        var text = raw.trim()
        text = text.replace(Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE), "").trim()
        val fenceMatch = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE).find(text)
        if (fenceMatch != null) {
            text = fenceMatch.groupValues[1].trim()
        }
        val firstBrace = text.indexOf('{')
        val lastBrace = text.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return text.substring(firstBrace, lastBrace + 1)
        }
        return text
    }

    private fun extractApiError(body: String): String {
        return runCatching {
            val obj = JSONObject(body)
            val errObj = obj.optJSONObject("error")
            errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
                ?: body.take(180)
        }.getOrElse { body.take(180).ifBlank { "请检查 Base URL、API Key 与模型名称" } }
    }
}
