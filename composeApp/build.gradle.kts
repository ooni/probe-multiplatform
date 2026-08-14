import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.jetbrainsComposeCompiler)
    alias(libs.plugins.cocoapods)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.javafx) apply false
    // The Sentry Android Gradle plugin instruments the Android application and
    // uploads ProGuard mappings, so it lives in the :androidApp module now.
    alias(libs.plugins.sentryKmp)

    id("ooni.common")
}

val organization: String? by project

val config = Organization.fromKey(organization).config

val appVersionName = libs.versions.app.versionName
    .get()

// Active desktop distribution channel (resolved from -PdesktopDistribution).
// Drives whether JavaFX is on the classpath and which OoniWebView actual is
// compiled. The desktop packaging itself (compose.desktop) lives in :desktopApp.
val dist = distribution()

val javaFxParts = listOf("base", "graphics", "controls", "media", "web", "swing")
val javaFxVersion = "26.0.1"

if (dist.bundlesJavaFx) {
    apply(
        plugin = libs.plugins.javafx
            .get()
            .pluginId,
    )
}

kotlin {
    android {
        namespace = "org.ooni.probe.shared"
        compileSdk = libs.versions.android.compileSdk
            .get()
            .toInt()
        minSdk = libs.versions.android.minSdk
            .get()
            .toInt()
        compilerOptions.jvmTarget.set(JvmTarget.JVM_25)
        // Launcher icons, notification_icon and provider_paths live in
        // commonMain/res (and per-org res copied there by the branding task);
        // merge them into the library's Android resources so the :androidApp
        // manifest can reference them.
        androidResources {
            enable = true
        }

        // No Android host/device tests here: the Android entry points and the
        // instrumented UI tests that exercise them live in :androidApp now, and
        // shared (commonTest) logic is covered by :composeApp:desktopTest (JVM)
        // and the iOS test target.
    }

    // iosX64 is no longer supported by Compose Multiplatform
    // https://github.com/JetBrains/compose-multiplatform/pull/5514
    iosArm64()
    iosSimulatorArm64()
    jvm("desktop")

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    cocoapods {
        ios.deploymentTarget = "15.0"

        version = "1.0.0"
        summary = "Compose App"
        homepage = "https://github.com/ooni/probe-multiplatform"

        framework {
            baseName = "composeApp"
            isStatic = true
            binaryOption("bundleId", "composeApp")
            // Export :probeCore (passport bridge/models, engine, domain types moved out of
            // composeApp) into the framework header. Without export they resolve for Kotlin but are
            // invisible to Swift in iosApp.
            export(project(":probeCore"))
        }
        podfile = project.file("../iosApp/Podfile")
    }

    sourceSets {
        androidMain {
            // The flavor-specific Android code that STAYS here (the `Instrumentation`
            // expect/actual, plus FlavorConfig / AndroidUpdateMonitoring / AppReview
            // consumed by the moved entry points) is selected by task name, mirroring
            // the commonFullMain/commonFdroidMain selection. (Entry points, workers and
            // platform bridges now live in :androidApp.)
            kotlin.srcDir("src/${selectedAndroidFlavorDir()}/kotlin")
            dependencies {
                implementation(libs.compose.ui.tooling.preview)
                implementation(libs.compose.ui.tooling)
                implementation(libs.bundles.android)
                implementation(libs.bundles.mobile)
                implementation("${libs.jna.asProvider().get()}@aar")
                implementation("${libs.passport.android.get()}:@aar")
                // The Android engine bridge + flavor code live here (platform
                // implementations). fdroid/xperimental swap the oonimkall artifact;
                // full additionally pulls Play app-update/review for
                // AndroidUpdateMonitoring/AppReview.
                when {
                    isFdroidTaskRequested() ->
                        implementation("${libs.oonimkall.android.get()}:@aar")
                    isXperimentalTaskRequested() ->
                        implementation(files("libs/android-oonimkall.aar"))
                    else -> { // full
                        implementation(libs.bundles.full.android)
                        implementation("${libs.oonimkall.android.get()}:@aar")
                    }
                }
            }
        }
        val probeCoreSrc = project(":probeCore").projectDir.resolve("src")
        commonMain {
            // The model factories from :probeCore's tests are part of the main code here: the apps
            // use them, through DatabaseHelper, to seed screenshot data. Also visible to the tests.
            kotlin.srcDir(probeCoreSrc.resolve("commonTestFactories/kotlin"))
            dependencies {
                // `api` (not `implementation`) so the framework can `export(project(":probeCore"))`
                // and expose probeCore's public API (passport/engine/domain types) to Swift.
                api(project(":probeCore"))
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.compose.material3)
                implementation(libs.compose.ui)
                implementation(libs.compose.components)
                implementation(libs.compose.ui.tooling.preview)
                implementation(libs.bundles.ui)
                implementation(libs.bundles.ui.tooling)

                if (!isFdroidTaskRequested()) {
                    kotlin.srcDir("src/commonFullMain/kotlin")
                } else {
                    kotlin.srcDir("src/commonFdroidMain/kotlin")
                }
            }
            kotlin.srcDir(if (isDebugTaskRequested()) "src/commonMain/debug/kotlin" else "src/commonMain/release/kotlin")
            kotlin.srcDir("src/${config.folder}/kotlin")
            // SharedBuildConfig holds values needed by common (all-platform) code, so it is
            // generated into commonMain and compiles into every target (Android, iOS, desktop).
            kotlin.srcDir(tasks.named("generateSharedBuildConfig"))
        }
        iosMain.dependencies {
            implementation(libs.bundles.mobile)
            implementation(libs.bundles.ios)
        }
        val desktopMain by getting {
            // The OoniWebView desktop actual is distribution-specific: JavaFX
            // builds get the embedded WebView, the Mac App Store build gets an
            // external-browser fallback that references no javafx.* symbols.
            if (dist.bundlesJavaFx) {
                kotlin.srcDir("src/desktopJavaFxMain/kotlin")
            } else {
                kotlin.srcDir("src/desktopNoJavaFxMain/kotlin")
            }
            // DesktopBuildConfig is desktop-only, so it is generated into desktopMain (not
            // commonMain); :desktopApp reaches it through implementation(project(":composeApp")).
            kotlin.srcDir(tasks.named("generateDesktopBuildConfig"))
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.bundles.desktop)
                // DesktopNetworkTypeFinder / native bridge loading, shared with :cliApp.
                implementation(project(":desktopShared"))

                if (dist.bundlesJavaFx) {
                    // The embedded WebView actual needs JavaFX. As JavaFX has
                    // platform-specific dependencies, we add them manually.
                    val fxSuffix = getJavaFxSuffix()
                    javaFxParts.forEach {
                        implementation("org.openjfx:javafx-$it:$javaFxVersion:$fxSuffix")
                    }
                }
            }
        }
        // Testing
        // Shared test fixtures from :probeCore (in-memory database/DataStore, fake engine
        // bridge), compiled into this module's tests as well.
        commonTest {
            kotlin.srcDir(probeCoreSrc.resolve("commonTestFixtures/kotlin"))
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.compose.ui.test)
            }
        }
        iosTest {
            kotlin.srcDir(probeCoreSrc.resolve("iosTestFixtures/kotlin"))
        }
        val desktopTest by getting {
            kotlin.srcDir(probeCoreSrc.resolve("desktopTestFixtures/kotlin"))
            dependencies {
                implementation(libs.sqldelight.jvm)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        all {
            languageSettings {
                sharedOptIns.forEach(::optIn)
                optIn("org.jetbrains.compose.resources.ExperimentalResourceApi")
                optIn("androidx.compose.foundation.ExperimentalFoundationApi")
                optIn("androidx.compose.material3.ExperimentalMaterial3Api")
                optIn("androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi")
                optIn("androidx.compose.ui.test.ExperimentalTestApi")
                optIn("androidx.compose.ui.ExperimentalComposeUiApi")
            }
        }
    }
}

