package com.example.data.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.aiProviderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mowu_ai_engine_profiles"
)

enum class AiApiProtocol(val label: String, val shortBadge: String) {
    OPENAI_COMPATIBLE("OpenAI 兼容", "OpenAI"),
    ANTHROPIC_NATIVE("Anthropic 原生", "Claude"),
    GEMINI_NATIVE("Gemini 原生", "Gemini");

    companion object {
        fun fromRaw(raw: String?): AiApiProtocol {
            val upper = raw?.trim()?.uppercase().orEmpty()
            return when {
                upper == ANTHROPIC_NATIVE.name || upper.contains("ANTHROPIC") || upper.contains("CLAUDE") ->
                    ANTHROPIC_NATIVE
                upper == GEMINI_NATIVE.name || upper.contains("GEMINI") || upper.contains("GOOGLE") ->
                    GEMINI_NATIVE
                else -> OPENAI_COMPATIBLE
            }
        }

        fun detectFromUrl(url: String): AiApiProtocol {
            val lower = url.lowercase()
            return when {
                lower.contains("api.anthropic.com") || lower.contains("/v1/messages") -> ANTHROPIC_NATIVE
                lower.contains("generativelanguage.googleapis.com") || lower.contains("/v1beta/models") -> GEMINI_NATIVE
                else -> OPENAI_COMPATIBLE
            }
        }
    }
}

data class AiProviderProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
    val availableModels: List<String> = emptyList(),
    val supportsVision: Boolean = false,
    val protocol: AiApiProtocol = AiApiProtocol.OPENAI_COMPATIBLE
) {
    val maskedKey: String
        get() {
            val k = apiKey.trim()
            return when {
                k.isEmpty() -> "未填写"
                k.length <= 8 -> "••••${k.takeLast(2)}"
                else -> "${k.take(4)}••••${k.takeLast(4)}"
            }
        }
}

data class AiProviderPreset(
    val name: String,
    val baseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val supportsVision: Boolean,
    val protocol: AiApiProtocol = AiApiProtocol.OPENAI_COMPATIBLE
)

val BUILTIN_AI_PROVIDER_PRESETS: List<AiProviderPreset> = listOf(
    AiProviderPreset(
        name = "DeepSeek 官方",
        baseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        suggestedModels = listOf("deepseek-chat", "deepseek-reasoner"),
        supportsVision = false,
        protocol = AiApiProtocol.OPENAI_COMPATIBLE
    ),
    AiProviderPreset(
        name = "OpenAI 官方",
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf("gpt-4o-mini", "gpt-4o", "o3-mini"),
        supportsVision = true,
        protocol = AiApiProtocol.OPENAI_COMPATIBLE
    ),
    AiProviderPreset(
        name = "Anthropic Claude",
        baseUrl = "https://api.anthropic.com",
        defaultModel = "claude-3-7-sonnet-latest",
        suggestedModels = listOf(
            "claude-3-7-sonnet-latest",
            "claude-3-5-sonnet-latest",
            "claude-3-5-haiku-latest"
        ),
        supportsVision = true,
        protocol = AiApiProtocol.ANTHROPIC_NATIVE
    ),
    AiProviderPreset(
        name = "Google Gemini 原生",
        baseUrl = "https://generativelanguage.googleapis.com",
        defaultModel = "gemini-2.5-flash",
        suggestedModels = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.0-flash"
        ),
        supportsVision = true,
        protocol = AiApiProtocol.GEMINI_NATIVE
    ),
    AiProviderPreset(
        name = "硅基流动",
        baseUrl = "https://api.siliconflow.cn/v1",
        defaultModel = "deepseek-ai/DeepSeek-V3",
        suggestedModels = listOf(
            "deepseek-ai/DeepSeek-V3",
            "deepseek-ai/DeepSeek-R1",
            "Qwen/Qwen2.5-72B-Instruct"
        ),
        supportsVision = false,
        protocol = AiApiProtocol.OPENAI_COMPATIBLE
    ),
    AiProviderPreset(
        name = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "openai/gpt-4o-mini",
        suggestedModels = listOf(
            "openai/gpt-4o-mini",
            "anthropic/claude-3.7-sonnet",
            "deepseek/deepseek-chat-v3-0324"
        ),
        supportsVision = true,
        protocol = AiApiProtocol.OPENAI_COMPATIBLE
    ),
    AiProviderPreset(
        name = "自定义中转站",
        baseUrl = "https://",
        defaultModel = "gpt-4o-mini",
        suggestedModels = listOf("gpt-4o-mini", "deepseek-chat", "claude-3-5-sonnet"),
        supportsVision = true,
        protocol = AiApiProtocol.OPENAI_COMPATIBLE
    )
)

