package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AccountType
import com.example.data.UserAccount
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.UUID

private const val AI_TAG = "CampusAiViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_IMAGE_EDGE_PX = 1024

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

data class CampusAiChatTurn(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val imageBitmap: Bitmap? = null,
    val imageLabel: String? = null
)

class CampusAiViewModel : ViewModel() {

    private val campusSystemInstruction by lazy {
        content {
            text(
                "You are CampusOne AI, an academic and campus communication assistant for Madhav Institute of Technology and Science (MITS). " +
                    "Help students with coursework explanations, lecture note summaries, exam preparation, and respectful messages to peers or faculty. " +
                    "Help faculty with drafting clear campus notices, lecture outlines, and student guidance. " +
                    "Keep answers accurate, structured, and concise."
            )
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = campusSystemInstruction
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency low safely.
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val conversationHistory = mutableListOf<Content>()
    private var activeGenerationJob: Job? = null

    private val _uiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val uiState: StateFlow<AiUiState> = _uiState.asStateFlow()

    private val _turns = MutableStateFlow<List<CampusAiChatTurn>>(emptyList())
    val turns: StateFlow<List<CampusAiChatTurn>> = _turns.asStateFlow()

    private val _attachedImage = MutableStateFlow<Pair<Bitmap, String>?>(null)
    val attachedImage: StateFlow<Pair<Bitmap, String>?> = _attachedImage.asStateFlow()

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(AI_TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    fun attachImageFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                decodeDownscaledBitmap(appContext, uri)
            }
            if (decoded != null) {
                _attachedImage.value = decoded to "Attached image"
            } else {
                _uiState.value = AiUiState.Error("Unable to read the selected image.")
            }
        }
    }

    fun clearAttachedImage() {
        _attachedImage.value = null
    }

    fun clearConversation() {
        activeGenerationJob?.cancel()
        conversationHistory.clear()
        _turns.value = emptyList()
        _attachedImage.value = null
        _uiState.value = AiUiState.Idle
    }

    fun sendPrompt(prompt: String, me: UserAccount) {
        val trimmed = prompt.trim()
        val pendingBitmapPair = _attachedImage.value
        val bitmap = pendingBitmapPair?.first
        if (trimmed.isBlank() && bitmap == null) return

        val effectivePrompt = trimmed.ifBlank { "Analyze this image and explain the key points clearly." }
        val profileHeader = buildString {
            append("[Context: ")
            append(if (me.accountType == AccountType.FACULTY.name) "Faculty" else "Student")
            if (me.branch.isNotBlank()) append(", Branch/Dept: ${me.branch}")
            if (me.semester.isNotBlank() && me.accountType == AccountType.STUDENT.name) {
                append(", ${me.semester}")
            }
            if (me.designation.isNotBlank() && me.accountType == AccountType.FACULTY.name) {
                append(", ${me.designation}")
            }
            append("]\n")
        }

        _turns.value = _turns.value + CampusAiChatTurn(
            isUser = true,
            text = effectivePrompt,
            imageBitmap = bitmap,
            imageLabel = pendingBitmapPair?.second
        )
        _attachedImage.value = null

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _uiState.value = AiUiState.Loading
            try {
                val modelInputContent = content("user") {
                    if (bitmap != null) {
                        image(bitmap)
                    }
                    text(profileHeader + effectivePrompt)
                }

                val replyText = runWithFallback { model ->
                    // Reset visible stream buffer on fallback retry
                    _uiState.value = AiUiState.Loading
                    val chat = model.startChat(history = conversationHistory.toList())
                    val accumulatedText = StringBuilder()
                    chat.sendMessageStream(modelInputContent).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulatedText.append(delta)
                            _uiState.value = AiUiState.Streaming(accumulatedText.toString())
                        }
                    }
                    accumulatedText.toString()
                }

                if (replyText.isNotBlank()) {
                    conversationHistory.add(content("user") { text(profileHeader + effectivePrompt) })
                    conversationHistory.add(content("model") { text(replyText) })
                    _turns.value = _turns.value + CampusAiChatTurn(
                        isUser = false,
                        text = replyText
                    )
                    _uiState.value = AiUiState.Success(replyText)
                    if (BuildConfig.DEBUG) {
                        Log.d(AI_TAG, "Received AI reply (${replyText.length} chars)")
                    }
                } else {
                    _uiState.value = AiUiState.Error("Gemini returned an empty response. Please try again.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(AI_TAG, "Gemini streaming timed out after fallback attempt", e)
                _uiState.value = AiUiState.Error("Request timed out. Please check your connection and try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(AI_TAG, "Firebase AI generation failed", e)
                _uiState.value = AiUiState.Error(
                    e.localizedMessage ?: "Unable to reach Gemini right now."
                )
            }
        }
    }

    private fun decodeDownscaledBitmap(context: Context, uri: Uri): Bitmap? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) return null

            var sampleSize = 1
            while (rawW / sampleSize > MAX_IMAGE_EDGE_PX * 2 || rawH / sampleSize > MAX_IMAGE_EDGE_PX * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val maxDim = maxOf(decoded.width, decoded.height)
            if (maxDim <= MAX_IMAGE_EDGE_PX) {
                decoded
            } else {
                val scale = MAX_IMAGE_EDGE_PX.toFloat() / maxDim.toFloat()
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                if (scaled !== decoded) decoded.recycle()
                scaled
            }
        }.getOrNull()
    }
}
