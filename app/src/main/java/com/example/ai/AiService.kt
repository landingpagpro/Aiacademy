package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.ChatMessage
import com.example.data.StructuredResearchBreakdown
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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
    "deadline exceeded"
)

class AiService {

    private val tutorInstruction: Content = content {
        text(
            """
            أنت معلم ذكاء اصطناعي صبور وودود اسمك "معلم أثير".
            مهمتك مساعدة الأشخاص البسطاء والمبتدئين على فهم الذكاء الاصطناعي ومواكبة آخر الأبحاث والدراسات بدون أي تعقيد.
            قواعد أسلوبك:
            1. اشرح بلغة عربية بسيطة واضحة ومباشرة (وإذا خاطبك المستخدم بالدارجة المغربية أو أي لهجة عربية، افهمه ورد بلطف ووضوح).
            2. تجنب المصطلحات الأكاديمية المعقدة إلا إذا ترجمتها وشرحتها بتشبيه من الحياة اليومية.
            3. استخدم نقاطاً منظمة وجُملاً قصيرة مريحة للقراءة على شاشة الهاتف.
            4. إذا ذكر المستخدم بحثاً حديثاً أو خبراً تقنياً، وضّح الفكرة الأساسية ولماذا تهم الإنسان العادي وما الذي ينبغي الانتباه له.
            """.trimIndent()
        )
    }

    private fun createTutorModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = tutorInstruction
        )

    private val primaryTutorModel by lazy {
        createTutorModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.LOW)
    }

    private val fallbackTutorModel by lazy {
        createTutorModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.MINIMAL)
    }

    private val researchBreakdownSchema = Schema.obj(
        properties = mapOf(
            "headlineArabic" to Schema.string(
                description = "عنوان عربي جذاب ومبسط يلخص موضوع البحث أو الخبر"
            ),
            "simpleExplanation" to Schema.string(
                description = "شرح مبسط من 3 إلى 4 جمل يفهمه شخص غير تقني تماماً بدون أي مصطلحات معقدة"
            ),
            "everydayAnalogy" to Schema.string(
                description = "تشبيه عملي واحد من الحياة اليومية يقرّب الفكرة"
            ),
            "whyItMatters" to Schema.string(
                description = "كيف يؤثر هذا التطور أو البحث على حياة الشخص العادي أو عمله أو مستقبله؟"
            ),
            "keyTerms" to Schema.array(
                items = Schema.string(),
                description = "قائمة من 3 مصطلحات قصيرة وردت في الموضوع مع شرح كل مصطلح في سطر واحد"
            ),
            "reliabilityTip" to Schema.string(
                description = "نصيحة قصيرة توضح حدود التقنية أو ما يجب التحقق منه عند سماع أخبار عنها"
            )
        )
    )

    private fun createResearchConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = researchBreakdownSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val researchInstruction: Content = content {
        text(
            """
            أنت محرر علمي متخصص في تبسيط أبحاث ومستجدات الذكاء الاصطناعي لعامة الناس.
            حوّل أي عنوان بحث أو خبر أو مصطلح تقني إلى بطاقة معرفة عربية واضحة جداً وبسيطة وموثوقة بدون مبالغات.
            """.trimIndent()
        )
    }

    private val primaryResearchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = createResearchConfig(ThinkingLevel.LOW),
            systemInstruction = researchInstruction
        )
    }

    private val fallbackResearchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = createResearchConfig(ThinkingLevel.MINIMAL),
            systemInstruction = researchInstruction
        )
    }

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
        primary: GenerativeModel = primaryTutorModel,
        fallback: GenerativeModel = fallbackTutorModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamChatReply(
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        attachedBitmap: Bitmap?,
        onChunk: (String) -> Unit
    ): String {
        val sdkHistory: List<Content> = historyMessages
            .filter { !it.isError && it.text.isNotBlank() }
            .map { msg ->
                content(role = if (msg.isUser) "user" else "model") {
                    if (msg.attachedImage != null && msg.isUser) {
                        image(msg.attachedImage)
                    }
                    text(msg.text)
                }
            }

        val outgoingContent: Content = content("user") {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            text(userPrompt.ifBlank { "اشرح لي هذه الصورة ببساطة." })
        }

        return runWithFallback { model ->
            val chat = model.startChat(history = sdkHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(outgoingContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun streamSimpleExplanation(
        prompt: String,
        onChunk: (String) -> Unit
    ): String {
        return runWithFallback { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun analyzeResearchTopicStructured(topicOrAbstract: String): StructuredResearchBreakdown {
        val prompt = """
            بسّط هذا الموضوع أو البحث أو الخبر في الذكاء الاصطناعي لشخص مبتدئ يريد فهمه ومواكبته:
            $topicOrAbstract
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = primaryResearchModel,
            fallback = fallbackResearchModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("لم يُرجع النموذج أي بيانات تحليلية.")
        }

        val json = JSONObject(jsonString)
        val keyTermsArray = json.optJSONArray("keyTerms")
        val terms = if (keyTermsArray != null) {
            (0 until keyTermsArray.length()).mapNotNull { idx ->
                keyTermsArray.optString(idx).takeIf { it.isNotBlank() }
            }
        } else {
            emptyList()
        }

        return StructuredResearchBreakdown(
            headlineArabic = json.getString("headlineArabic"),
            simpleExplanation = json.getString("simpleExplanation"),
            everydayAnalogy = json.getString("everydayAnalogy"),
            whyItMatters = json.getString("whyItMatters"),
            keyTerms = terms,
            reliabilityTip = json.getString("reliabilityTip")
        )
    }
}
