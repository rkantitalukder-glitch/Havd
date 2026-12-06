import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.ByteArrayInputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.autotask.foaiky"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    ndk {
      abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
    }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = true
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  packaging {
    jniLibs {
      useLegacyPackaging = false
    }
    resources {
      excludes += listOf(
        "/META-INF/{AL2.0,LGPL2.1}",
        "META-INF/*.kotlin_module",
        "META-INF/versions/**",
        "DebugProbesKt.bin"
      )
    }
  }
  androidResources {
    localeFilters += "en"
    noCompress += listOf("onnx", "ort", "tflite")
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

abstract class GenerateSignerSealTask : DefaultTask() {
  @get:Input
  abstract val variantNameProp: Property<String>

  @get:Input
  @get:Optional
  abstract val keystorePathProp: Property<String>

  @get:Input
  @get:Optional
  abstract val storePassProp: Property<String>

  @get:Input
  @get:Optional
  abstract val keyAliasProp: Property<String>

  @get:Input
  @get:Optional
  abstract val base64FallbackPathProp: Property<String>

  @get:InputFiles
  @get:Optional
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val watchedKeystoreFiles: ConfigurableFileCollection

  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  private fun extractCertSha256FromBytes(rawBytes: ByteArray, password: String, preferredAlias: String): List<String> {
    val hashes = linkedSetOf<String>()
    val types = listOf(KeyStore.getDefaultType(), "PKCS12", "JKS").distinct()
    val passChars = password.toCharArray()
    for (ksType in types) {
      val parsed = runCatching {
        val ks = KeyStore.getInstance(ksType)
        ByteArrayInputStream(rawBytes).use { ks.load(it, passChars) }
        val digest = MessageDigest.getInstance("SHA-256")
        if (preferredAlias.isNotBlank() && ks.containsAlias(preferredAlias)) {
          val cert = ks.getCertificate(preferredAlias)
          if (cert != null) {
            hashes += digest.digest(cert.encoded).joinToString("") { "%02X".format(Locale.US, it) }
          }
        }
        val aliases = ks.aliases()
        while (aliases.hasMoreElements()) {
          val alias = aliases.nextElement()
          val cert = ks.getCertificate(alias) ?: continue
          hashes += digest.digest(cert.encoded).joinToString("") { "%02X".format(Locale.US, it) }
        }
        true
      }.getOrDefault(false)
      if (parsed && hashes.isNotEmpty()) break
    }
    return hashes.toList()
  }

  @TaskAction
  fun generate() {
    val hashes = linkedSetOf<String>()
    val pass = storePassProp.orNull.orEmpty()
    val alias = keyAliasProp.orNull.orEmpty()

    val ksPath = keystorePathProp.orNull.orEmpty()
    if (ksPath.isNotBlank()) {
      val ksFile = File(ksPath)
      if (ksFile.isFile && ksFile.length() > 0L) {
        runCatching {
          hashes += extractCertSha256FromBytes(ksFile.readBytes(), pass, alias)
        }
      }
    }

    val b64Path = base64FallbackPathProp.orNull.orEmpty()
    if (b64Path.isNotBlank()) {
      val b64File = File(b64Path)
      if (b64File.isFile && b64File.length() > 0L) {
        runCatching {
          val cleaned = b64File.readText(Charsets.UTF_8).replace(Regex("\\s+"), "")
          var raw = Base64.getDecoder().decode(cleaned)
          if (raw.size >= 3 && raw[0] == 'M'.code.toByte() && raw[1] == 'I'.code.toByte() && raw[2] == 'I'.code.toByte()) {
            raw = Base64.getDecoder().decode(String(raw, Charsets.UTF_8).replace(Regex("\\s+"), ""))
          }
          hashes += extractCertSha256FromBytes(raw, pass, alias)
        }
      }
    }

    val key = intArrayOf(0x4A, 0x91, 0x2C, 0xE7, 0x63, 0xB8)
    val outFile = outputDir.file("com/example/security/BuildSignerSeal.kt").get().asFile
    outFile.parentFile.mkdirs()

    val validHashes = hashes.filter { it.length == 64 }
    val kotlinSource = if (validHashes.isEmpty()) {
      """
      |package com.example.security
      |
      |internal object BuildSignerSeal {
      |    fun authorizedSignerHashes(): Set<String> = emptySet()
      |}
      |""".trimMargin()
    } else {
      val slotDecls = validHashes.mapIndexed { idx, hash ->
        val raw = hash.toByteArray(Charsets.UTF_8)
        val packed = raw.indices.joinToString(", ") { i ->
          val mask = key[(i * 3 + 1) % key.size] xor ((i * 7 + 0x19) and 0xFF)
          val v = (raw[i].toInt() and 0xFF) xor mask
          "0x%02X".format(Locale.US, v)
        }
        "    private val slot$idx = intArrayOf($packed)"
      }.joinToString("\n")
      val unpackExprs = validHashes.indices.joinToString(",\n") { idx ->
        "        DomGlyphCodec.unpack(slot$idx, sealKey)"
      }
      """
      |package com.example.security
      |
      |import com.example.automation.DomGlyphCodec
      |
      |internal object BuildSignerSeal {
      |    private val sealKey = intArrayOf(0x4A, 0x91, 0x2C, 0xE7, 0x63, 0xB8)
      |$slotDecls
      |
      |    fun authorizedSignerHashes(): Set<String> = setOf(
      |$unpackExprs
      |    )
      |}
      |""".trimMargin()
    }
    outFile.writeText(kotlinSource, Charsets.UTF_8)
  }
}

androidComponents {
  onVariants { variant ->
    val rootDirectory = rootProject.rootDir
    val isRelease = variant.buildType == "release"
    val ksPathProvider = if (isRelease) {
      providers.environmentVariable("KEYSTORE_PATH").orElse("${rootDirectory}/my-upload-key.jks")
    } else {
      providers.provider { "${rootDirectory}/debug.keystore" }
    }
    val storePassProvider = if (isRelease) {
      providers.environmentVariable("STORE_PASSWORD").orElse("")
    } else {
      providers.provider { "android" }
    }
    val keyAlias = if (isRelease) "upload" else "androiddebugkey"
    val b64Path = if (isRelease) "" else "${rootDirectory}/debug.keystore.base64"

    val capName = variant.name.replaceFirstChar { it.uppercaseChar() }
    val sealTask = tasks.register("generate${capName}SignerSeal", GenerateSignerSealTask::class.java) {
      variantNameProp.set(variant.name)
      keystorePathProp.set(ksPathProvider)
      storePassProp.set(storePassProvider)
      keyAliasProp.set(keyAlias)
      base64FallbackPathProp.set(b64Path)
      watchedKeystoreFiles.from(ksPathProvider)
      if (b64Path.isNotBlank()) watchedKeystoreFiles.from(file(b64Path))
      outputDir.set(layout.buildDirectory.dir("generated/source/signerSeal/${variant.name}/kotlin"))
    }
    variant.sources.kotlin?.addGeneratedSourceDirectory(sealTask, GenerateSignerSealTask::outputDir)
  }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  // implementation(libs.androidx.compose.material.icons.core)
  // implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.webkit)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)

  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  // implementation(libs.onnxruntime.android)
  // implementation(libs.mlkit.text.recognition)
  // implementation(libs.mlkit.image.labeling)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