const val FAST_ROUTE_BUILTIN_SENTINEL = "__BUILTIN__"

data class AiEngineConfigState(
    val activeProfileId: String? = null, // null => Built-in Firebase AI Logic (zero-config)
    val profiles: List<AiProviderProfile> = emptyList(),
    /**
     * Optional per-task routing for fast interactive tasks (Socratic Coach & Bonus Quiz):
     * - null => Follow primary activeProfile
     * - FAST_ROUTE_BUILTIN_SENTINEL => Always use built-in zero-config Gemini
     * - profileId => Use that specific custom profile
     */
    val fastProfileId: String? = null,
    /** Optional lighter model ID override when fastProfileId is null (e.g. deepseek-chat while primary is deepseek-reasoner) */
    val fastModelOverride: String = ""
) {
    val activeProfile: AiProviderProfile?
        get() = activeProfileId?.let { id -> profiles.firstOrNull { it.id == id } }

    val activeEngineLabel: String
        get() = activeProfile?.let { "${it.name} (${it.protocol.shortBadge}) · ${it.modelId}" }
            ?: "内置墨悟引擎 · Gemini（免配置）"

    /**
     * Resolves the effective custom profile for fast/interactive tasks (Socratic coach & bonus quizzes).
     * Returns null when built-in Firebase AI Logic should be used.
     */
    fun resolveFastTaskProfile(): AiProviderProfile? {
        if (fastProfileId == FAST_ROUTE_BUILTIN_SENTINEL) return null
        if (!fastProfileId.isNullOrBlank()) {
            val target = profiles.firstOrNull { it.id == fastProfileId }
            if (target != null) {
                val overrideModel = fastModelOverride.trim()
                return if (overrideModel.isNotBlank()) target.copy(modelId = overrideModel) else target
            }
        }
        val primary = activeProfile ?: return null
        val overrideModel = fastModelOverride.trim()
        return if (overrideModel.isNotBlank()) primary.copy(modelId = overrideModel) else primary
    }

    val hasCustomFastRouting: Boolean
        get() = !fastProfileId.isNullOrBlank() || fastModelOverride.isNotBlank()

    val fastEngineLabel: String
        get() = when {
            fastProfileId == FAST_ROUTE_BUILTIN_SENTINEL -> "内置墨悟引擎 · Gemini（免配置）"
            !hasCustomFastRouting -> "跟随主引擎（$activeEngineLabel）"
            else -> resolveFastTaskProfile()?.let { "${it.name} · ${it.modelId}" } ?: "内置墨悟引擎 · Gemini（免配置）"
        }
}

/**
 * Encrypts end-user-entered third-party API keys at rest on-device using Android Keystore AES-256-GCM.
 * Keys never leave the device storage and are never synced to cloud databases.
 */
internal object LocalKeyCrypto {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "mowu_byok_aes_gcm_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH_BYTES = 12
    private const val PREFIX = "v1:"

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse { "" }
    }

    fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        if (!encoded.startsWith(PREFIX)) return ""
        return runCatching {
            val combined = Base64.decode(encoded.removePrefix(PREFIX), Base64.NO_WRAP)
            if (combined.size <= IV_LENGTH_BYTES) return ""
            val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
            val cipherBytes = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrElse { "" }
    }
}

class AiProviderConfigStore(private val context: Context) {

    private object Keys {
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val PROFILES_JSON = stringPreferencesKey("encrypted_profiles_json")
        val FAST_PROFILE_ID = stringPreferencesKey("fast_profile_id")
        val FAST_MODEL_OVERRIDE = stringPreferencesKey("fast_model_override")
    }

