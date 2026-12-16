package com.example.data

import android.util.Log
import com.example.domain.AndroidProjectAssembler
import com.example.domain.GeneratedAndroidPort
import com.example.domain.RepoInspectionReport
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

private const val TAG = "AiAndroidPortService"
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
    "deadline exceeded",
    "timed out",
    "timeout"
)

data class SourceFileSample(
    val path: String,
    val content: String
)

class AiAndroidPortService {

    private val portResponseSchema = Schema.obj(
        properties = mapOf(
            "appName" to Schema.string(
                description = "Short clean Android app name (max 24 chars, no emojis)."
            ),
            "packageName" to Schema.string(
                description = "Valid lowercase Android package name like com.repo2apk.port.appname"
            ),
            "conceptSummaryAr" to Schema.string(
                description = "Clear Arabic summary (2-3 sentences) explaining the exact idea, purpose, and workflows of the source code/project and how the Android app reproduces them."
            ),
            "mappedFeaturesAr" to Schema.array(
                items = Schema.string(),
                description = "3 to 6 concise Arabic bullet strings describing the exact features and tasks reproduced in the Android equivalent."
            ),
            "architectureNotesAr" to Schema.string(
                description = "Short Arabic technical note explaining how the original features and logic were adapted into native Kotlin & Jetpack Compose."
            ),
            "mainActivityKt" to Schema.string(
                description = "Complete, compilable Kotlin Jetpack Compose MainActivity.kt (120-200 lines) using ONLY standard AndroidX Compose Material3, Foundation, Runtime, and Material Icons Filled APIs (no third-party libraries, no R.* references). Must define class MainActivity : ComponentActivity() and implement an interactive Material 3 Compose app reproducing the core features and tasks of the source project."
            )
        )
    )

