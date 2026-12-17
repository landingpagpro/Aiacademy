package com.example.data

import android.graphics.Bitmap

data class QuizQuestion(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class Lesson(
    val id: String,
    val moduleNumber: Int,
    val moduleTitle: String,
    val orderInModule: Int,
    val title: String,
    val subtitle: String,
    val durationMinutes: Int,
    val levelLabel: String,
    val simpleExplanation: List<String>,
    val everydayAnalogy: String,
    val keyTakeaways: List<String>,
    val examplePrompt: String,
    val quiz: List<QuizQuestion>
)

data class CourseModule(
    val number: Int,
    val title: String,
    val description: String,
    val lessons: List<Lesson>
)

enum class ResearchCategory(val label: String) {
    ALL("الكل"),
    REASONING("نماذج التفكير"),
    AGENTS("الوكلاء الأذكياء"),
    EFFICIENCY("السرعة والهاتف"),
    SCIENCE("الطب والعلوم"),
    SAFETY("الأمان والموثوقية")
}

data class ResearchMilestone(
    val id: String,
    val title: String,
    val englishTag: String,
    val eraLabel: String,
    val category: ResearchCategory,
    val plainSummary: String,
    val whyItMatters: String,
    val aiDeepDivePrompt: String
)

data class GlossaryTerm(
    val id: String,
    val arabicName: String,
    val englishTerm: String,
    val category: String,
    val simpleDefinition: String,
    val everydayAnalogy: String
)

data class StructuredResearchBreakdown(
    val headlineArabic: String,
    val simpleExplanation: String,
    val everydayAnalogy: String,
    val whyItMatters: String,
    val keyTerms: List<String>,
    val reliabilityTip: String
)

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val attachedImage: Bitmap? = null,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

enum class VideoCategory(val label: String) {
    ALL("الكل"),
    BUILD_AND_EARN("المواقع والتطبيقات والربح"),
    ARABIC("شروحات عربية"),
    VISUAL("شروحات بصرية"),
    DEEP("دراسات معمّقة")
}

enum class VisualStageType {
    NEURAL_NODES,
    TOKEN_FLOW,
    PROMPT_TO_ANSWER,
    AGENT_PIPELINE
}

data class VideoScene(
    val sceneTitle: String,
    val narrationArabic: String,
    val visualCaption: String,
    val stageType: VisualStageType = VisualStageType.NEURAL_NODES,
    val spokenArabic: String = narrationArabic
)

data class AiVideoLesson(
    val id: String,
    val title: String,
    val creator: String,
    val durationLabel: String,
    val languageBadge: String,
    val category: VideoCategory,
    val summary: String,
    val scenes: List<VideoScene>
)