    val configFlow: Flow<AiEngineConfigState> = context.aiProviderDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val profiles = decodeStoredProfiles(prefs[Keys.PROFILES_JSON].orEmpty())
            val rawActive = prefs[Keys.ACTIVE_PROFILE_ID]?.takeIf { it.isNotBlank() }
            val resolvedActive = rawActive?.takeIf { id -> profiles.any { it.id == id } }
            val rawFastId = prefs[Keys.FAST_PROFILE_ID]?.takeIf { it.isNotBlank() }
            val resolvedFastId = when {
                rawFastId == null -> null
                rawFastId == FAST_ROUTE_BUILTIN_SENTINEL -> FAST_ROUTE_BUILTIN_SENTINEL
                profiles.any { it.id == rawFastId } -> rawFastId
                else -> null
            }
            AiEngineConfigState(
                activeProfileId = resolvedActive,
                profiles = profiles,
                fastProfileId = resolvedFastId,
                fastModelOverride = prefs[Keys.FAST_MODEL_OVERRIDE].orEmpty().trim().take(120)
            )
        }

    suspend fun getCurrentConfig(): AiEngineConfigState = configFlow.first()

    suspend fun setActiveProfile(profileId: String?) {
        context.aiProviderDataStore.edit { prefs ->
            if (profileId.isNullOrBlank()) {
                prefs.remove(Keys.ACTIVE_PROFILE_ID)
            } else {
                prefs[Keys.ACTIVE_PROFILE_ID] = profileId
            }
        }
    }

    suspend fun setFastRouting(fastProfileId: String?, fastModelOverride: String) {
        context.aiProviderDataStore.edit { prefs ->
            if (fastProfileId.isNullOrBlank()) {
                prefs.remove(Keys.FAST_PROFILE_ID)
            } else {
                prefs[Keys.FAST_PROFILE_ID] = fastProfileId
            }
            val cleanModel = fastModelOverride.trim().take(120)
            if (cleanModel.isBlank()) {
                prefs.remove(Keys.FAST_MODEL_OVERRIDE)
            } else {
                prefs[Keys.FAST_MODEL_OVERRIDE] = cleanModel
            }
        }
    }

    suspend fun upsertProfile(
        profile: AiProviderProfile,
        activateImmediately: Boolean = true
    ) {
        val cleanProfile = sanitizeProfile(profile)
        context.aiProviderDataStore.edit { prefs ->
            val current = decodeStoredProfiles(prefs[Keys.PROFILES_JSON].orEmpty()).toMutableList()
            val existingIndex = current.indexOfFirst { it.id == cleanProfile.id }
            if (existingIndex >= 0) {
                current[existingIndex] = cleanProfile
            } else {
                current.add(0, cleanProfile)
            }
            prefs[Keys.PROFILES_JSON] = encodeStoredProfiles(current.take(20))
            if (activateImmediately) {
                prefs[Keys.ACTIVE_PROFILE_ID] = cleanProfile.id
            }
        }
    }

    suspend fun importProfiles(
        imported: List<AiProviderProfile>,
        activateFirst: Boolean = true
    ): Int {
        if (imported.isEmpty()) return 0
        var addedCount = 0
        context.aiProviderDataStore.edit { prefs ->
            val current = decodeStoredProfiles(prefs[Keys.PROFILES_JSON].orEmpty()).toMutableList()
            var firstId: String? = null
            imported.take(20).forEach { item ->
                val clean = sanitizeProfile(item)
                if (firstId == null) firstId = clean.id
                val dupIdx = current.indexOfFirst {
                    it.name.equals(clean.name, ignoreCase = true) &&
                        it.baseUrl.equals(clean.baseUrl, ignoreCase = true)
                }
                if (dupIdx >= 0) {
                    current[dupIdx] = clean.copy(id = current[dupIdx].id)
                    if (firstId == clean.id) firstId = current[dupIdx].id
                } else {
                    current.add(0, clean)
                }
                addedCount++
            }
            prefs[Keys.PROFILES_JSON] = encodeStoredProfiles(current.take(20))
            if (activateFirst && firstId != null) {
                prefs[Keys.ACTIVE_PROFILE_ID] = firstId!!
            }
        }
        return addedCount
    }

    suspend fun selectModelForProfile(
        profileId: String,
        modelId: String,
        fetchedModels: List<String>? = null
    ) {
        val cleanModel = modelId.trim().take(120)
        if (cleanModel.isBlank()) return
        context.aiProviderDataStore.edit { prefs ->
            val current = decodeStoredProfiles(prefs[Keys.PROFILES_JSON].orEmpty()).toMutableList()
            val idx = current.indexOfFirst { it.id == profileId }
            if (idx >= 0) {
                val target = current[idx]
                val nextModels = (fetchedModels ?: target.availableModels)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .let { list -> if (cleanModel in list) list else listOf(cleanModel) + list }
                    .distinct()
                    .take(80)
                current[idx] = target.copy(
                    modelId = cleanModel,
                    availableModels = nextModels
                )
                prefs[Keys.PROFILES_JSON] = encodeStoredProfiles(current)
            }
        }
    }

    suspend fun deleteProfile(profileId: String) {
        context.aiProviderDataStore.edit { prefs ->
            val current = decodeStoredProfiles(prefs[Keys.PROFILES_JSON].orEmpty())
                .filterNot { it.id == profileId }
            prefs[Keys.PROFILES_JSON] = encodeStoredProfiles(current)
            if (prefs[Keys.ACTIVE_PROFILE_ID] == profileId) {
                prefs.remove(Keys.ACTIVE_PROFILE_ID)
            }
            if (prefs[Keys.FAST_PROFILE_ID] == profileId) {
                prefs.remove(Keys.FAST_PROFILE_ID)
            }
        }
    }

    private fun sanitizeProfile(profile: AiProviderProfile): AiProviderProfile {
        val cleanUrl = OpenAiCompatibleClient.normalizeBaseUrl(profile.baseUrl)
        val defaultModel = when (profile.protocol) {
            AiApiProtocol.ANTHROPIC_NATIVE -> "claude-3-7-sonnet-latest"
            AiApiProtocol.GEMINI_NATIVE -> "gemini-2.5-flash"
            AiApiProtocol.OPENAI_COMPATIBLE -> "gpt-4o-mini"
        }
        val cleanModel = profile.modelId.trim().ifBlank { defaultModel }.take(120)
        val models = (listOf(cleanModel) + profile.availableModels)
            .map { it.trim().take(120) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(80)
        return profile.copy(
            id = profile.id.ifBlank { UUID.randomUUID().toString() },
            name = profile.name.trim().ifBlank { "自定义 API 渠道" }.take(40),
            baseUrl = cleanUrl,
            apiKey = profile.apiKey.trim().take(500),
            modelId = cleanModel,
            availableModels = models
        )
    }

    private fun encodeStoredProfiles(profiles: List<AiProviderProfile>): String {
        val arr = JSONArray()
        profiles.forEach { p ->
            val modelsArr = JSONArray()
            p.availableModels.forEach { modelsArr.put(it) }
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("baseUrl", p.baseUrl)
                    put("encApiKey", LocalKeyCrypto.encrypt(p.apiKey))
                    put("modelId", p.modelId)
                    put("availableModels", modelsArr)
                    put("supportsVision", p.supportsVision)
                    put("protocol", p.protocol.name)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeStoredProfiles(raw: String): List<AiProviderProfile> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val modelsJson = o.optJSONArray("availableModels")
                    val models = buildList {
                        if (modelsJson != null) {
                            for (j in 0 until modelsJson.length()) {
                                val m = modelsJson.optString(j).trim()
                                if (m.isNotBlank()) add(m)
                            }
                        }
                    }
                    val baseUrl = o.optString("baseUrl")
                    val rawProtocol = o.optString("protocol")
                    val protocol = if (rawProtocol.isNotBlank()) {
                        AiApiProtocol.fromRaw(rawProtocol)
                    } else {
                        AiApiProtocol.detectFromUrl(baseUrl)
                    }
                    add(
                        AiProviderProfile(
                            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                            name = o.optString("name", "自定义 API"),
                            baseUrl = baseUrl,
                            apiKey = LocalKeyCrypto.decrypt(o.optString("encApiKey")),
                            modelId = o.optString("modelId", "gpt-4o-mini"),
                            availableModels = models,
                            supportsVision = o.optBoolean("supportsVision", false),
                            protocol = protocol
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        /**
         * Parses CC-Switch / multi-protocol JSON configurations (OpenAI / Anthropic / Gemini Native).
         */
        fun parseImportedJson(rawText: String): Result<List<AiProviderProfile>> {
            val trimmed = rawText.trim()
            if (trimmed.isBlank()) {
                return Result.failure(IllegalArgumentException("请粘贴或选择 JSON 配置文件内容。"))
            }
            return try {
                val parsed = mutableListOf<AiProviderProfile>()
                if (trimmed.startsWith("[")) {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until minOf(arr.length(), 20)) {
                        arr.optJSONObject(i)?.let { obj ->
                            parseSingleProviderObject(obj)?.let { parsed.add(it) }
                        }
                    }
                } else {
                    val root = JSONObject(trimmed)
                    val listArr = root.optJSONArray("providers")
                        ?: root.optJSONArray("profiles")
                        ?: root.optJSONArray("endpoints")
                        ?: root.optJSONArray("configs")
                    if (listArr != null) {
                        for (i in 0 until minOf(listArr.length(), 20)) {
                            listArr.optJSONObject(i)?.let { obj ->
                                parseSingleProviderObject(obj)?.let { parsed.add(it) }
                            }
                        }
                    } else {
                        parseSingleProviderObject(root)?.let { parsed.add(it) }
                    }
                }

                if (parsed.isEmpty()) {
                    Result.failure(
                        IllegalArgumentException(
                            "未识别出有效配置。请确保 JSON 包含 https:// 开头的 baseUrl（或 base_url）和 apiKey（或 api_key）。"
                        )
                    )
                } else {
                    Result.success(parsed)
                }
            } catch (e: Exception) {
                Result.failure(IllegalArgumentException("JSON 格式解析失败：${e.localizedMessage ?: "请检查括号与引号"}"))
            }
        }

        private fun parseSingleProviderObject(obj: JSONObject): AiProviderProfile? {
            val envObj = obj.optJSONObject("env")
            val hasAnthropicEnv = !envObj?.optString("ANTHROPIC_API_KEY").isNullOrBlank() ||
                !envObj?.optString("ANTHROPIC_AUTH_TOKEN").isNullOrBlank() ||
                !envObj?.optString("ANTHROPIC_BASE_URL").isNullOrBlank()
            val hasGeminiEnv = !envObj?.optString("GOOGLE_API_KEY").isNullOrBlank() ||
                !envObj?.optString("GEMINI_BASE_URL").isNullOrBlank()

            val rawUrl = firstNonBlank(
                obj.optString("baseUrl"),
                obj.optString("base_url"),
                obj.optString("apiBase"),
                obj.optString("api_base"),
                obj.optString("url"),
                obj.optString("endpoint"),
                envObj?.optString("OPENAI_BASE_URL"),
                envObj?.optString("OPENAI_API_BASE"),
                envObj?.optString("ANTHROPIC_BASE_URL"),
                envObj?.optString("GEMINI_BASE_URL")
            ).ifBlank {
                when {
                    hasAnthropicEnv -> "https://api.anthropic.com"
                    hasGeminiEnv -> "https://generativelanguage.googleapis.com"
                    else -> ""
                }
            }

            val rawKey = firstNonBlank(
                obj.optString("apiKey"),
                obj.optString("api_key"),
                obj.optString("key"),
                obj.optString("token"),
                envObj?.optString("OPENAI_API_KEY"),
                envObj?.optString("ANTHROPIC_AUTH_TOKEN"),
                envObj?.optString("ANTHROPIC_API_KEY"),
                envObj?.optString("GOOGLE_API_KEY")
            )

            val explicitProtocol = firstNonBlank(
                obj.optString("protocol"),
                obj.optString("apiType"),
                obj.optString("api_type"),
                obj.optString("type")
            )

            val normalizedUrl = OpenAiCompatibleClient.normalizeBaseUrl(rawUrl)
            if (OpenAiCompatibleClient.validateBaseUrl(normalizedUrl) != null) return null
            if (rawKey.isBlank()) return null

            val resolvedProtocol = when {
                explicitProtocol.isNotBlank() -> AiApiProtocol.fromRaw(explicitProtocol)
                hasAnthropicEnv -> AiApiProtocol.ANTHROPIC_NATIVE
                hasGeminiEnv -> AiApiProtocol.GEMINI_NATIVE
                else -> AiApiProtocol.detectFromUrl(normalizedUrl)
            }

            val defaultModel = when (resolvedProtocol) {
                AiApiProtocol.ANTHROPIC_NATIVE -> "claude-3-7-sonnet-latest"
                AiApiProtocol.GEMINI_NATIVE -> "gemini-2.5-flash"
                AiApiProtocol.OPENAI_COMPATIBLE -> "gpt-4o-mini"
            }

            val rawModel = firstNonBlank(
                obj.optString("model"),
                obj.optString("modelId"),
                obj.optString("model_id"),
                obj.optString("defaultModel"),
                envObj?.optString("OPENAI_MODEL"),
                envObj?.optString("ANTHROPIC_MODEL"),
                envObj?.optString("GEMINI_MODEL")
            ).ifBlank { defaultModel }

            val modelsArr = obj.optJSONArray("models") ?: obj.optJSONArray("availableModels")
            val models = mutableListOf(rawModel)
            if (modelsArr != null) {
                for (i in 0 until minOf(modelsArr.length(), 40)) {
                    val m = modelsArr.optString(i).trim()
                    if (m.isNotBlank()) models.add(m)
                }
            }

            val hostHint = normalizedUrl.removePrefix("https://").substringBefore("/").take(24)
            val name = firstNonBlank(
                obj.optString("name"),
                obj.optString("title"),
                obj.optString("provider"),
                hostHint
            ).ifBlank { "导入渠道" }

            val supportsVision = obj.optBoolean("supportsVision", false) ||
                resolvedProtocol != AiApiProtocol.OPENAI_COMPATIBLE ||
                rawModel.contains("gpt-4o", ignoreCase = true) ||
                rawModel.contains("claude", ignoreCase = true) ||
                rawModel.contains("gemini", ignoreCase = true) ||
                rawModel.contains("vl", ignoreCase = true)

            return AiProviderProfile(
                id = UUID.randomUUID().toString(),
                name = name.take(40),
                baseUrl = normalizedUrl,
                apiKey = rawKey.trim().take(500),
                modelId = rawModel.take(120),
                availableModels = models.distinct(),
                supportsVision = supportsVision,
                protocol = resolvedProtocol
            )
        }

        private fun firstNonBlank(vararg values: String?): String =
            values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

        /**
         * Exports a sanitized JSON template (never includes plaintext API keys) suitable for sharing or backup.
         */
        fun exportSanitizedJson(profiles: List<AiProviderProfile>): String {
            val arr = JSONArray()
            val sourceList = profiles.ifEmpty {
                listOf(
                    AiProviderProfile(
                        name = "DeepSeek 示例",
                        baseUrl = "https://api.deepseek.com/v1",
                        apiKey = "",
                        modelId = "deepseek-chat",
                        availableModels = listOf("deepseek-chat", "deepseek-reasoner"),
                        supportsVision = false,
                        protocol = AiApiProtocol.OPENAI_COMPATIBLE
                    ),
                    AiProviderProfile(
                        name = "Claude 原生示例",
                        baseUrl = "https://api.anthropic.com",
                        apiKey = "",
                        modelId = "claude-3-7-sonnet-latest",
                        availableModels = listOf("claude-3-7-sonnet-latest", "claude-3-5-haiku-latest"),
                        supportsVision = true,
                        protocol = AiApiProtocol.ANTHROPIC_NATIVE
                    ),
                    AiProviderProfile(
                        name = "Gemini 原生示例",
                        baseUrl = "https://generativelanguage.googleapis.com",
                        apiKey = "",
                        modelId = "gemini-2.5-flash",
                        availableModels = listOf("gemini-2.5-flash", "gemini-2.5-pro"),
                        supportsVision = true,
                        protocol = AiApiProtocol.GEMINI_NATIVE
                    )
                )
            }
            sourceList.forEach { p ->
                val modelsArr = JSONArray()
                p.availableModels.forEach { modelsArr.put(it) }
                arr.put(
                    JSONObject().apply {
                        put("name", p.name)
                        put("protocol", p.protocol.name)
                        put("baseUrl", p.baseUrl)
                        put("apiKey", "YOUR_API_KEY_HERE")
                        put("model", p.modelId)
                        put("models", modelsArr)
                        put("supportsVision", p.supportsVision)
                    }
                )
            }
            return JSONObject().apply { put("providers", arr) }.toString(2)
        }
    }
}
