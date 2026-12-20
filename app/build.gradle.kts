import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jlleitschuh.gradle.ktlint")
    id("io.gitlab.arturbosch.detekt")
}

// Signing credentials from keystore.properties (gitignored). Same file :bridge reads, so one
// upload key signs both. Absent locally -> release builds are unsigned (debug builds unaffected).
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties =
    Properties().also { props ->
        if (keystorePropertiesFile.exists()) keystorePropertiesFile.inputStream().use { props.load(it) }
    }

android {
    sourceSets.getByName("test").kotlin.srcDir("src/sharedTest/kotlin")
    sourceSets.getByName("androidTest").kotlin.srcDir("src/sharedTest/kotlin")

    namespace = "com.carlink"
    compileSdk = 37

// ###############################################
// ###############################################
// ###############################################

    defaultConfig {
        // DISTINCT from the riddleBox app's `zeno.carlink` ON PURPOSE. carlink_native_personal is
        // the working, favored app against stock firmware and is the fallback while this one is
        // built; sharing an applicationId would install over it and leave no way back on a head
        // unit that is also the daily driver. Both can be installed side by side and A/B'd.
        applicationId = "com.enigy.carlink3"
        minSdk = 32 // GM gminfo = Android 12L / API 32
        targetSdk = 36
        // versionCode is the single source of truth (Play requires a monotonic integer; it is also
        // the release tag vNNN). versionName is DERIVED so the two can never drift: 1 -> "0.01".
        val appVersionCode = 422
        versionCode = appVersionCode
        versionName = "%d.%02d".format(appVersionCode / 100, appVersionCode % 100)

// ###############################################
// ###############################################
// ###############################################

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // OCBM one-file install (handoff 10-28): MGMT_INSTALL_CONFIRM lets the adapter delete the
        // Carlinkit stack when the session ends; after that the USB stick's backup is the way back. It
        // is sent only on the driver's Yes: "Remove stock CarPlay" in Settings, or an update that needs
        // the room. On in every build, Play included (Scott, 2 Nov); -Pcarlink.installConfirm=false
        // builds one that never sends it.
        val installConfirm = (findProperty("carlink.installConfirm") as String?)?.toBoolean() ?: true
        buildConfigField("boolean", "INSTALL_CONFIRM", installConfirm.toString())

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // One committed debug key (keystores/debug.p12, password "android"; not a secret), so every
        // machine's debug builds share a fingerprint the USB bridge can pin. Without it each build
        // host signs with its own ~/.android/debug.keystore and a pinned bridge refuses the build.
        getByName("debug") {
            storeFile = rootProject.file("keystores/debug.p12")
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    // Converting a stock adapter from the app (OCBM one-file install M5 part 3, decisions of 10-28): on in every
    // build since the installer image was published and pinned (M7, installer-1.0.2, Scott, 4 Nov). With it off a
    // build points a stock adapter at the stick guide instead. -Pcarlink.stockConversion=true|false overrides it.
    val stockConversion = (findProperty("carlink.stockConversion") as String?)?.toBoolean()

    // Updating an adapter already on OCBM from Settings › Adapter (remote updates plan, U2): on in every build since the
    // first package was published and pinned (OCBM 1.0.2, Scott, 4 Nov); debug builds also read a bench package from the
    // head unit. -Pcarlink.adapterUpdates=true|false overrides it for either.
    val adapterUpdates = (findProperty("carlink.adapterUpdates") as String?)?.toBoolean()

    buildTypes {
        debug {
            buildConfigField("boolean", "STOCK_CONVERSION", (stockConversion ?: true).toString())
            buildConfigField("boolean", "ADAPTER_UPDATES", (adapterUpdates ?: true).toString())
        }
        release {
            buildConfigField("boolean", "STOCK_CONVERSION", (stockConversion ?: true).toString())
            buildConfigField("boolean", "ADAPTER_UPDATES", (adapterUpdates ?: true).toString())
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    // One flavor, kept so the variants stay `sideloadDebug`/`sideloadRelease` (the name is
    // historical: the same variant ships to Play as an AAB via .github/workflows/release.yml and
    // is sideloaded as an APK for bench testing). The cluster-icon ContentProvider authority
    // lives in the sideloaded :bridge, so no distribution split is needed here.
    flavorDimensions += "distribution"

    productFlavors {
        create("sideload") {
            dimension = "distribution"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true // Enable BuildConfig generation for debug checks
        aidl = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // Each Bouncy Castle jar carries the same OSGi manifest for Java 9+; Android uses none of them.
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }

    // android.car is an OPTIONAL shared library, present only on automotive builds. useLibrary puts
    // the stubs on the COMPILE classpath only — it does not bundle them, so the app still installs
    // and runs on a phone. DriveStateMonitor guards every touch behind FEATURE_AUTOMOTIVE.
    useLibrary("android.car")

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    lint {
        // Baseline mirrors detekt-baseline.xml: records pre-existing findings (incl. the
        // opinionated compose-lints checks) so the build stays green and only NEW issues
        // gate. Regenerate with `./gradlew updateLintBaseline` after fixing items.
        baseline = file("lint-baseline.xml")

        // (Tier 4) Former module-global disables scoped down:
        // - DiscouragedApi (Timer.scheduleAtFixedRate for the heartbeat) → @SuppressLint
        //   at the call site in AdapterDriver. A global disable also silenced every
        //   FUTURE discouraged-API use anywhere in the app.
        // - UnsafeOptInUsageError (Media3 @UnstableApi tool disagreement — compiler
        //   treats it as non-opt-in, lint demands the opt-in) → path-scoped ignore in
        //   lint.xml covering only the media package. Re-test after AGP/Media3 bumps.
        // - Instantiatable: back on the disable list with the cluster port. The manifest registers
        //   androidx.car.app.activity.CarAppActivity straight from the app-automotive AAR; lint's
        //   release-time (lintVital) check cannot resolve it and fails the release build with
        //   "CarAppActivity must extend android.app.Activity". Same false positive, same disable,
        //   as Carlink2.
        disable += "Instantiatable"
    }
}

// A debug build that carries the conversion's installer itself, for a head unit with no adb to put the
// bench copy in the app's files folder (the truck, 29 Oct): -Pcarlink.benchImage=<path to A15W_Update.img>,
// with its SHA-256 beside it (A15W_Update.img.sha256, or the SHA256SUMS tools/make_update_img.sh writes).
// The image must match that SHA-256 to be packed, into the debug APK's assets (ocbm/), where the app
// checks it again like the bench copy (convert/InstallerImage.kt). Release builds never carry it.
abstract class PackBenchImage : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val image: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val sums: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun pack() {
        val img = image.get().asFile
        val text = sums.get().asFile.readText()
        val line = text.lines().firstOrNull { it.contains(img.name) } ?: text
        val want =
            Regex("[0-9a-fA-F]{64}").find(line)?.value?.lowercase()
                ?: throw GradleException("carlink.benchImage: no SHA-256 for ${img.name} in ${sums.get().asFile}")
        val have = MessageDigest.getInstance("SHA-256").digest(img.readBytes()).joinToString("") { "%02x".format(it) }
        if (have != want) throw GradleException("carlink.benchImage: ${img.path} has SHA-256 $have, not the $want beside it")
        val dir = outputDir.get().asFile.resolve("ocbm")
        dir.deleteRecursively()
        dir.mkdirs()
        img.copyTo(dir.resolve("A15W_Update.img"), overwrite = true)
        dir.resolve("A15W_Update.img.sha256").writeText("$have  A15W_Update.img\n")
        logger.lifecycle("carlink.benchImage: ${img.path} (${img.length()} B, SHA-256 $have) packed into the debug APK")
    }
}

val benchImage =
    (findProperty("carlink.benchImage") as String?)?.trim()?.takeIf { it.isNotEmpty() }?.let {
        file(if (it.startsWith("~/")) System.getProperty("user.home") + it.drop(1) else it)
    }
val packBenchImage =
    benchImage?.let { img ->
        val sums =
            listOf(File(img.path + ".sha256"), File(img.parentFile, "SHA256SUMS")).firstOrNull { it.isFile }
                ?: throw GradleException("carlink.benchImage: no ${img.name}.sha256 or SHA256SUMS beside ${img.path}")
        tasks.register<PackBenchImage>("packBenchImage") {
            image.set(img)
            this.sums.set(sums)
            outputDir.set(layout.buildDirectory.dir("generated/benchImage"))
        }
    }

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        packBenchImage?.let { variant.sources.assets?.addGeneratedSourceDirectory(it, PackBenchImage::outputDir) }
    }
}

// Kotlin compiler: report deprecations and unchecked casts as warnings
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.addAll("-opt-in=kotlin.RequiresOptIn")
        allWarningsAsErrors.set(false) // report but don't fail — tighten later
    }
}

