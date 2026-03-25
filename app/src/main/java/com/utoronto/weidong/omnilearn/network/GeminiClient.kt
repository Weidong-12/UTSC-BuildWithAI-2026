package com.utoronto.weidong.omnilearn.network

import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import com.utoronto.weidong.omnilearn.BuildConfig

object GeminiClient {
    // 🌟 核心：有了新版 SDK，gemini-1.5-flash 绝对能完美运行！
    private val generativeModel = GenerativeModel(
        modelName = "gemini-2.5-flash",
        apiKey = BuildConfig.GEMINI_API_KEY
    )

    /**
     * 终极多模态引擎：完美通吃 文本 + 图片 + PDF + 语音
     */
    suspend fun getAdaptedContent(prompt: String, mediaData: ByteArray? = null, mimeType: String? = null): String? {
        return try {
            if (mediaData != null && mimeType != null) {
                // 如果有附件，使用多模态 content 块，直接塞入字节流
                val inputContent = content {
                    blob(mimeType, mediaData)
                    text(prompt)
                }
                val response = generativeModel.generateContent(inputContent)
                response.text
            } else {
                // 纯文本请求
                val response = generativeModel.generateContent(prompt)
                response.text
            }
        } catch (e: Exception) {
            "System Error: Details: ${e.message}"
        }
    }
}