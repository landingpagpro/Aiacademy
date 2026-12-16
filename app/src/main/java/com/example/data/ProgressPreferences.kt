package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aether_ai_progress")

class ProgressPreferences(private val context: Context) {

    companion object {
        private val COMPLETED_LESSONS = stringSetPreferencesKey("completed_lessons")
        private val BOOKMARKED_RESEARCH = stringSetPreferencesKey("bookmarked_research")
    }

    val completedLessonIds: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[COMPLETED_LESSONS] ?: emptySet()
    }

    val bookmarkedResearchIds: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[BOOKMARKED_RESEARCH] ?: emptySet()
    }

    suspend fun toggleLessonCompleted(lessonId: String, markCompleted: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[COMPLETED_LESSONS] ?: emptySet()
            prefs[COMPLETED_LESSONS] = if (markCompleted) {
                current + lessonId
            } else {
                current - lessonId
            }
        }
    }

    suspend fun toggleResearchBookmark(researchId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[BOOKMARKED_RESEARCH] ?: emptySet()
            prefs[BOOKMARKED_RESEARCH] = if (researchId in current) {
                current - researchId
            } else {
                current + researchId
            }
        }
    }
}
