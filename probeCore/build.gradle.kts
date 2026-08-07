import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.sqldelight)
    id("ooni.common")
}

val appVersionName = libs.versions.app.versionName
    .get()

kotlin {
    jvmToolchain(25)

    android {
        namespace = "org.ooni.probe.core"
        compileSdk = libs.versions.android.compileSdk
            .get()
            .toInt()
        minSdk = libs.versions.android.minSdk
            .get()
            .toInt()
        compilerOptions.jvmTarget.set(JvmTarget.JVM_25)
    }

    iosArm64()
    iosSimulatorArm64()
    jvm("desktop")

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        all { languageSettings { sharedOptIns.forEach(::optIn) } }
        commonMain.dependencies {
            // `api`: these types appear in probeCore's public API (models, repositories,
            // CoreDependencies), so consumers get them without re-declaring them.
            api(libs.bundles.core)
        }
        // SQLDelight driver and Ktor engine (DownloadFile) per platform.
        androidMain.dependencies {
            implementation(libs.sqldelight.android)
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native)
            implementation(libs.ktor.client.ios)
        }
        getByName("desktopMain") {
            dependencies {
                implementation(libs.bundles.core.desktop)
                // `api`: cliApp calls the oonimkall and passport native bindings directly, and
                // DesktopPassportBridge exposes the uniffi passport types.
                api(desktopNativeLibrary("oonimkall-desktop"))
                api(desktopNativeLibrary("passport"))
            }
        }
        // Test fixtures (in-memory database/DataStore, fake engine bridge) live in
        // src/*TestFixtures so :composeApp's tests compile them too. The model factories live in
        // src/commonTestFactories: :composeApp compiles them into its main code instead, because
        // the apps seed screenshot data with them (see its build file).
        commonTest {
            kotlin.srcDir("src/commonTestFactories/kotlin")
            kotlin.srcDir("src/commonTestFixtures/kotlin")
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        iosTest {
            kotlin.srcDir("src/iosTestFixtures/kotlin")
        }
        getByName("desktopTest") {
            kotlin.srcDir("src/desktopTestFixtures/kotlin")
            dependencies {
                implementation(libs.sqldelight.jvm)
            }
        }
    }
}

version = appVersionName

configureTestTasks()

sqldelight {
    databases {
        create("Database") {
            packageName = "org.ooni.probe"
            schemaOutputDirectory = file("src/commonMain/sqldelight/databases")
            verifyMigrations = true
        }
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
