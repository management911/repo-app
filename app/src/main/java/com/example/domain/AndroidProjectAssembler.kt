package com.example.domain

object AndroidProjectAssembler {

    private val packageSegmentRegex = Regex("[^a-z0-9]")

    fun sanitizePackageName(rawPackage: String, fallbackSlug: String): String {
        val cleanSlug = fallbackSlug
            .lowercase()
            .replace(packageSegmentRegex, "")
            .ifBlank { "portedapp" }
            .let { if (it.first().isDigit()) "app$it" else it }
            .take(24)

        val parts = rawPackage.lowercase()
            .split('.')
            .map { seg ->
                seg.replace(packageSegmentRegex, "")
                    .let { if (it.isNotEmpty() && it.first().isDigit()) "p$it" else it }
            }
            .filter { it.isNotBlank() }

        return if (parts.size >= 3) {
            parts.take(4).joinToString(".")
        } else {
            "com.repo2apk.port.$cleanSlug"
        }
    }

    fun sanitizeAppName(rawName: String, fallbackName: String): String {
        val cleaned = rawName
            .replace(Regex("[\\r\\n\"<>\\\\&]"), " ")
            .trim()
            .take(28)
        return cleaned.ifBlank { fallbackName.take(28).ifBlank { "Ported App" } }
    }

    fun assembleProjectFiles(
        appName: String,
        packageName: String,
        mainActivityKt: String
    ): List<GeneratedAndroidFile> {
        val safeAppName = sanitizeAppName(appName, "PortedApp")
        val xmlSafeAppName = safeAppName
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("'", "\\'")
        val packagePath = packageName.replace('.', '/')

        val normalizedMainActivity = normalizeMainActivityPackage(
            rawCode = mainActivityKt,
            targetPackage = packageName
        )

        val settingsGradle = """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "Repo2ApkPort"
            include(":app")
        """.trimIndent()

        val rootBuildGradle = """
            plugins {
                id("com.android.application") version "8.7.3" apply false
                id("org.jetbrains.kotlin.android") version "2.0.21" apply false
                id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
            }
        """.trimIndent()

        val gradleProperties = """
            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
            android.useAndroidX=true
            kotlin.code.style=official
            android.nonTransitiveRClass=true
        """.trimIndent()

        val appBuildGradle = """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
                id("org.jetbrains.kotlin.plugin.compose")
            }

            android {
                namespace = "$packageName"
                compileSdk = 35

                defaultConfig {
                    applicationId = "$packageName"
                    minSdk = 24
                    targetSdk = 35
                    versionCode = 1
                    versionName = "1.0"
                }

                buildTypes {
                    release {
                        isMinifyEnabled = false
                    }
                }

                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }

                kotlinOptions {
                    jvmTarget = "17"
                }

                buildFeatures {
                    compose = true
                }
            }

            dependencies {
                implementation(platform("androidx.compose:compose-bom:2024.10.01"))
                implementation("androidx.core:core-ktx:1.15.0")
                implementation("androidx.activity:activity-compose:1.9.3")
                implementation("androidx.compose.ui:ui")
                implementation("androidx.compose.ui:ui-graphics")
                implementation("androidx.compose.material3:material3")
                implementation("androidx.compose.material:material-icons-extended")
            }
        """.trimIndent()

        val manifestXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <uses-permission android:name="android.permission.INTERNET" />

                <application
                    android:allowBackup="true"
                    android:label="@string/app_name"
                    android:supportsRtl="true"
                    android:theme="@android:style/Theme.Material.NoActionBar">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent()

        val stringsXml = """
            <resources>
                <string name="app_name">$xmlSafeAppName</string>
            </resources>
        """.trimIndent()

        val workflowYaml = """
            name: Repo2APK Generated Android Build

            on:
              workflow_dispatch:

            jobs:
              build-apk:
                runs-on: ubuntu-latest
                steps:
                  - name: Checkout repository
                    uses: actions/checkout@v4

                  - name: Set up JDK 17
                    uses: actions/setup-java@v4
                    with:
                      distribution: temurin
                      java-version: '17'

                  - name: Setup Gradle
                    uses: gradle/actions/setup-gradle@v4
                    with:
                      gradle-version: '8.9'

                  - name: Build Debug APK
                    run: gradle assembleDebug

                  - name: Upload APK Artifact
                    uses: actions/upload-artifact@v4
                    with:
                      name: app-debug-apk
                      path: app/build/outputs/apk/debug/*.apk
        """.trimIndent()

        return listOf(
            GeneratedAndroidFile("settings.gradle.kts", settingsGradle),
            GeneratedAndroidFile("build.gradle.kts", rootBuildGradle),
            GeneratedAndroidFile("gradle.properties", gradleProperties),
            GeneratedAndroidFile("app/build.gradle.kts", appBuildGradle),
            GeneratedAndroidFile("app/src/main/AndroidManifest.xml", manifestXml),
            GeneratedAndroidFile("app/src/main/res/values/strings.xml", stringsXml),
            GeneratedAndroidFile("app/src/main/java/$packagePath/MainActivity.kt", normalizedMainActivity),
            GeneratedAndroidFile(".github/workflows/repo2apk-build.yml", workflowYaml)
        )
    }

    private fun normalizeMainActivityPackage(rawCode: String, targetPackage: String): String {
        val trimmed = rawCode.trim()
        val lines = trimmed.lines().toMutableList()
        val pkgIndex = lines.indexOfFirst { it.trimStart().startsWith("package ") }
        return if (pkgIndex >= 0) {
            lines[pkgIndex] = "package $targetPackage"
            lines.joinToString("\n")
        } else {
            "package $targetPackage\n\n$trimmed"
        }
    }
}
