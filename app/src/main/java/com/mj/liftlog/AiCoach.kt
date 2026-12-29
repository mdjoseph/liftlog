package com.mj.liftlog

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException

/**
 * The optional AI summary on top of the rule-based review, written by Google's Gemini Nano
 * running on the phone itself (Android's AICore service). Nothing is sent over the internet.
 * Phones without AICore just don't get the summary; the rule-based review is unaffected.
 */
object AiCoach {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class Unavailable(val why: String) : State
        /** The model exists for this phone but isn't downloaded yet. */
        data object NeedsDownload : State
        data class Downloading(val done: Long, val total: Long) : State
        data object Writing : State
        data class Done(val parts: AiPrompt.Parts) : State
        data class Failed(val why: String) : State
    }

    /** Summaries already written this app session, keyed by the exact prompt. */
    private val cache = HashMap<String, AiPrompt.Parts>()

    fun cached(task: AiPrompt.Task): AiPrompt.Parts? = cache[key(task)]

    private fun key(t: AiPrompt.Task) = t.system + "\u0000" + t.prompt

    /**
     * Writes the summary for [prompt], reporting progress through [onState].
     * The model is only downloaded when [allowDownload] is true (the user tapped the button).
     */
    suspend fun run(task: AiPrompt.Task, allowDownload: Boolean, fresh: Boolean = false, onState: (State) -> Unit) {
        if (!fresh) cache[key(task)]?.let { onState(State.Done(it)); return }
        onState(State.Checking)
        val model = try {
            Generation.getClient()
        } catch (e: Throwable) {
            onState(State.Unavailable(NO_AICORE)); return
        }
        try {
            var status = try {
                model.checkStatus()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                FeatureStatus.UNAVAILABLE
            }
            if (status == FeatureStatus.UNAVAILABLE) {
                onState(State.Unavailable(NO_AICORE)); return
            }
            if (status != FeatureStatus.AVAILABLE) {
                if (!allowDownload) {
                    onState(State.NeedsDownload); return
                }
                var total = 0L
                model.download().collect { d ->
                    when (d) {
                        is DownloadStatus.DownloadStarted -> {
                            total = d.bytesToDownload
                            onState(State.Downloading(0, total))
                        }
                        is DownloadStatus.DownloadProgress -> onState(State.Downloading(d.totalBytesDownloaded, total))
                        is DownloadStatus.DownloadFailed -> throw d.e
                        else -> Unit
                    }
                }
                status = model.checkStatus()
                if (status != FeatureStatus.AVAILABLE) {
                    onState(State.Failed("The model download hasn't finished yet. Try again in a minute.")); return
                }
            }

            onState(State.Writing)
            val systemOk = runCatching { model.isSystemPromptAvailable() }.getOrDefault(false)
            val request = if (systemOk) {
                generateContentRequest(SystemInstruction(task.system), TextPart(task.prompt)) { tune() }
            } else {
                generateContentRequest(TextPart(task.system + "\n\n" + task.prompt)) { tune() }
            }
            val reply = model.generateContent(request).candidates.firstOrNull()?.text.orEmpty()
            val parts = AiPrompt.parse(reply, task.listHeader)
            if (parts.summary.isBlank()) {
                onState(State.Failed("The model returned an empty answer. Try again.")); return
            }
            cache[key(task)] = parts
            onState(State.Done(parts))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            onState(State.Failed(e.message?.take(160) ?: e.javaClass.simpleName))
        } finally {
            runCatching { model.close() }
        }
    }

    /** Low randomness and a fixed seed, so the same workout reads much the same each time. */
    private fun com.google.mlkit.genai.prompt.GenerateContentRequest.Builder.tune() {
        temperature = 0.2f
        topK = 16
        seed = 7
        maxOutputTokens = 600
    }

    private const val NO_AICORE =
        "This phone doesn't offer Google's on-device AI (AICore), so only the rule-based review is available."
}
