package com.utoronto.weidong.omnilearn.models

/**
 * Data model for global user preferences and learning profile.
 */
data class User(
    val userId: String = "",
    val globalTags: List<String> = listOf(), // e.g., ["ADHD-Friendly", "International-Student"]
    val aiSummaryPreference: String = "",    // AI-generated persona from feedback
    val totalExp: Long = 0                   // Gamification progress
)