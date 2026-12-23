import java.util.Properties
import javax.inject.Inject

// Commander for Wear OS watches: a remote for the phone app, with a few abilities of its own when the phone is away.
plugins {
    id("com.android.application")
}

val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "app.errand.watch"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.grandmasterethel.commander.watch"
        minSdk = 30 // Wear OS 3, the first Pixel Watch
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    // The command rules and the watch link are the phone app's own files (no Android code in either).
    sourceSets {
        getByName("main") {
            kotlin.directories.add("../app/src/main/java/app/errand/command")
            kotlin.directories.add("../app/src/main/java/app/errand/link")
        }
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) create("release") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildFeatures { buildConfig = true }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    dependenciesInfo { includeInApk = false; includeInBundle = false }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

/** Copies the phone app's wording (and its translations) for the answers both give, so they can't drift apart. */
abstract class SharedStrings : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val from: ConfigurableFileCollection
    @get:Input abstract val names: SetProperty<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val fs: FileSystemOperations

    @TaskAction fun run() {
        fs.delete { delete(outputDir) }
        from.files.forEach { file ->
            val found = Regex("<(string|plurals) name=\"([^\"]+)\"[^>]*>.*?</\\1>", RegexOption.DOT_MATCHES_ALL)
                .findAll(file.readText()).filter { it.groupValues[2] in names.get() }.associate { it.groupValues[2] to it.value }
            (names.get() - found.keys).takeIf { it.isNotEmpty() }?.let { throw GradleException("${file.parentFile.name} has no $it") }
            val out = outputDir.get().dir(file.parentFile.name).asFile.apply { mkdirs() }
            File(out, "shared_strings.xml").writeText(found.values.joinToString("\n", "<resources>\n", "\n</resources>\n"))
        }
    }
}

val sharedStrings = tasks.register<SharedStrings>("sharedStrings") {
    from.from(fileTree("../app/src/main/res") { include("values*/strings.xml") })
    names.set(setOf(
        "hours", "minutes", "seconds", "day_tomorrow", "day_yesterday", "named_timer", "timer",
        "info_it_s", "info_in_it_s", "info_in_it_s_2", "info_i_don_t_know_the_time", "info_today_is", "info_tomorrow_is",
        "info_yesterday_was", "info_that_was", "info_that_is", "info_battery_is_at_percent", "info_charging",
        "info_i_couldn_t_work_that_out", "more_i_don_t_know_that_unit", "more_cant_convert", "more_converted",
        "more_heads", "more_tails", "command_ex_set_for", "command_ex_sorry_i_can_t_do_that", "futo_liste_i_didn_t_catch_that",
    ))
    outputDir.set(layout.buildDirectory.dir("generated/sharedStrings"))
}

androidComponents {
    onVariants { it.sources.res?.addGeneratedSourceDirectory(sharedStrings, SharedStrings::outputDir) }
}