configureTestTasks()

// The KMP library Android variant only reads src/androidMain/res by default.
// The launcher icons / notification_icon land in src/commonMain/res (copied
// there from src/<org>/res by copyBrandingToCommonResources), so add that
// directory to the Android resources for every variant.
androidComponents {
    onVariants { variant ->
        variant.sources.res?.addStaticSourceDirectory("src/commonMain/res")
    }
}

if (dist.bundlesJavaFx) {
    configure<org.openjfx.gradle.JavaFXOptions> {
        version = javaFxVersion
        modules = javaFxParts.map { "javafx.$it" }
    }
}

ktlint {
    filter {
        exclude {
            val p = it.file.path.replace('\\', '/')
            p.contains("/build/generated/")
        }
        include("**/kotlin/**")
    }
    additionalEditorconfig.put("ktlint_function_naming_ignore_when_annotated_with", "Composable")
}

compose.resources {
    publicResClass = true
    packageOfResClass = "ooniprobe.composeapp.generated.resources"
    generateResClass = always
}

version = appVersionName

// Sentry

// The Sentry Gradle plugin and its `sentry { }` configuration live in the
// :androidApp module now (they instrument the Android application and upload
// ProGuard mappings). These exclusions still apply here because they act on the
// Sentry Kotlin Multiplatform SDK's Android artifact, resolved via commonFullMain.
configurations.all {
    exclude(group = "io.sentry", module = "sentry-android-ndk")
    exclude(group = "io.sentry", module = "sentry-android-replay")
}

sentryKmp {
    autoInstall {
        // fdroid ships no crash reporting; only auto-install the KMP SDK dependency
        // into commonMain for full/xperimental builds.
        commonMain {
            enabled.set(!isFdroidTaskRequested())
        }
    }
}