ktlint {
    android.set(true)
    outputToConsole.set(true)
    // Carlink: files ported verbatim from Carlink2 (whose ktlint ran with ignoreFailures=true and
    // never shaped them) are excluded in .editorconfig with `ktlint = disabled` per glob — this
    // plugin version does not apply `filter { exclude }` to Android source-set tasks. Files written
    // for Carlink in the same packages stay gated.
    ignoreFailures.set(false)
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(files("$rootDir/detekt.yml"))
    baseline = file("$rootDir/detekt-baseline.xml")
    // Enforcing (Tier 4): baseline regenerated 2026-07-07, so only NEW findings gate.
    ignoreFailures = false
}

dependencies {
    implementation(project(":bridge-api")) // AIDL stub + BridgeContract for the USB bridge transport
    // Cluster/HUD turn-by-turn through the AAOS Templates Host (Carlink, from Carlink2). Public
    // library + two normal permissions — the route an unprivileged app CAN use for the cluster.
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.car.app:app-automotive:1.7.0")
    // (Removed: detekt-formatting. Its embedded ktlint (~0.50) disagrees with the
    // standalone ktlint-gradle 14.x engine that now formats AND gates the build —
    // running both baselined ~70 entries of pure engine disagreement. One formatter,
    // one gate: ktlint owns formatting; detekt owns code smells.)

    // Compose-specific Android lint rules (Slack): catches Modifier-param omissions,
    // unstable-collection params, remember/state-hoisting mistakes that base lint misses.
    lintChecks("com.slack.lint.compose:compose-lint-checks:1.5.2")

    // Kotlin
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // AndroidX Core (core-ktx is an empty compatibility artifact as of 1.19.0 — the
    // Kotlin extensions merged into androidx.core:core)
    implementation("androidx.core:core:1.19.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.activity:activity-compose:1.13.0")

    // (Removed: androidx.datastore — AdapterConfigPreference's DataStore layer was
    // write-only dead I/O; SharedPreferences was always the effective store and is now
    // the only one. Removed: androidx.documentfile — its "transitive via legacy-support"
    // justification died with the Media3 migration; nothing pulls it.)

    // Compose BOM
    implementation(platform("androidx.compose:compose-bom:2026.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // Window size classes (androidx.window.core.layout.WindowSizeClass) drive the dashboard
    // breakpoints. material3-window-size-class is deprecated in favour of this; it is the
    // platform-sanctioned copy and already resolves transitively at this version.
    implementation("androidx.window:window-core:1.5.0")

    // MediaSession for AAOS integration — Media3 1.10.1.
    // media3-session supersedes legacy androidx.media:media (MediaSessionCompat, deprecated
    // in androidx.media 1.8.0-alpha01). GM AAOS observers use platform android.media.session.*
    // APIs which Media3 auto-registers under the hood for backwards compatibility, so the
    // GMCarMediaService → ClusterService → cluster pipeline keeps working.
    // media3-common provides Player / SimpleBasePlayer / MediaItem / MediaMetadata.
    // The phone's CarPlay audio still plays through the adapter; ExoPlayer is only route A's player
    // (com.carlink.video): AirPlay video the phone offers inside the CarPlay session, parked only,
    // usually an HLS stream. Apache-2.0, the same Media3 release; added on Scott's OK, 11 Nov.
    val media3Version = "1.10.1"
    implementation("androidx.media3:media3-session:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")

    // Route A's video over the phone's network: the phone's proxy (setProxyParameters) speaks TLS 1.3 with a
    // pre-shared key, which Android's own TLS lacks (com.carlink.video.proxy). Bouncy Castle's TLS, MIT-style
    // licence; added on Scott's OK, 11 Nov.
    val bouncyCastleVersion = "1.80"
    implementation("org.bouncycastle:bcprov-jdk18on:$bouncyCastleVersion")
    implementation("org.bouncycastle:bctls-jdk18on:$bouncyCastleVersion")
    implementation("org.bouncycastle:bcutil-jdk18on:$bouncyCastleVersion")

    // FAT32 on the USB stick a stock adapter shares, for its conversion (Apache-2.0). Only the file
    // system is used: the stick is reached through the bridge (convert/BulkOnlyStorage), not libaums' own
    // USB driver, and neither Android's mount nor SAF is relied on.
    implementation("me.jahnen.libaums:core:0.10.0")

    // Testing
    testImplementation("junit:junit:4.13.2")
    // Real org.json for unit tests. The android.jar the unit-test classpath uses ships STUBS whose
    // methods throw ("not mocked"), so anything parsing JSON off the device — the known-device
    // store's document, MGMT_INFO — is untestable without this. Same coordinates AOSP itself uses.
    testImplementation("org.json:json:20250107")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    // Compose UI tests under Robolectric too: the pane's swipe surface is measured in a unit test.
    testImplementation(platform("androidx.compose:compose-bom:2026.06.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.06.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