    private val sharedSystemInstruction = content {
        text(
            """
            You are a senior Android Jetpack Compose engineer specializing in cross-platform software porting.
            You can read ANY programming language or project type (Web/React/Vue/HTML/JS, Python, Swift/iOS, C/C++/C#, Rust, Go, PHP, Ruby, Bash, desktop tools, CLI scripts, APIs, games, utilities), understand its core concept, features, data structures, and user tasks, and produce an authentic, working, compilable native Android Jetpack Compose equivalent inside MainActivity.kt.

            STRICT KOTLIN COMPILATION RULES FOR mainActivityKt:
            1. Keep MainActivity.kt self-contained and clean (around 120-200 lines) so it compiles on Android Gradle Plugin 8.7 + Kotlin 2.0 + Compose BOM 2024.10.01 without errors.
            2. Use ONLY standard libraries available in:
               - android.os.Bundle
               - androidx.activity.ComponentActivity
               - androidx.activity.compose.setContent
               - androidx.compose.foundation.* / androidx.compose.foundation.layout.* / androidx.compose.foundation.lazy.*
               - androidx.compose.material3.*
               - androidx.compose.material.icons.Icons and androidx.compose.material.icons.filled.*
               - androidx.compose.runtime.*
               - androidx.compose.ui.*
               - kotlin.* / java.util.* / java.text.*
            3. NEVER import R, Coil, Retrofit, Hilt, Room, Navigation, or any external third-party library.
            4. NEVER reference R.drawable.* or R.string.*. Put UI strings directly in Kotlin.
            5. Annotate Composables using experimental Material 3 APIs (such as TopAppBar, FilterChip, ModalBottomSheet) with @OptIn(ExperimentalMaterial3Api::class).
            6. Faithfully reproduce the SAME features, tasks, inputs, calculations, state management, and interactions from the source code/project inside an interactive Material 3 UI.
            7. Write conceptSummaryAr, mappedFeaturesAr, and architectureNotesAr in clear, natural Arabic.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = portResponseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = sharedSystemInstruction
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = sharedSystemInstruction
        )
    }

    private fun collectErrorMessages(t: Throwable?): String {
        val sb = StringBuilder()
        var current = t
        var depth = 0
        while (current != null && depth < 6) {
            sb.append(current.javaClass.simpleName).append(": ").append(current.message.orEmpty()).append(' ')
            current = current.cause
            depth++
        }
        return sb.toString().lowercase()
    }

    private fun containsCause(t: Throwable?, predicate: (Throwable) -> Boolean): Boolean {
        var current = t
        var depth = 0
        while (current != null && depth < 6) {
            if (predicate(current)) return true
            current = current.cause
            depth++
        }
        return false
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        val combinedMessage = collectErrorMessages(e)
        if ("app check" in combinedMessage || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combinedMessage)) {
            return false
        }
        if (e is RequestTimeoutException ||
            e is QuotaExceededException ||
            e is ResponseStoppedException ||
            e is JSONException
        ) {
            return true
        }
        if (e is UnknownException) {
            val isTimeoutOrNetwork = containsCause(e) { cause ->
                cause is TimeoutCancellationException ||
                    cause is IOException ||
                    cause is CancellationException
            }
            if (isTimeoutOrNetwork || combinedMessage.contains("unexpected")) {
                return true
            }
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combinedMessage) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in combinedMessage }
        }
        return false
    }

    private suspend fun streamOrUnaryJson(model: GenerativeModel, prompt: String): String {
        return try {
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            val streamed = buffer.toString()
            if (streamed.isNotBlank()) streamed else model.generateContent(prompt).text.orEmpty()
        } catch (e: UnknownException) {
            currentCoroutineContext().ensureActive()
            if (containsCause(e) { it is TimeoutCancellationException }) {
                throw e
            }
            Log.w(TAG, "Stream hit UnknownException (${collectErrorMessages(e)}); retrying unary generateContent", e)
            model.generateContent(prompt).text.orEmpty()
        }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (!isTransientAiFailure(e)) {
                Log.e(TAG, "Non-transient primary model failure: ${collectErrorMessages(e)}", e)
                throw e
            }
            Log.w(TAG, "Primary model hit transient error (${collectErrorMessages(e)}); falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateEquivalentAndroidPort(
        report: RepoInspectionReport,
        filePathsSample: List<String>,
        sourceSamples: List<SourceFileSample>
    ): GeneratedAndroidPort {
        val prompt = buildString {
            appendLine("Analyze this GitHub repository (regardless of OS, framework, or programming language) and build an equivalent native Android Jetpack Compose app with the SAME core features and user tasks:")
            appendLine("Repository: ${report.fullName}")
            appendLine("Primary Language: ${report.primaryLanguage}")
            appendLine("Detected Project Type: ${report.framework.code}")
            appendLine("Description: ${report.description.ifBlank { "No description provided" }}")
            appendLine()
            if (filePathsSample.isNotEmpty()) {
                appendLine("Repository File Structure Sample (up to 40 files):")
                filePathsSample.take(40).forEach { appendLine("- $it") }
                appendLine()
            }
            if (sourceSamples.isNotEmpty()) {
                appendLine("Actual Source Code & Documentation Samples:")
                sourceSamples.forEach { sample ->
                    appendLine("=== FILE: ${sample.path} ===")
                    appendLine(sample.content)
                    appendLine()
                }
            } else {
                appendLine("Note: Source files were unavailable; infer the project's features and workflows from its repository name, language, file tree, and description.")
            }
            appendLine("Generate a complete, compilable Android Jetpack Compose equivalent reproducing the project's concept, features, and tasks.")
        }

        return executePortPrompt(
            prompt = prompt,
            sourceLabel = report.fullName,
            fallbackName = report.repoName,
            analyzedPaths = sourceSamples.map { it.path }
        )
    }

    suspend fun generateEquivalentAndroidPortFromDirectCode(
        projectTitle: String,
        fileName: String,
        rawCode: String
    ): GeneratedAndroidPort {
        val cleanTitle = projectTitle.trim().ifBlank {
            fileName.substringBeforeLast('.').ifBlank { "CustomApp" }
        }
        val cleanSnippet = rawCode.trim().take(10_000)

        val prompt = buildString {
            appendLine("Analyze the following source code / project snippet (from any programming language, web app, script, or OS) and build an equivalent native Android Jetpack Compose app with the SAME core features and tasks:")
            appendLine("Project Title: $cleanTitle")
            if (fileName.isNotBlank()) {
                appendLine("Source File Name: $fileName")
            }
            appendLine()
            appendLine("=== SOURCE CODE ===")
            appendLine(cleanSnippet)
            appendLine()
            appendLine("Understand the exact purpose, inputs, logic, and user tasks of this code, and generate a complete, compilable Android Jetpack Compose equivalent app.")
        }

        return executePortPrompt(
            prompt = prompt,
            sourceLabel = fileName.ifBlank { cleanTitle },
            fallbackName = cleanTitle,
            analyzedPaths = listOf(fileName.ifBlank { "direct_code_input" })
        )
    }

    private suspend fun executePortPrompt(
        prompt: String,
        sourceLabel: String,
        fallbackName: String,
        analyzedPaths: List<String>
    ): GeneratedAndroidPort {
        val parsed = runWithFallback { model ->
            val jsonString = streamOrUnaryJson(model, prompt)
            if (jsonString.isBlank()) {
                throw IllegalStateException("لم يُرجع نموذج الذكاء الاصطناعي بيانات صالحة. حاول مجدداً.")
            }
            parseGeneratedPortJson(
                jsonString = jsonString,
                sourceLabel = sourceLabel,
                fallbackName = fallbackName,
                analyzedPaths = analyzedPaths
            )
        }
        return parsed
    }

    private fun parseGeneratedPortJson(
        jsonString: String,
        sourceLabel: String,
        fallbackName: String,
        analyzedPaths: List<String>
    ): GeneratedAndroidPort {
        val json = JSONObject(jsonString)
        val rawAppName = json.optString("appName", fallbackName)
        val rawPackage = json.optString("packageName", "")
        val conceptSummaryAr = json.optString("conceptSummaryAr", "").ifBlank {
            "تم تحليل فكرة المشروع ($sourceLabel) وإعادة تصميمه كتطبيق أندرويد أصلي باستخدام Jetpack Compose."
        }
        val architectureNotesAr = json.optString("architectureNotesAr", "").ifBlank {
            "تم تحويل الوظائف والمهام الأساسية للمشروع إلى واجهة Material 3 أصلية جاهزة للبناء إلى ملف APK."
        }
        val featuresJson = json.optJSONArray("mappedFeaturesAr")
        val mappedFeaturesAr = buildList {
            if (featuresJson != null) {
                for (i in 0 until featuresJson.length()) {
                    val item = featuresJson.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }
        val mainActivityKt = json.optString("mainActivityKt", "").trim()
        if (mainActivityKt.isBlank() || !mainActivityKt.contains("MainActivity")) {
            throw JSONException("Generated mainActivityKt was incomplete or missing MainActivity")
        }

        val finalPackage = AndroidProjectAssembler.sanitizePackageName(rawPackage, fallbackName)
        val finalAppName = AndroidProjectAssembler.sanitizeAppName(rawAppName, fallbackName)
        val files = AndroidProjectAssembler.assembleProjectFiles(
            appName = finalAppName,
            packageName = finalPackage,
            mainActivityKt = mainActivityKt
        )

        return GeneratedAndroidPort(
            sourceRepoFullName = sourceLabel,
            appName = finalAppName,
            packageName = finalPackage,
            conceptSummaryAr = conceptSummaryAr,
            mappedFeaturesAr = mappedFeaturesAr,
            architectureNotesAr = architectureNotesAr,
            analyzedSourcePaths = analyzedPaths,
            files = files
        )
    }
}
