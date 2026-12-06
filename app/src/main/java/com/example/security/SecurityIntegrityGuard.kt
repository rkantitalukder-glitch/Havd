package com.example.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.os.Debug
import androidx.annotation.VisibleForTesting
import com.example.BuildConfig
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.Locale

data class IntegrityReport(
    val isCompromised: Boolean,
    val reasons: List<String> = emptyList()
)

object SecurityIntegrityGuard {

    @VisibleForTesting
    internal var testReportOverride: (() -> IntegrityReport)? = null

    fun verify(context: Context): IntegrityReport {
        testReportOverride?.let { return it.invoke() }

        val reasons = mutableListOf<String>()

        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) {
            reasons.add("Active debugger attached")
        }

        val appFlags = runCatching { context.applicationInfo.flags }.getOrDefault(0)
        val isFlagDebuggable = (appFlags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!BuildConfig.DEBUG && isFlagDebuggable) {
            reasons.add("Debuggable flag tampered in non-debug build")
        }

        if (detectFridaArtifacts()) {
            reasons.add("Dynamic instrumentation detected")
        }

        if (detectXposedFramework()) {
            reasons.add("Hooking framework detected")
        }

        val sigCheck = verifyApkSignature(context)
        if (!sigCheck.first && sigCheck.second != null) {
            reasons.add(sigCheck.second!!)
        }

        return IntegrityReport(
            isCompromised = reasons.isNotEmpty(),
            reasons = reasons
        )
    }

    internal fun authorizedSignerHashes(): Set<String> {
        return (BuildSignerSeal.authorizedSignerHashes() + EndpointAssembler.expectedSignerSha256())
            .map { it.trim().replace(":", "").uppercase(Locale.US) }
            .filter { it.length == 64 }
            .toSet()
    }

    internal fun inspectSignatureHashes(
        actualSha256List: List<String>,
        expectedAuthorizedHashes: Set<String> = authorizedSignerHashes(),
        isRobolectricRuntime: Boolean = isRobolectricEnvironment()
    ): Pair<Boolean, String?> {
        if (actualSha256List.isEmpty()) {
            return if (isRobolectricRuntime) {
                true to null
            } else {
                false to "Missing APK signing certificate"
            }
        }
        val normalizedExpected = expectedAuthorizedHashes
            .map { it.trim().replace(":", "").uppercase(Locale.US) }
            .filter { it.length == 64 }
            .toSet()
        val matched = actualSha256List.any { actual ->
            actual.trim().replace(":", "").uppercase(Locale.US) in normalizedExpected
        }
        return if (matched) {
            true to null
        } else {
            false to "APK signature mismatch"
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyApkSignature(context: Context): Pair<Boolean, String?> {
        val hashes = runCatching {
            val pm = context.packageManager
            val pkgName = context.packageName
            val signatures: List<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                if (signingInfo == null) {
                    emptyList()
                } else {
                    val collected = mutableListOf<Signature>()
                    signingInfo.apkContentsSigners?.let { collected.addAll(it) }
                    signingInfo.signingCertificateHistory?.let { collected.addAll(it) }
                    collected.distinctBy { it.toByteArray().contentHashCode() }
                }
            } else {
                pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES).signatures.orEmpty().toList()
            }
            val digest = MessageDigest.getInstance("SHA-256")
            signatures.map { sig ->
                digest.digest(sig.toByteArray())
                    .joinToString("") { "%02X".format(Locale.US, it) }
            }
        }.getOrElse { emptyList() }

        return inspectSignatureHashes(hashes)
    }

    private fun detectFridaArtifacts(): Boolean {
        val fridaPorts = intArrayOf(27042, 27043)
        for (port in fridaPorts) {
            val open = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 60)
                    true
                }
            }.getOrDefault(false)
            if (open) return true
        }

        val suspiciousMaps = runCatching {
            val maps = File("/proc/self/maps")
            if (!maps.exists() || !maps.canRead()) {
                false
            } else {
                maps.useLines { lines ->
                    lines.any { line ->
                        val lower = line.lowercase(Locale.US)
                        lower.contains("frida") ||
                            lower.contains("gum-js-loop") ||
                            lower.contains("gmain") && lower.contains("gadget")
                    }
                }
            }
        }.getOrDefault(false)

        return suspiciousMaps
    }

    private fun detectXposedFramework(): Boolean {
        val hookClasses = listOf(
            "de.robv.android.xposed.XposedBridge",
            "de.robv.android.xposed.XC_MethodHook",
            "org.lsposed.lspd.nativebridge.NativeAPI"
        )
        for (className in hookClasses) {
            val loaded = runCatching {
                Class.forName(className, false, SecurityIntegrityGuard::class.java.classLoader)
                true
            }.getOrDefault(false)
            if (loaded) return true
        }

        val stackHit = runCatching {
            Throwable().stackTrace.any { frame ->
                val cls = frame.className.lowercase(Locale.US)
                cls.contains("xposed") || cls.contains("lsposed") || cls.contains("frida")
            }
        }.getOrDefault(false)
        return stackHit
    }

    private fun isRobolectricEnvironment(): Boolean {
        return Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
    }
}
