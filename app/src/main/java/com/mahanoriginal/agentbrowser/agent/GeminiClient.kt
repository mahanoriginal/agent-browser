package com.mahanoriginal.agentbrowser.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class QuotaExceededException(val modelName: String, message: String) : Exception(message)
class GeminiApiException(val code: Int, message: String) : Exception(message)

data class GeminiCallResult(
    val decision: AgentDecision,
    val promptTokens: Long,
    val completionTokens: Long,
    val totalTokens: Long,
    val latencyMs: Long
)

data class ConnectionTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val message: String
)

class GeminiClient {

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile
    private var inFlightCall: Call? = null

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    /** Immediately aborts any in-flight Gemini HTTP request when the user taps Stop. */
    fun cancelInFlightCall() {
        runCatching { inFlightCall?.cancel() }
        inFlightCall = null
    }

    suspend fun decideNextStep(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        screenshotBase64: String?,
        onStreamingStatus: (String) -> Unit
    ): GeminiCallResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            throw GeminiApiException(401, "Gemini API key is empty. Add your key in Settings.")
        }

        val url = "$BASE_URL/models/${model.trim()}:streamGenerateContent?alt=sse"
        var currentPrompt = userPrompt
        var jsonRetryDone = false
        var lastRepairedFallback: GeminiCallResult? = null

        var lastError: Exception? = null
        val maxAttempts = 4
        var attempt = 0

        while (attempt < maxAttempts) {
            attempt++
            val payload = buildDecisionRequestBody(systemPrompt, currentPrompt, screenshotBase64)
            val startMs = System.currentTimeMillis()
            val request = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey.trim())
                .header("Accept", "text/event-stream")
                .post(payload.toRequestBody(mediaTypeJson))
                .build()

            val call = httpClient.newCall(request)
            inFlightCall = call
            val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) {
                    runCatching { call.cancel() }
                }
            }

            try {
                var needsJsonRetry = false
                val parsedResult: GeminiCallResult? = call.execute().use { response ->
                    val code = response.code
                    if (code == 429) {
                        val errBody = response.body?.string().orEmpty()
                        throw QuotaExceededException(
                            model,
                            extractFriendlyError(errBody, "Rate limit / daily quota hit for $model.")
                        )
                    }
                    if (code in 500..599) {
                        val errBody = response.body?.string().orEmpty()
                        throw TransientServerException(
                            code,
                            extractFriendlyError(errBody, "Gemini server returned HTTP $code.")
                        )
                    }
                    if (!response.isSuccessful) {
                        val errBody = response.body?.string().orEmpty()
                        val msg = when (code) {
                            400 -> extractFriendlyError(errBody, "Invalid request or unsupported model schema for $model.")
                            401, 403 -> "Invalid Gemini API key or permission denied. Check your key in Settings."
                            404 -> "Model \"$model\" was not found. Update the model name in Settings."
                            else -> extractFriendlyError(errBody, "Gemini API error (HTTP $code).")
                        }
                        throw GeminiApiException(code, msg)
                    }

                    val source = response.body?.source()
                        ?: throw IOException("Empty response stream from Gemini API.")

                    val fullTextBuilder = StringBuilder(1024)
                    var promptTokens = 0L
                    var completionTokens = 0L
                    var totalTokens = 0L
                    var lastPublishedStatus = ""

                    while (!source.exhausted()) {
                        if (call.isCanceled()) throw CancellationException("Cancelled by user")
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isEmpty() || data == "[DONE]") continue

                        runCatching {
                            val root = json.parseToJsonElement(data).jsonObject
                            val candidates = root["candidates"]?.jsonArray
                            val parts = candidates?.firstOrNull()?.jsonObject
                                ?.get("content")?.jsonObject
                                ?.get("parts")?.jsonArray
                            parts?.forEach { part ->
                                val t = part.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                                if (!t.isNullOrEmpty()) fullTextBuilder.append(t)
                            }
                            root["usageMetadata"]?.jsonObject?.let { usage ->
                                promptTokens = usage["promptTokenCount"]?.jsonPrimitive?.intOrNull?.toLong() ?: promptTokens
                                completionTokens = usage["candidatesTokenCount"]?.jsonPrimitive?.intOrNull?.toLong() ?: completionTokens
                                totalTokens = usage["totalTokenCount"]?.jsonPrimitive?.intOrNull?.toLong() ?: (promptTokens + completionTokens)
                            }
                        }

                        val partial = extractStreamingStatus(fullTextBuilder.toString())
                        if (partial.isNotBlank() && partial != lastPublishedStatus) {
                            lastPublishedStatus = partial
                            onStreamingStatus(partial)
                        }
                    }

                    val rawJson = cleanJsonOutput(fullTextBuilder.toString())
                    val effTokens = if (totalTokens > 0) totalTokens else (promptTokens + completionTokens)
                    val latency = System.currentTimeMillis() - startMs

                    if (rawJson.isBlank()) {
                        if (!jsonRetryDone) {
                            needsJsonRetry = true
                            null
                        } else {
                            GeminiCallResult(
                                decision = AgentDecision(
                                    status = "Re-observing page…",
                                    thought = "Recovered from empty model JSON",
                                    needsEscalation = false,
                                    actions = emptyList()
                                ),
                                promptTokens = promptTokens,
                                completionTokens = completionTokens,
                                totalTokens = effTokens,
                                latencyMs = latency
                            )
                        }
                    } else {
                        val decoded = tryDecodeDecision(rawJson)
                        when {
                            decoded != null && (!decoded.second || decoded.first.actions.isNotEmpty()) -> {
                                GeminiCallResult(
                                    decision = decoded.first,
                                    promptTokens = promptTokens,
                                    completionTokens = completionTokens,
                                    totalTokens = effTokens,
                                    latencyMs = latency
                                )
                            }
                            !jsonRetryDone -> {
                                if (decoded != null) {
                                    lastRepairedFallback = GeminiCallResult(
                                        decision = decoded.first,
                                        promptTokens = promptTokens,
                                        completionTokens = completionTokens,
                                        totalTokens = effTokens,
                                        latencyMs = latency
                                    )
                                }
                                needsJsonRetry = true
                                null
                            }
                            else -> {
                                val safeDecision = decoded?.first
                                    ?: lastRepairedFallback?.decision
                                    ?: AgentDecision(
                                        status = "Re-observing page…",
                                        thought = "Recovered from truncated model JSON",
                                        needsEscalation = false,
                                        actions = emptyList()
                                    )
                                GeminiCallResult(
                                    decision = safeDecision,
                                    promptTokens = promptTokens,
                                    completionTokens = completionTokens,
                                    totalTokens = effTokens,
                                    latencyMs = latency
                                )
                            }
                        }
                    }
                }

                if (parsedResult != null) {
                    return@withContext parsedResult
                }
                if (needsJsonRetry && !jsonRetryDone) {
                    jsonRetryDone = true
                    currentPrompt = userPrompt +
                        "\n\nIMPORTANT: Your previous response was truncated or malformed JSON. " +
                        "Return ONLY valid, compact JSON matching the schema. Keep \"status\" under 60 characters and \"thought\" under 120 characters."
                    delay(250L)
                    continue
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: QuotaExceededException) {
                throw e
            } catch (e: GeminiApiException) {
                throw e
            } catch (e: TransientServerException) {
                if (call.isCanceled()) throw CancellationException("Cancelled by user")
                lastError = e
                if (attempt < maxAttempts) delay(450L * attempt)
            } catch (e: IOException) {
                if (call.isCanceled()) throw CancellationException("Cancelled by user")
                lastError = e
                if (attempt < maxAttempts) delay(400L * attempt)
            } finally {
                cancelHandle?.dispose()
                if (inFlightCall === call) inFlightCall = null
            }
        }

        lastRepairedFallback?.let { return@withContext it }

        throw GeminiApiException(
            503,
            lastError?.message ?: "Network error while contacting Gemini API. Check your internet connection."
        )
    }

    suspend fun testConnection(apiKey: String, model: String): ConnectionTestResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext ConnectionTestResult(false, 0, "Enter your Gemini API key first.")
        val cleanModel = model.trim()
        if (cleanModel.isBlank()) return@withContext ConnectionTestResult(false, 0, "Enter a valid model name first.")
        val start = System.currentTimeMillis()
        val bodyObj = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", "Reply with OK.") })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("maxOutputTokens", 8)
                put("temperature", 0.0)
            })
        }
        val req = Request.Builder()
            .url("$BASE_URL/models/$cleanModel:generateContent")
            .header("x-goog-api-key", apiKey.trim())
            .post(bodyObj.toString().toRequestBody(mediaTypeJson))
            .build()

        return@withContext try {
            httpClient.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                if (resp.isSuccessful) {
                    ConnectionTestResult(true, latency, "Connected to $cleanModel in ${latency}ms")
                } else {
                    val err = resp.body?.string().orEmpty()
                    val msg = when (resp.code) {
                        401, 403 -> "Authentication failed (HTTP ${resp.code}). Verify your API key."
                        404 -> "Model \"$cleanModel\" not found (HTTP 404). Check the model ID."
                        429 -> "Quota exceeded for $cleanModel (HTTP 429). Quota resets at midnight Pacific."
                        else -> extractFriendlyError(err, "HTTP ${resp.code} error from Gemini.")
                    }
                    ConnectionTestResult(false, latency, msg)
                }
            }
        } catch (e: Exception) {
            ConnectionTestResult(false, System.currentTimeMillis() - start, "Connection failed: ${e.message ?: "Network unreachable"}")
        }
    }

    private fun buildDecisionRequestBody(
        systemPrompt: String,
        userPrompt: String,
        screenshotBase64: String?
    ): String {
        val root = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", systemPrompt) })
                })
            })
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", userPrompt) })
                        if (!screenshotBase64.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("inlineData", buildJsonObject {
                                    put("mimeType", "image/jpeg")
                                    put("data", screenshotBase64)
                                })
                            })
                        }
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.2)
                put("maxOutputTokens", 8192)
                put("responseMimeType", "application/json")
                put("responseSchema", ACTION_RESPONSE_SCHEMA)
            })
        }
        return root.toString()
    }

    private fun cleanJsonOutput(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("```")) {
            val firstNewline = trimmed.indexOf('\n')
            val lastFence = trimmed.lastIndexOf("```")
            if (firstNewline != -1 && lastFence > firstNewline) {
                return trimmed.substring(firstNewline + 1, lastFence).trim()
            }
            if (firstNewline != -1) {
                return trimmed.substring(firstNewline + 1).trim()
            }
        }
        return trimmed
    }

    /**
     * Attempts to decode [AgentDecision] strictly first, then via tolerant repair
     * of truncated strings/braces (e.g. `{ "status": "در`). Returns (decision, wasRepaired)
     * or null if unrecoverable.
     */
    private fun tryDecodeDecision(rawJson: String): Pair<AgentDecision, Boolean>? {
        runCatching {
            return json.decodeFromString(AgentDecision.serializer(), rawJson) to false
        }
        val repaired = repairTruncatedJson(rawJson)
        if (repaired.isNotBlank()) {
            runCatching {
                return json.decodeFromString(AgentDecision.serializer(), repaired) to true
            }
            // If truncated inside an incomplete actions item missing required `type`, salvage top-level fields
            val actionsIdx = repaired.indexOf("\"actions\"")
            if (actionsIdx > 0) {
                val headTrimmed = repaired.substring(0, actionsIdx).trimEnd().removeSuffix(",").trimEnd()
                val salvaged = repairTruncatedJson(headTrimmed)
                runCatching {
                    return json.decodeFromString(AgentDecision.serializer(), salvaged) to true
                }
            }
        }
        val statusHint = extractStreamingStatus(rawJson)
        if (statusHint.isNotBlank()) {
            return AgentDecision(
                status = statusHint.take(60),
                thought = "Recovered partial status from truncated JSON",
                needsEscalation = false,
                actions = emptyList()
            ) to true
        }
        return null
    }

    private fun repairTruncatedJson(raw: String): String {
        val start = raw.indexOf('{')
        if (start < 0) return ""
        val s = raw.substring(start).trimEnd()

        val out = StringBuilder(s.length + 16)
        val stack = ArrayDeque<Char>()
        var inString = false
        var escaped = false

        for (ch in s) {
            out.append(ch)
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> stack.addLast('}')
                    '[' -> stack.addLast(']')
                    '}', ']' -> if (stack.isNotEmpty() && stack.last() == ch) stack.removeLast()
                }
            }
        }

        if (inString) {
            if (escaped && out.isNotEmpty()) {
                out.deleteCharAt(out.length - 1)
            }
            // Strip incomplete \uXXXX escape at the tail of a truncated string
            val cur = out.toString()
            val uTail = Regex("""\\u[0-9a-fA-F]{0,3}$""").find(cur)
            if (uTail != null) {
                out.setLength(uTail.range.first)
            }
            out.append('"')
        }

        var cleaned = out.toString().trimEnd()
        // Drop trailing incomplete key-value pair (e.g. `,"foo":` or `,"foo"`) or dangling comma
        var changed = true
        while (changed) {
            changed = false
            val trimmed = cleaned.trimEnd()
            when {
                trimmed.endsWith(",") -> {
                    cleaned = trimmed.dropLast(1).trimEnd()
                    changed = true
                }
                trimmed.endsWith(":") -> {
                    val withoutColon = trimmed.dropLast(1).trimEnd()
                    val lastComma = withoutColon.lastIndexOf(',')
                    val lastBrace = withoutColon.lastIndexOf('{')
                    val cut = maxOf(lastComma, lastBrace)
                    if (cut >= 0) {
                        cleaned = if (cut == lastBrace) withoutColon.substring(0, cut + 1) else withoutColon.substring(0, cut)
                        changed = true
                    }
                }
                else -> {
                    // Check for dangling object key without colon: `, "key"` or `{ "key"`
                    val danglingKey = Regex("""([,{]\s*"(?:[^"\\]|\\.)*")\s*$""").find(trimmed)
                    if (danglingKey != null && stack.lastOrNull() == '}') {
                        val delim = trimmed[danglingKey.range.first]
                        cleaned = if (delim == '{') trimmed.substring(0, danglingKey.range.first + 1)
                        else trimmed.substring(0, danglingKey.range.first)
                        changed = true
                    }
                }
            }
        }

        val finalOut = StringBuilder(cleaned)
        while (stack.isNotEmpty()) {
            finalOut.append(stack.removeLast())
        }
        return finalOut.toString()
    }

    private fun extractStreamingStatus(partialJson: String): String {
        val keyIdx = partialJson.indexOf("\"status\"")
        if (keyIdx == -1) return ""
        val colonIdx = partialJson.indexOf(':', keyIdx + 8)
        if (colonIdx == -1) return ""
        val quoteStart = partialJson.indexOf('"', colonIdx + 1)
        if (quoteStart == -1) return ""
        val sb = StringBuilder()
        var i = quoteStart + 1
        while (i < partialJson.length) {
            val c = partialJson[i]
            if (c == '\\' && i + 1 < partialJson.length) {
                val next = partialJson[i + 1]
                when (next) {
                    'n' -> sb.append(' ')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    'u' -> {
                        if (i + 5 < partialJson.length) {
                            val hex = partialJson.substring(i + 2, i + 6)
                            hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            i += 4
                        }
                    }
                    else -> sb.append(next)
                }
                i += 2
            } else if (c == '"') {
                break
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString().trim()
    }

    private fun extractFriendlyError(body: String, fallback: String): String {
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull?.take(220) ?: fallback
        }.getOrDefault(fallback)
    }

    private class TransientServerException(val code: Int, message: String) : Exception(message)

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

        private val ACTION_TYPES = listOf(
            "click", "type", "select", "check", "scroll", "scroll_to",
            "navigate", "back", "forward", "reload",
            "new_tab", "switch_tab", "close_tab",
            "wait_for", "extract", "screenshot", "ask_oracle", "ask_user", "done"
        )

        private val ACTION_RESPONSE_SCHEMA: JsonObject = buildJsonObject {
            put("type", "OBJECT")
            put("required", buildJsonArray {
                add(JsonPrimitive("status"))
                add(JsonPrimitive("thought"))
                add(JsonPrimitive("actions"))
            })
            put("properties", buildJsonObject {
                put("status", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Very short single-line progress message (max 60 characters) in the user's language.")
                })
                put("thought", buildJsonObject {
                    put("type", "STRING")
                    put("description", "Brief internal plan for this step (max 150 characters).")
                })
                put("needs_escalation", buildJsonObject {
                    put("type", "BOOLEAN")
                })
                put("memory_note", buildJsonObject {
                    put("type", "STRING")
                    put("nullable", true)
                })
                put("actions", buildJsonObject {
                    put("type", "ARRAY")
                    put("items", buildJsonObject {
                        put("type", "OBJECT")
                        put("required", buildJsonArray {
                            add(JsonPrimitive("type"))
                            add(JsonPrimitive("description"))
                        })
                        put("properties", buildJsonObject {
                            put("type", buildJsonObject {
                                put("type", "STRING")
                                put("enum", JsonArray(ACTION_TYPES.map { JsonPrimitive(it) }))
                            })
                            put("description", buildJsonObject { put("type", "STRING") })
                            put("element_id", buildJsonObject { put("type", "INTEGER"); put("nullable", true) })
                            put("text", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("press_enter", buildJsonObject { put("type", "BOOLEAN"); put("nullable", true) })
                            put("value", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("checked", buildJsonObject { put("type", "BOOLEAN"); put("nullable", true) })
                            put("direction", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("amount", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("url", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("tab_index", buildJsonObject { put("type", "INTEGER"); put("nullable", true) })
                            put("selector_or_text", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("timeout_ms", buildJsonObject { put("type", "INTEGER"); put("nullable", true) })
                            put("what", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("question", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("context", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                            put("summary", buildJsonObject { put("type", "STRING"); put("nullable", true) })
                        })
                    })
                })
            })
        }
    }
}
