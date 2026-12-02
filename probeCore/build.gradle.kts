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
                implementation(desktopNativeLibrary("oonimkall-desktop"))
                // `api`: DesktopPassportBridge exposes the uniffi passport types.
                api(desktopNativeLibrary("passport"))
            }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("desktopTest") {
            dependencies {
                implementation(libs.sqldelight.jvm)
                implementation(libs.kotlinx.coroutines.test)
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
