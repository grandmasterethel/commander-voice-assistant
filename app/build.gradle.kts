import java.util.Properties
import javax.inject.Inject
import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
}

// Release signing comes from keystore.properties (never committed). Without it, release builds are
// unsigned, which is what F-Droid expects: it signs the APKs it builds with its own key.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// Each processor type's APK gets its own version code, versionCode × 10 + this, as F-Droid requires.
val abiCodes = mapOf("armeabi-v7a" to 1, "arm64-v8a" to 2)

android {
    namespace = "app.errand"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.grandmasterethel.commander"
        minSdk = 30
        targetSdk = 37
        versionCode = 110
        versionName = "1.1.0"
    }

    // One APK per processor type, so phones (arm64) don't carry the 32-bit libraries that older devices
    // such as the Echo Show 5 on LineageOS need. -Pabi=armeabi-v7a builds just one (F-Droid builds each separately).
    splits {
        abi {
            isEnable = true
            reset()
            include(*(providers.gradleProperty("abi").orNull?.let { arrayOf(it) } ?: abiCodes.keys.toTypedArray()))
            isUniversalApk = false
        }
    }

    // "full" is the normal app. "offline" has no INTERNET permission at all, so Android itself guarantees
    // that Commander never goes online. It installs alongside the full app as "Commander Offline".
    flavorDimensions += "network"
    productFlavors {
        create("full") {
            dimension = "network"
            buildConfigField("boolean", "OFFLINE", "false")
        }
        create("offline") {
            dimension = "network"
            applicationIdSuffix = ".offline"
            buildConfigField("boolean", "OFFLINE", "true")
        }
    }
    buildFeatures { buildConfig = true }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) create("release") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        // Debug builds install beside the released app instead of replacing it.
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // Reproducible builds: leave out the dependency metadata block that only Google Play reads.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions { unitTests.isReturnDefaultValues = true }

    // Compress native libraries in the APK: sherpa-onnx's is large, and stored uncompressed it would add ~26 MB.
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("com.alphacephei:vosk-android:0.3.75") {
        exclude(group = "net.java.dev.jna")
    }
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    // sherpa-onnx 1.13.8 (k2-fsa, Apache-2.0), the official release AAR with onnxruntime linked in, for the optional
    // downloadable models and voices. SHA-256 b22c3fc1b6a45666d28892bb2f7694beeb77a8362d7ebd77c1a5431ec9435471.
    // Stay on 1.x: 2.0 dropped the built-in espeak-ng that Piper voices need to pronounce text.
    implementation(files("libs/sherpa-onnx-static-link-onnxruntime-1.13.8.aar"))
    // Unpacks the Parakeet download (.tar.bz2).
    implementation("org.apache.commons:commons-compress:1.27.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // the real JSON parser, for code that reads voice settings files
}

/**
 * The offline build can't download speech models, so it carries the newer English Kroko (Banafo, CC BY-SA) in its
 * assets. The model is too big for git: this fetches it from Commander's own "models-kroko-001" release, checks it
 * against the SHA-256 in docs/MODELS.md, and caches it in Gradle's home folder so it's downloaded once.
 */
abstract class KrokoAssets : DefaultTask() {
    @get:Input abstract val url: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:Internal abstract val cacheDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val fs: FileSystemOperations
    @get:Inject abstract val archives: ArchiveOperations

    private fun sha(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    @TaskAction fun run() {
        val cached = cacheDir.get().file(url.get().substringAfterLast('/')).asFile
        if (!cached.exists() || sha(cached) != sha256.get()) {
            cached.parentFile.mkdirs()
            val part = File(cached.path + ".part")
            logger.lifecycle("Downloading ${url.get()}")
            URI(url.get()).toURL().openStream().use { input -> part.outputStream().use { output -> input.copyTo(output) } }
            val got = sha(part)
            if (got != sha256.get()) { part.delete(); throw GradleException("Kroko model checksum mismatch: $got") }
            part.renameTo(cached)
        }
        fs.delete { delete(outputDir) }
        fs.copy {
            from(archives.tarTree(archives.gzip(cached))) {
                include("*/encoder.onnx", "*/decoder.onnx", "*/joiner.onnx", "*/tokens.txt", "*/README.md")
                eachFile { path = "kroko_en_001/" + name }
            }
            into(outputDir)
            includeEmptyDirs = false
        }
    }
}

val krokoEnAssets = tasks.register<KrokoAssets>("krokoEnAssets") {
    url.set("https://github.com/grandmasterethel/commander-voice-assistant/releases/download/models-kroko-001/kroko-en-001.tar.gz")
    sha256.set("83d88c903ddcbb23f3bbd070404b8046ee5bf37ff0f5e9e8de9c8a6ea616ee9e")
    cacheDir.set(File(gradle.gradleUserHomeDir, "caches/commander-models"))
    outputDir.set(layout.buildDirectory.dir("generated/krokoAssets"))
}

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { out ->
            val abi = out.filters.find { it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI }?.identifier
            abiCodes[abi]?.let { code -> out.versionCode.set((out.versionCode.orNull ?: 0) * 10 + code) }
        }
        if (variant.flavorName == "offline") variant.sources.assets?.addGeneratedSourceDirectory(krokoEnAssets, KrokoAssets::outputDir)
    }
}
