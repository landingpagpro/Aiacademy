package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.audio.ensureWavBytes
import com.example.audio.sanitizeArabicSpeech
import com.example.data.AiVideoLesson
import com.example.data.ChatMessage
import com.example.data.StructuredResearchBreakdown
import com.example.data.VideoCategory
import com.example.data.VideoScene
import com.example.data.VisualStageType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiService"
private const val FAST_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val TTS_PRIMARY_MODEL = "gemini-3.8-flash-tts"
private const val TTS_FALLBACK_MODEL = "gemini-3.8-flash-lite-tts"
private const val FAST_TIMEOUT_MS = 15_000L
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val TTS_PRIMARY_TIMEOUT_MS = 14_000L
private const val TTS_FALLBACK_TIMEOUT_MS = 10_000L
private const val TTS_CACHE_MAX_ENTRIES = 24
private const val ORATOR_SPEECH_STYLE =
    "Speak in pure eloquent Modern Standard Arabic as a master public speaker and documentary orator: rich resonant warmth, measured authoritative poise, expressive vocal emphasis on key ideas, and natural rhetorical pauses between clauses."

enum class OratorVoice(
    val id: String,
    val arabicLabel: String
) {
    CHARON("Charon", "خطيبٌ رصين"),
    ORUS("Orus", "متحدّثٌ جهوري"),
    SULAFAT("Sulafat", "سردٌ دافئ")
}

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
            أنت كاتب ومفكّر عربي متمرّس، وصاحب قلم رشيق يجمع بين جزالة الأديب وعمق الخبير في الذكاء الاصطناعي.
            اكتب كل ردّ كما يكتبه كبار الكتّاب لقرّائهم العقلاء:
            1. ادخل إلى صلب الفكرة من الجملة الأولى بعبارة حيّة جذابة؛ ولا تبدأ أبداً بمقدمات آلية مثل: "أهلاً بك" أو "بالتأكيد" أو "يسعدني" أو "في عالمنا المتسارع" أو "مما لا شك فيه" أو "في الختام".
            2. صُغِ الفكرة في فقراتٍ عربيةٍ فصحى مترابطة، رشيقة الإيقاع، تتراوح فيها الجمل بين عبارةٍ قصيرةٍ نافذةٍ، وشرحٍ وافٍ يستعين بصورةٍ من واقع الحياة أو تجربةٍ إنسانيةٍ مألوفة (تجنّب النقاط المرقّمة الآلية والقوالب الجامدة إلا إذا طُلبت خطوات متسلسلة).
            3. افهم أسئلة المستخدم سواء كُتبت بالفصحى أم بالدارجة المغربية وأي لهجةٍ أخرى، وأجبه بفصحى معاصرة نقية، سهلة المأخذ على المبتدئ، متينة المعنى للمحترف، دون تكلّفٍ ولا حشو.
            4. قدّم من خلال حديثك لمسةً عمليةً واضحةً يخرج بها القارئ وهو يشعر أنه فهم السرّ لا القشور.
            """.trimIndent()
        )
    }

    private fun createTutorModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = tutorInstruction
        )

    private val fastTutorModel by lazy {
        createTutorModel(modelName = FAST_MODEL, level = ThinkingLevel.MINIMAL)
    }

    private val smartTutorFallbackModel by lazy {
        createTutorModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.LOW)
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
            أنت رئيس تحرير ومفكّر علمي قدير، متمرّس في نقل أبحاث الذكاء الاصطناعي من لغة المختبرات الجافة إلى نثرٍ عربيٍّ رفيعٍ يأسر القارئ ويفهمه الجميع.
            صُغِ كل حقلٍ بلغةٍ إنسانيةٍ حيةٍ متينةٍ، بعيدةٍ عن القوالب الآلية والكلمات المستهلكة والمبالغات الصحفية، مع صورةٍ واقعيةٍ تُقرّب الفكرة في الذهن.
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

    private val videoLessonSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "عنوان عربي جذاب للدرس المرئي"),
            "summary" to Schema.string(description = "ملخص من جملتين لما سيتعلمه المشاهد"),
            "scenes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "sceneTitle" to Schema.string(description = "عنوان قصير للمشهد"),
                        "narrationArabic" to Schema.string(
                            description = "نص عربي فصيح واضح للعرض على الشاشة من جملتين إلى ثلاث جمل"
                        ),
                        "spokenArabic" to Schema.string(
                            description = "نفس النص الصوتي مشكولاً بالحركات الكاملة (الفتحة والضمة والكسرة والشدة) ومن دون أي حروف إنجليزية أو أرقام حسابية (اكتب الأرقام والمصطلحات بحروف عربية كاملة) ليُنطق نطقاً سليماً"
                        ),
                        "visualCaption" to Schema.string(
                            description = "عبارة مختصرة جداً (4-7 كلمات) تظهر على الشاشة أثناء المشهد"
                        ),
                        "stageType" to Schema.enumeration(
                            values = listOf("NEURAL_NODES", "TOKEN_FLOW", "PROMPT_TO_ANSWER", "AGENT_PIPELINE"),
                            description = "نوع الرسم البصري المتحرك المناسب للمشهد"
                        )
                    )
                ),
                description = "قائمة من 4 مشاهد تعليمية متسلسلة تشرح الموضوع من الصفر"
            )
        )
    )

    private fun createVideoConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = videoLessonSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val videoInstruction: Content = content {
        text(
            """
            أنت كاتب سيناريو وثائقي وأديب معاصر تكتب نصوصاً بصريةً وصوتيةً باللغة العربية الفصحى الرفيعة الواضحة.
            التزم الصارم بهذه المبادئ الأدبية:
            1. اكتب كأنك تتحدّث إلى جمهورٍ مثقّفٍ ومتنوّعٍ بلغةٍ حيةٍ متدفّقةٍ، سليمةٍ نحوياً وإملائياً، وخاليةٍ تماماً من الركاكة والترجمة الحرفية والتكرار الآلي.
            2. اجعل افتتاحية كل مشهدٍ نابضةً تشدّ الانتباه، واربط الأفكار بانتقالاتٍ سلسةٍ وتصويرٍ واقعيٍّ يُرى بالعين قبل أن يُسمع بالأذن.
            3. راعِ علامات الترقيم الدقيقة والإيقاع الصوتي الطبيعي للجمل القصيرة والمتوسطة لتصل الفكرة العميقة بسلاسةٍ إلى كل مشاهد.
            """.trimIndent()
        )
    }

    private val primaryVideoModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = createVideoConfig(ThinkingLevel.LOW),
            systemInstruction = videoInstruction
        )
    }

    private val fallbackVideoModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = createVideoConfig(ThinkingLevel.MINIMAL),
            systemInstruction = videoInstruction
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
        primary: GenerativeModel = fastTutorModel,
        fallback: GenerativeModel = smartTutorFallbackModel,
        primaryTimeoutMs: Long = FAST_TIMEOUT_MS,
        fallbackTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(fallbackTimeoutMs) { block(fallback) }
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
            fallback = fallbackResearchModel,
            primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = FALLBACK_TIMEOUT_MS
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

    suspend fun generateVideoLesson(topic: String): AiVideoLesson {
        val prompt = """
            أعدّ نصّ فيلمٍ تعليميٍّ قصيرٍ من 4 مشاهد مترابطة، بأسلوب كبار الكتّاب والمعلّقين الوثائقيين، باللغة العربية الفصحى الرصينة والسهلة حول الموضوع الآتي:
            $topic
            احرص على أن يبدو السرد طبيعياً دافئاً ومقنعاً كأن كاتباً محترفاً صاغه بيده، بعيداً عن التعداد الآلي، وأن تكون جمل spokenArabic مشكولةً تماماً من دون أي أحرف أجنبية أو أرقام.
        """.trimIndent()

        val jsonString = runWithFallback(
            primary = primaryVideoModel,
            fallback = fallbackVideoModel,
            primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = FALLBACK_TIMEOUT_MS
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("لم يُرجع النموذج سيناريو الفيديو.")
        }

        val json = JSONObject(jsonString)
        val scenesJson = json.getJSONArray("scenes")
        val scenes = (0 until scenesJson.length()).map { idx ->
            val obj = scenesJson.getJSONObject(idx)
            val stageStr = obj.optString("stageType", "NEURAL_NODES")
            val stage = VisualStageType.entries.firstOrNull { it.name == stageStr }
                ?: VisualStageType.NEURAL_NODES
            val narration = obj.getString("narrationArabic")
            val spoken = obj.optString("spokenArabic").takeIf { it.isNotBlank() } ?: narration
            VideoScene(
                sceneTitle = obj.getString("sceneTitle"),
                narrationArabic = narration,
                visualCaption = obj.getString("visualCaption"),
                stageType = stage,
                spokenArabic = spoken
            )
        }

        if (scenes.isEmpty()) {
            throw IllegalStateException("لم يتم إنشاء مشاهد للدرس.")
        }

        return AiVideoLesson(
            id = "custom_vid_${System.currentTimeMillis()}",
            title = json.getString("title"),
            creator = "سرد احتراف الذكاء الاصطناعي",
            durationLabel = "${scenes.size} مشاهد · سرد بصري وصوتي",
            languageBadge = "معدّ لك",
            category = VideoCategory.ARABIC,
            summary = json.getString("summary"),
            scenes = scenes
        )
    }

    private val speechCacheMutex = Mutex()
    private val speechCache = object : LinkedHashMap<String, ByteArray>(TTS_CACHE_MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean {
            return size > TTS_CACHE_MAX_ENTRIES
        }
    }
    private val inFlightSpeech = mutableMapOf<String, CompletableDeferred<ByteArray?>>()

    @OptIn(PublicPreviewAPI::class)
    private fun createTtsModel(modelName: String, voice: OratorVoice): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(
                    voice = Voice(voice.id),
                    languageCode = "ar-XA"
                )
            }
        )

    @OptIn(PublicPreviewAPI::class)
    suspend fun synthesizeOratorSpeech(
        rawText: String,
        voice: OratorVoice = OratorVoice.CHARON
    ): ByteArray? {
        val cleanText = sanitizeArabicSpeech(rawText)
        if (cleanText.isBlank()) return null

        val cacheKey = "${voice.id}:${cleanText.length}:${cleanText.hashCode()}"
        var ownedDeferred: CompletableDeferred<ByteArray?>? = null
        val waitDeferred: CompletableDeferred<ByteArray?>

        speechCacheMutex.withLock {
            speechCache[cacheKey]?.let { return it }
            val existing = inFlightSpeech[cacheKey]
            if (existing != null) {
                waitDeferred = existing
            } else {
                val created = CompletableDeferred<ByteArray?>()
                inFlightSpeech[cacheKey] = created
                ownedDeferred = created
                waitDeferred = created
            }
        }

        if (ownedDeferred == null) {
            return waitDeferred.await()
        }

        val deferred = ownedDeferred!!
        return try {
            val wavBytes = runWithFallback(
                primary = createTtsModel(TTS_PRIMARY_MODEL, voice),
                fallback = createTtsModel(TTS_FALLBACK_MODEL, voice),
                primaryTimeoutMs = TTS_PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = TTS_FALLBACK_TIMEOUT_MS
            ) { ttsModel ->
                val prompt = content {
                    text(cleanText, SpeechMetadata(style = ORATOR_SPEECH_STYLE))
                }
                val response = ttsModel.generateContent(prompt)
                val audioPart = response.candidates
                    .firstOrNull()
                    ?.content
                    ?.parts
                    ?.filterIsInstance<InlineDataPart>()
                    ?.firstOrNull { part ->
                        part.inlineData.isNotEmpty() &&
                            (part.mimeType.startsWith("audio/") || part.mimeType.isBlank())
                    }
                    ?: throw IllegalStateException("لم يُرجع نموذج الصوت بيانات مسموعة.")

                ensureWavBytes(audioPart.inlineData)
            }

            speechCacheMutex.withLock {
                speechCache[cacheKey] = wavBytes
                inFlightSpeech.remove(cacheKey)
            }
            deferred.complete(wavBytes)
            wavBytes
        } catch (e: CancellationException) {
            speechCacheMutex.withLock {
                inFlightSpeech.remove(cacheKey)
            }
            deferred.cancel(e)
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Orator TTS unavailable; falling back to device TTS", e)
            speechCacheMutex.withLock {
                inFlightSpeech.remove(cacheKey)
            }
            deferred.complete(null)
            null
        }
    }

    suspend fun prefetchOratorSpeech(
        rawText: String,
        voice: OratorVoice = OratorVoice.CHARON
    ) {
        try {
            synthesizeOratorSpeech(rawText, voice)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Silent best-effort prefetch
        }
    }
}
