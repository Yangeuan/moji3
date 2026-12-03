package com.example.share

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import com.example.MainActivity
import com.example.data.model.ConversationSource
import com.example.domain.ConversationLinkFetcher
import com.example.domain.ConversationParser
import java.util.concurrent.atomic.AtomicLong

/**
 * Structured representation of conversation content shared into MoWu from another Android app.
 */
data class IncomingSharePayload(
    val id: Long,
    val action: String,
    val sharedText: String,
    val subjectHint: String,
    val sharedUrl: String? = null,
    val sharedFileUri: Uri?,
    val sharedImageUris: List<Uri>,
    val detectedSource: ConversationSource,
    val detectedCategory: String,
    val originLabel: String,
    val autoAnalyze: Boolean = true
) {
    val hasContent: Boolean
        get() = !sharedUrl.isNullOrBlank() ||
            sharedText.isNotBlank() ||
            sharedFileUri != null ||
            sharedImageUris.isNotEmpty()
}

/**
 * Parses Android ACTION_SEND, ACTION_SEND_MULTIPLE, ACTION_PROCESS_TEXT, and ACTION_VIEW intents into
 * a typed [IncomingSharePayload] with automatic source detection, URL detection, and initial topic classification.
 */
object ShareIntentParser {

    const val EXTRA_MOWU_SHARE_FORWARDED = "com.example.extra.MOWU_SHARE_FORWARDED"
    const val EXTRA_MOWU_REFERRER = "com.example.extra.MOWU_REFERRER"

    private val sequence = AtomicLong(1L)

