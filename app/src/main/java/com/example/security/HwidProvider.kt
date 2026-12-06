package com.example.security

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.data.LocalAccountStore
import kotlinx.coroutines.flow.firstOrNull
import java.security.MessageDigest
import java.util.Locale

object HwidProvider {

    @SuppressLint("HardwareIds")
    fun readAndroidId(context: Context): String {
        return runCatching {
            Settings.Secure.getString(
                context.applicationContext.contentResolver,
                Settings.Secure.ANDROID_ID
            )
        }.getOrNull().orEmpty().trim()
    }

    fun computeHwid(
        androidId: String,
        board: String = Build.BOARD.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        device: String = Build.DEVICE.orEmpty(),
        hardware: String = Build.HARDWARE.orEmpty(),
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        product: String = Build.PRODUCT.orEmpty()
    ): String {
        val rawFingerprint = listOf(
            androidId.trim().ifEmpty { "android-unknown" },
            board.trim(),
            brand.trim(),
            device.trim(),
            hardware.trim(),
            manufacturer.trim(),
            model.trim(),
            product.trim()
        ).joinToString("|")

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawFingerprint.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02X".format(Locale.US, it) }.take(20)
        return hex.chunked(4).joinToString("-")
    }

    fun resolveDeviceHwid(context: Context): String {
        return computeHwid(androidId = readAndroidId(context))
    }

    suspend fun resolvePermanentHwid(
        context: Context,
        localAccountStore: LocalAccountStore
    ): String {
        val cached = runCatching { localAccountStore.cachedDeviceHwid.firstOrNull() }
            .getOrNull()
            ?.trim()
            ?.takeIf { isFormattedHwid(it) }
        if (cached != null) return cached

        val fresh = resolveDeviceHwid(context)
        runCatching { localAccountStore.saveCachedDeviceHwid(fresh) }
        return fresh
    }

    fun isFormattedHwid(candidate: String): Boolean {
        return Regex("^[0-9A-F]{4}(-[0-9A-F]{4}){4}$").matches(candidate.trim())
    }
}
