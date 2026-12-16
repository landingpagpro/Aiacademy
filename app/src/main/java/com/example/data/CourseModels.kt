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
