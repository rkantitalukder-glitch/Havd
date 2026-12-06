package com.example.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

class GitHubAccessClient(
    private val httpClient: OkHttpClient = defaultClient()
) {

    sealed class FetchPayloadResult {
        data class Found(val content: String) : FetchPayloadResult()
        data object NotFound : FetchPayloadResult()
        data class NetworkOrParseError(val message: String, val isHttpError: Boolean = false) : FetchPayloadResult()
    }

    suspend fun evaluateAccess(
        context: Context,
        hwid: String,
        nowMs: Long = System.currentTimeMillis()
    ): AccessGateState = withContext(Dispatchers.IO) {
        val cleanHwid = hwid.trim().uppercase(Locale.US)
        if (!HwidProvider.isFormattedHwid(cleanHwid)) {
            return@withContext AccessGateState.Tampered(
                hwid = cleanHwid.ifBlank { "INVALID" },
                reasons = listOf("Invalid hardware identity")
            )
        }

        val integrity = SecurityIntegrityGuard.verify(context)
        if (integrity.isCompromised) {
            return@withContext AccessGateState.Tampered(
                hwid = cleanHwid,
                reasons = integrity.reasons
            )
        }

        // 1. Force Update Gate (checked strictly BEFORE license access)
        val updatePayload = fetchTextWithFallback(
            apiUrl = EndpointAssembler.updateApiUrl(nowMs),
            rawUrl = EndpointAssembler.updateRawUrl(nowMs)
        )
        when (updatePayload) {
            is FetchPayloadResult.Found -> {
                val parsed = parseUpdateConfig(updatePayload.content)
                    ?: return@withContext AccessGateState.DeviceLocked(
                        hwid = cleanHwid,
                        isOfflineOrError = true,
                        reason = "Update configuration invalid. Cannot verify app version safely."
                    )
                if (parsed.updateEnabled) {
                    return@withContext AccessGateState.ForceUpdate(
                        hwid = cleanHwid,
                        config = parsed
                    )
                }
            }
            is FetchPayloadResult.NotFound -> {
                // HTTP 404 -> no forced update enabled
            }
            is FetchPayloadResult.NetworkOrParseError -> {
                return@withContext AccessGateState.DeviceLocked(
                    hwid = cleanHwid,
                    isOfflineOrError = true,
                    reason = updatePayload.message
                )
            }
        }

        // 2. Live HWID License Check against Userkey.txt (fail-closed)
        val keyPayload = fetchTextWithFallback(
            apiUrl = EndpointAssembler.userKeyApiUrl(nowMs),
            rawUrl = EndpointAssembler.userKeyRawUrl(nowMs)
        )
        when (keyPayload) {
            is FetchPayloadResult.Found -> {
                if (isHwidAuthorizedInUserKeyList(keyPayload.content, cleanHwid)) {
                    AccessGateState.Approved(hwid = cleanHwid, verifiedAtMs = nowMs)
                } else {
                    AccessGateState.DeviceLocked(
                        hwid = cleanHwid,
                        isOfflineOrError = false,
                        reason = "This device is not registered in the license list yet."
                    )
                }
            }
            is FetchPayloadResult.NotFound -> {
                AccessGateState.DeviceLocked(
                    hwid = cleanHwid,
                    isOfflineOrError = false,
                    reason = "License registry could not be found."
                )
            }
            is FetchPayloadResult.NetworkOrParseError -> {
                AccessGateState.DeviceLocked(
                    hwid = cleanHwid,
                    isOfflineOrError = true,
                    reason = keyPayload.message
                )
            }
        }
    }

    internal fun fetchTextWithFallback(apiUrl: String, rawUrl: String): FetchPayloadResult {
        val apiResult = executeGet(url = apiUrl, isGitHubApi = true)
        return when (apiResult) {
            is FetchPayloadResult.Found -> apiResult
            is FetchPayloadResult.NotFound -> {
                val rawResult = executeGet(url = rawUrl, isGitHubApi = false)
                when (rawResult) {
                    is FetchPayloadResult.Found -> rawResult
                    is FetchPayloadResult.NotFound -> FetchPayloadResult.NotFound
                    is FetchPayloadResult.NetworkOrParseError -> apiResult
                }
            }
            is FetchPayloadResult.NetworkOrParseError -> {
                val rawResult = executeGet(url = rawUrl, isGitHubApi = false)
                when (rawResult) {
                    is FetchPayloadResult.Found,
                    is FetchPayloadResult.NotFound -> rawResult
                    is FetchPayloadResult.NetworkOrParseError -> rawResult
                }
            }
        }
    }

    private fun executeGet(url: String, isGitHubApi: Boolean): FetchPayloadResult {
        val reqBuilder = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Cache-Control", "no-cache, no-store, max-age=0")
            .header("Pragma", "no-cache")
            .header("User-Agent", "MetaAutoPro-Android/1.0")
        if (isGitHubApi) {
            reqBuilder.header("Accept", EndpointAssembler.apiAcceptHeader())
        }

        return try {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                val code = response.code
                val bodyStr = response.body?.string().orEmpty()
                when {
                    code == 404 -> FetchPayloadResult.NotFound
                    code !in 200..299 -> FetchPayloadResult.NetworkOrParseError(
                        message = "Verification server returned HTTP $code. Please check connection and retry.",
                        isHttpError = true
                    )
                    isGitHubApi -> {
                        val decoded = decodeGitHubContentsApiPayload(bodyStr)
                        if (decoded != null) {
                            FetchPayloadResult.Found(decoded)
                        } else {
                            FetchPayloadResult.NetworkOrParseError("Malformed server response payload.")
                        }
                    }
                    else -> FetchPayloadResult.Found(bodyStr)
                }
            }
        } catch (e: IOException) {
            FetchPayloadResult.NetworkOrParseError(
                "Unable to connect to verification server. Check internet connection and retry."
            )
        } catch (e: Exception) {
            FetchPayloadResult.NetworkOrParseError(
                "Verification failed safely (${e.javaClass.simpleName})."
            )
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(9, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .writeTimeout(9, TimeUnit.SECONDS)
            .cache(null)
            .build()

        internal fun decodeGitHubContentsApiPayload(jsonRaw: String): String? {
            return try {
                val obj = JSONObject(jsonRaw)
                val encoding = obj.optString("encoding", "")
                val content = obj.optString("content", "")
                if (encoding.equals("base64", ignoreCase = true)) {
                    decodeBase64Clean(content)
                } else if (obj.has("updateEnabled")) {
                    // Direct JSON response fallback if endpoint serves raw JSON directly
                    jsonRaw
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
        }

        internal fun parseUpdateConfig(rawJson: String): UpdateConfig? {
            return try {
                val trimmed = rawJson.trim()
                if (!trimmed.startsWith("{")) return null
                val obj = JSONObject(trimmed)
                if (!obj.has("updateEnabled")) return null
                val enabledVal = obj.get("updateEnabled") as? Boolean ?: return null
                UpdateConfig(
                    updateEnabled = enabledVal,
                    version = obj.optString("version", "").trim(),
                    title = obj.optString("title", "Update Required").trim().ifBlank { "Update Required" },
                    message = obj.optString(
                        "message",
                        "A mandatory update is required to continue using META AUTO PRO."
                    ).trim(),
                    telegramChannelUrl = obj.optString("telegramChannelUrl", "").trim(),
                    forceJoinTelegram = obj.optBoolean("forceJoinTelegram", false),
                    updatedAt = obj.optString("updatedAt", "").trim()
                )
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Strict whole-line HWID matching:
         * - Ignores blank lines and `#` comment lines
         * - Trims each line
         * - Never uses substring matching (`contains`)
         */
        internal fun isHwidAuthorizedInUserKeyList(rawText: String, hwid: String): Boolean {
            val target = hwid.trim().uppercase(Locale.US)
            if (!HwidProvider.isFormattedHwid(target)) return false
            return rawText
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .any { line -> line.uppercase(Locale.US) == target }
        }

        internal fun decodeBase64Clean(input: String): String {
            val clean = input.filterNot { it == '\n' || it == '\r' || it == ' ' || it == '\t' }
            if (clean.isEmpty()) return ""
            val bytes = ByteArray((clean.length * 3) / 4 + 3)
            var outIdx = 0
            var buffer = 0
            var bitsCollected = 0
            for (ch in clean) {
                if (ch == '=') break
                val val6 = when (ch) {
                    in 'A'..'Z' -> ch - 'A'
                    in 'a'..'z' -> ch - 'a' + 26
                    in '0'..'9' -> ch - '0' + 52
                    '+' -> 62
                    '/' -> 63
                    else -> continue
                }
                buffer = (buffer shl 6) or val6
                bitsCollected += 6
                if (bitsCollected >= 8) {
                    bitsCollected -= 8
                    bytes[outIdx++] = ((buffer shr bitsCollected) and 0xFF).toByte()
                }
            }
            return String(bytes, 0, outIdx, Charsets.UTF_8)
        }
    }
}