    fun isShareIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        return action == Intent.ACTION_SEND ||
            action == Intent.ACTION_SEND_MULTIPLE ||
            action == Intent.ACTION_PROCESS_TEXT ||
            (action == Intent.ACTION_VIEW && !intent.dataString.isNullOrBlank())
    }

    fun parse(intent: Intent?, referrerHint: String? = null): IncomingSharePayload? {
        if (intent == null || !isShareIntent(intent)) return null

        val action = intent.action.orEmpty()
        val mimeType = intent.type.orEmpty().lowercase()
        val effectiveReferrer = referrerHint
            ?: intent.getStringExtra(EXTRA_MOWU_REFERRER)
            ?: intent.getStringExtra(Intent.EXTRA_REFERRER_NAME)

        val subjectHint = listOfNotNull(
            intent.getStringExtra(Intent.EXTRA_SUBJECT),
            intent.getStringExtra(Intent.EXTRA_TITLE)
        ).firstOrNull { it.isNotBlank() }?.trim().orEmpty()

        var text = ""
        var sharedUrl: String? = null
        var fileUri: Uri? = null
        val imageUris = mutableListOf<Uri>()
        var originLabel = "系统分享"

        when (action) {
            Intent.ACTION_VIEW -> {
                val url = intent.dataString?.trim().orEmpty()
                if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                    sharedUrl = url
                    text = url
                    originLabel = "应用链接直达"
                }
            }

            Intent.ACTION_PROCESS_TEXT -> {
                val processed = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
                text = processed
                if (ConversationLinkFetcher.isPrimarilyLinkText(processed)) {
                    sharedUrl = ConversationLinkFetcher.extractFirstUrl(processed)
                    originLabel = "划词链接直达"
                } else {
                    originLabel = "划词分享直达"
                }
            }

            Intent.ACTION_SEND -> {
                val directText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
                    ?: extractClipDataText(intent.clipData)
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: extractFirstClipUri(intent.clipData)

                if (mimeType.startsWith("image/") && streamUri != null) {
                    imageUris.add(streamUri)
                    text = directText.orEmpty()
                    originLabel = "系统分享对话截图"
                } else if (streamUri != null && (directText.isNullOrBlank() || isDocumentMime(mimeType))) {
                    fileUri = streamUri
                    text = directText.orEmpty()
                    originLabel = "系统分享对话文件"
                } else {
                    text = directText.orEmpty()
                    if (ConversationLinkFetcher.isPrimarilyLinkText(text)) {
                        sharedUrl = ConversationLinkFetcher.extractFirstUrl(text)
                        originLabel = "系统分享对话链接"
                    } else {
                        originLabel = "系统分享对话文本"
                    }
                }
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(
                    intent,
                    Intent.EXTRA_STREAM,
                    Uri::class.java
                ).orEmpty()

                if (mimeType.startsWith("image/")) {
                    imageUris.addAll(uris.distinct().take(5))
                    text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                    originLabel = "系统批量分享截图"
                } else if (uris.isNotEmpty()) {
                    fileUri = uris.first()
                    text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                    originLabel = "系统分享对话文件"
                }
            }
        }

        // Merge subject into text if the body is short and not a pure URL share
        val combinedText = if (sharedUrl == null && subjectHint.isNotBlank() && text.isNotBlank() && !text.startsWith(subjectHint)) {
            if (text.length < 120) "# $subjectHint\n\n$text" else text
        } else {
            text
        }

        if (sharedUrl.isNullOrBlank() && combinedText.isBlank() && fileUri == null && imageUris.isEmpty()) {
            return null
        }

        val detectedSource = ConversationParser.detectSource(
            text = "$subjectHint\n${sharedUrl.orEmpty()}\n$combinedText",
            fileName = fileUri?.lastPathSegment,
            referrerHint = effectiveReferrer
        )
        val detectedCategory = when {
            !sharedUrl.isNullOrBlank() -> "链接对话研习"
            combinedText.isNotBlank() || subjectHint.isNotBlank() ->
                ConversationParser.classifyQuickCategory(combinedText, subjectHint)
            imageUris.isNotEmpty() -> "截图多模态研习"
            else -> "文件导入研习"
        }

        return IncomingSharePayload(
            id = sequence.getAndIncrement(),
            action = action,
            sharedText = combinedText,
            subjectHint = subjectHint,
            sharedUrl = sharedUrl,
            sharedFileUri = fileUri,
            sharedImageUris = imageUris,
            detectedSource = detectedSource,
            detectedCategory = detectedCategory,
            originLabel = originLabel,
            autoAnalyze = true
        )
    }

    private fun isDocumentMime(mimeType: String): Boolean =
        mimeType.contains("json") ||
            mimeType.contains("markdown") ||
            mimeType.contains("octet-stream") ||
            mimeType == "text/plain" ||
            mimeType == "text/x-markdown"

    private fun extractClipDataText(clipData: ClipData?): String? {
        if (clipData == null || clipData.itemCount == 0) return null
        val sb = StringBuilder()
        for (i in 0 until clipData.itemCount) {
            val itemText = clipData.getItemAt(i)?.text?.toString()?.trim()
            if (!itemText.isNullOrBlank()) {
                if (sb.isNotEmpty()) sb.append("\n")
                sb.append(itemText)
            }
        }
        return sb.toString().takeIf { it.isNotBlank() }
    }

    private fun extractFirstClipUri(clipData: ClipData?): Uri? {
        if (clipData == null || clipData.itemCount == 0) return null
        for (i in 0 until clipData.itemCount) {
            val uri = clipData.getItemAt(i)?.uri
            if (uri != null) return uri
        }
        return null
    }
}

/**
 * Dedicated Android System Share Intent Receiver Activity.
 * Appears in the system Share Sheet ("墨悟 · 存入并分析") and text-selection menu ("用墨悟分析"),
 * validates incoming conversation text / files / screenshots, preserves temporary content URI
 * read grants, and forwards immediately into [MainActivity] to auto-trigger the analysis engine.
 */
class ShareReceiverActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val incoming = intent
        if (incoming != null && ShareIntentParser.isShareIntent(incoming)) {
            val forwardIntent = Intent(incoming).apply {
                setClass(this@ShareReceiverActivity, MainActivity::class.java)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                putExtra(ShareIntentParser.EXTRA_MOWU_SHARE_FORWARDED, true)
                referrer?.toString()?.let { ref ->
                    putExtra(ShareIntentParser.EXTRA_MOWU_REFERRER, ref)
                }
                // Preserve ClipData so temporary content:// URI read grants survive handoff
                if (clipData == null && incoming.clipData != null) {
                    clipData = incoming.clipData
                }
            }
            startActivity(forwardIntent)
        }
        finish()
    }
}
