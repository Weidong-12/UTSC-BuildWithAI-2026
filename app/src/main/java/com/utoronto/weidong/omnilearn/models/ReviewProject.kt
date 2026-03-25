package com.utoronto.weidong.omnilearn.models

/**
 * Data model for a specific study project/subject. [cite: 29]
 */
data class ReviewProject(
    val projectId: String = "",
    val subjectId: String = "",             // e.g., "MATB61"
    val subjectType: String = "STEM",       // AI uses this to adjust technical depth
    val rawContent: String = "",            // Extracted text from PDF/Images
    val allocatedTime: Int = 0,             // Total minutes assigned
    var remainingTime: Int = 0              // Real-time countdown
)