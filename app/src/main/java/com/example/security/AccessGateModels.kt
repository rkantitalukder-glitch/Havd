package com.example.security

data class UpdateConfig(
    val updateEnabled: Boolean,
    val version: String,
    val title: String,
    val message: String,
    val telegramChannelUrl: String,
    val forceJoinTelegram: Boolean,
    val updatedAt: String
) {
    fun resolvedTelegramUrl(): String {
        val clean = telegramChannelUrl.trim()
        return if (clean.startsWith("https://", ignoreCase = true) ||
            clean.startsWith("http://", ignoreCase = true) ||
            clean.startsWith("tg://", ignoreCase = true)
        ) {
            clean
        } else {
            EndpointAssembler.telegramUpdateFallbackUrl()
        }
    }
}

sealed class AccessGateState {
    data class Checking(
        val hwid: String,
        val stage: Int = 1
    ) : AccessGateState()

    data class ForceUpdate(
        val hwid: String,
        val config: UpdateConfig
    ) : AccessGateState()

    data class DeviceLocked(
        val hwid: String,
        val isOfflineOrError: Boolean = false,
        val reason: String = "This device is not registered in the license list yet."
    ) : AccessGateState()

    data class Tampered(
        val hwid: String,
        val reasons: List<String>
    ) : AccessGateState()

    data class Approved(
        val hwid: String,
        val verifiedAtMs: Long = System.currentTimeMillis()
    ) : AccessGateState()

    val currentHwid: String
        get() = when (this) {
            is Checking -> hwid
            is ForceUpdate -> hwid
            is DeviceLocked -> hwid
            is Tampered -> hwid
            is Approved -> hwid
        }

    val isApproved: Boolean
        get() = this is Approved
}
