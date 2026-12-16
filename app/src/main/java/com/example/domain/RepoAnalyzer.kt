package com.example.domain

import com.example.data.remote.GitHubReleaseDto
import com.example.data.remote.GitHubRepoDto
import com.example.data.remote.GitHubTreeItemDto
import com.example.data.remote.GitHubWorkflowDto

object RepoAnalyzer {

    fun analyze(
        repo: GitHubRepoDto,
        treeItems: List<GitHubTreeItemDto>,
        releases: List<GitHubReleaseDto>,
        workflows: List<GitHubWorkflowDto>
    ): RepoInspectionReport {
        val filePaths = treeItems.filter { it.type == "blob" }.map { it.path }
        val lowerPaths = filePaths.map { it.lowercase() }

        fun findFirst(predicate: (String) -> Boolean): String? {
            val idx = lowerPaths.indexOfFirst(predicate)
            return if (idx >= 0) filePaths[idx] else null
        }

        val manifestPath = findFirst { it.endsWith("androidmanifest.xml") && !it.contains("/test/") && !it.contains("/androidtest/") }
        val gradleBuildPath = findFirst {
            it == "build.gradle" || it == "build.gradle.kts" ||
                it.endsWith("/build.gradle") || it.endsWith("/build.gradle.kts")
        }
        val appGradlePath = findFirst {
            it == "app/build.gradle" || it == "app/build.gradle.kts" ||
                it == "android/app/build.gradle" || it == "android/app/build.gradle.kts" ||
                it.endsWith("/app/build.gradle") || it.endsWith("/app/build.gradle.kts")
        }
        val settingsGradlePath = findFirst {
            it == "settings.gradle" || it == "settings.gradle.kts" ||
                it == "android/settings.gradle" || it == "android/settings.gradle.kts"
        }
        val gradlewPath = findFirst { it == "gradlew" || it == "android/gradlew" || it.endsWith("/gradlew") }
        val pubspecPath = findFirst { it == "pubspec.yaml" || it.endsWith("/pubspec.yaml") }
        val packageJsonPath = findFirst { it == "package.json" }
        val capacitorConfigPath = findFirst { it.startsWith("capacitor.config.") || it == "ionic.config.json" }
        val cordovaConfigPath = findFirst { it == "config.xml" }
        val indexHtmlPath = findFirst { it == "index.html" || it == "public/index.html" || it == "src/index.html" }
        val webBundlerPath = findFirst {
            it.startsWith("vite.config.") || it.startsWith("next.config.") ||
                it.startsWith("nuxt.config.") || it == "angular.json" || it.startsWith("webpack.config.")
        }
        val iosProjectPath = findFirst {
            it.endsWith(".xcodeproj/project.pbxproj") || it == "package.swift" || it.endsWith(".podspec")
        }
        val pythonPath = findFirst {
            it == "requirements.txt" || it == "pyproject.toml" || it == "setup.py" || it == "pipfile"
        }
        val backendCliPath = findFirst {
            it == "cargo.toml" || it == "go.mod" || it == "cmakelists.txt" || it == "makefile" || it == "pom.xml"
        }

        val hasAndroidDir = treeItems.any {
            it.path.equals("android", ignoreCase = true) ||
                it.path.startsWith("android/", ignoreCase = true)
        }
        val hasFlutterAndroid = pubspecPath != null && (hasAndroidDir || appGradlePath != null)
        val hasReactNativeAndroid = packageJsonPath != null && hasAndroidDir && (manifestPath != null || appGradlePath != null)
        val hasCapacitorAndroid = capacitorConfigPath != null && hasAndroidDir
        val hasCordovaAndroid = cordovaConfigPath != null && (hasAndroidDir || manifestPath != null)
        val hasNativeAndroid = manifestPath != null && (gradleBuildPath != null || settingsGradlePath != null)

        val releaseApks = releases.flatMap { release ->
            release.assets
                .filter { asset ->
                    asset.name.endsWith(".apk", ignoreCase = true) &&
                        GitHubUrlParser.isSafeDownloadUrl(asset.browserDownloadUrl)
                }
                .map { asset ->
                    ReleaseApkAsset(
                        tagName = release.tagName.ifBlank { release.name.orEmpty() },
                        assetName = asset.name,
                        sizeBytes = asset.sizeBytes,
                        downloadUrl = asset.browserDownloadUrl,
                        downloadCount = asset.downloadCount
                    )
                }
        }

        val androidWorkflow = workflows.firstOrNull { wf ->
            val combined = "${wf.name} ${wf.path}".lowercase()
            wf.state.equals("active", ignoreCase = true) &&
                (combined.contains("android") || combined.contains("apk") ||
                    combined.contains("gradle") || combined.contains("flutter") ||
                    combined.contains("build") || combined.contains("release"))
        }

        // Determine framework & verdict
        val framework: ProjectFramework
        val verdict: ConvertVerdict
        val summaryAr: String
        val reasons = mutableListOf<String>()

        when {
            hasFlutterAndroid -> {
                framework = ProjectFramework.FLUTTER
                verdict = ConvertVerdict.CONVERTIBLE
                summaryAr = "المشروع مبني بإطار Flutter ويحتوي على مجلد Android كامل، ويمكن تحويله وبناؤه مباشرة إلى ملف APK."
                reasons += "تم العثور على ملف pubspec.yaml الخاص بمشاريع Flutter."
                reasons += "يحتوي المستودع على وحدة Android جاهزة للبناء عبر الأمر flutter build apk."
                if (releaseApks.isNotEmpty()) {
                    reasons += "يتوفر بالفعل ${releaseApks.size} ملف APK جاهز للتحميل المباشر في قسم الإصدارات."
                }
            }

            hasCapacitorAndroid -> {
                framework = ProjectFramework.CAPACITOR_IONIC
                verdict = ConvertVerdict.CONVERTIBLE
                summaryAr = "المشروع يعتمد على Capacitor / Ionic مع منصة Android مدمجة، ويمكن بناؤه كملف APK."
                reasons += "تم اكتشاف إعدادات Capacitor ($capacitorConfigPath) مع مجلد android/."
                reasons += "يمكن بناء ملف APK باستخدام Node.js ثم Gradle داخل مجلد android."
            }

            hasReactNativeAndroid -> {
                framework = ProjectFramework.REACT_NATIVE
                verdict = ConvertVerdict.CONVERTIBLE
                summaryAr = "المشروع مبني بإطار React Native ويضم مجلد Android الأصلي، ويمكن تحويله إلى ملف APK."
                reasons += "تم رصد package.json مع مشروع Gradle داخل مجلد android/."
                reasons += "يمكن تجميع حزمة JavaScript وبناء APK عبر Gradle في GitHub Actions."
            }

            hasCordovaAndroid -> {
                framework = ProjectFramework.CORDOVA
                verdict = ConvertVerdict.CONVERTIBLE
                summaryAr = "المشروع يعتمد على Apache Cordova ويحتوي على إعدادات Android القابلة للبناء إلى APK."
                reasons += "تم العثور على ملف config.xml مع بنية Android."
            }

            hasNativeAndroid -> {
                framework = ProjectFramework.ANDROID_GRADLE
                verdict = ConvertVerdict.CONVERTIBLE
                summaryAr = "هذا مشروع Android أصلي يعتمد على Gradle ويحتوي على AndroidManifest.xml، وهو قابل للتحويل إلى ملف APK مباشرة."
                reasons += "تم التحقق من وجود ملف AndroidManifest.xml ($manifestPath)."
                reasons += "تم التحقق من وجود سكربتات Gradle (${appGradlePath ?: gradleBuildPath})."
                if (gradlewPath != null) {
                    reasons += "يتوفر Gradle Wrapper ($gradlewPath) مما يضمن توافق إصدار البناء."
                } else {
                    reasons += "لا يحتوي المستودع على gradlew، وسيتم استخدام Gradle المثبت على خادم البناء."
                }
                if (releaseApks.isNotEmpty()) {
                    reasons += "يوجد ${releaseApks.size} ملف APK جاهز ومبني مسبقاً في إصدارات GitHub."
                }
            }

            releaseApks.isNotEmpty() -> {
                framework = ProjectFramework.ANDROID_GRADLE
                verdict = ConvertVerdict.CONVERTIBLE
                summaryAr = "يحتوي المستودع على ملفات APK جاهزة في قسم الإصدارات (Releases) ويمكن تحميلها مباشرة."
                reasons += "تم العثور على ${releaseApks.size} ملف APK منشور في إصدارات المستودع."
                if (manifestPath == null) {
                    reasons += "قد تكون بنية الكود المصدري مخصصة أو داخل مجلد فرعي غير قياسي."
                }
            }

            indexHtmlPath != null || webBundlerPath != null || (packageJsonPath != null && !hasAndroidDir) -> {
                framework = ProjectFramework.WEB_FRONTEND
                verdict = ConvertVerdict.WEB_WRAPPABLE
                summaryAr = "هذا مشروع ويب (Frontend) ولا يحتوي على كود Android أصلي. لا يمكن بناؤه مباشرة بـ Gradle، لكن يمكن تغليفه كتطبيق WebView / Capacitor."
                reasons += "تم رصد ملفات تطبيق ويب (${webBundlerPath ?: indexHtmlPath ?: packageJsonPath})."
                reasons += "لا يوجد ملف AndroidManifest.xml ولا مجلد android/ في المستودع."
                reasons += "يمكنك استخدام ملف سير العمل الجاهز أدناه أو إضافة Capacitor لتغليفه كـ APK."
            }

            iosProjectPath != null -> {
                framework = ProjectFramework.IOS_ONLY
                verdict = ConvertVerdict.NOT_CONVERTIBLE
                summaryAr = "لا يمكن تحويل هذا المستودع إلى APK لأنه مشروع iOS / Apple فقط (Swift / Xcode) ولا يدعم Android."
                reasons += "تم العثور على ملفات مشروع Apple/Xcode ($iosProjectPath)."
                reasons += "لا توجد أي ملفات Gradle أو AndroidManifest.xml أو إطار متعدد المنصات."
            }

            pythonPath != null -> {
                framework = ProjectFramework.PYTHON
                verdict = ConvertVerdict.NOT_CONVERTIBLE
                summaryAr = "لا يمكن تحويل هذا المشروع مباشرة إلى APK لأنه مشروع Python بدون إعدادات Android (مثل Buildozer / Chaquopy)."
                reasons += "تم اكتشاف ملفات بيئة Python ($pythonPath)."
                reasons += "لا يحتوي المستودع على بنية Android أو ملفات Gradle."
            }

            backendCliPath != null -> {
                framework = ProjectFramework.BACKEND_CLI
                verdict = ConvertVerdict.NOT_CONVERTIBLE
                summaryAr = "لا يمكن تحويل هذا المستودع إلى تطبيق أندرويد APK لأنه مشروع نظام/خادم أو مكتبة سطر أوامر."
                reasons += "تم اكتشاف نظام بناء غير مخصص لأندرويد ($backendCliPath)."
                reasons += "يفتقر المشروع إلى AndroidManifest.xml وبنية تطبيق Android."
            }

            filePaths.isNotEmpty() && filePaths.all {
                val lower = it.lowercase()
                lower.endsWith(".md") || lower.endsWith(".txt") || lower.endsWith(".png") ||
                    lower.endsWith(".jpg") || lower.endsWith(".svg") || lower.endsWith(".pdf") ||
                    lower == "license" || lower.startsWith(".")
            } -> {
                framework = ProjectFramework.DOCS_ONLY
                verdict = ConvertVerdict.NOT_CONVERTIBLE
                summaryAr = "لا يمكن تحويل هذا المستودع إلى APK لأنه يحتوي على ملفات توثيق أو موارد نصية فقط دون كود برمجي."
                reasons += "جميع الملفات المكتشفة في الشجرة عبارة عن مستندات أو صور."
            }

            else -> {
                framework = ProjectFramework.UNKNOWN
                verdict = ConvertVerdict.NOT_CONVERTIBLE
                summaryAr = "لا يمكن تحويل هذا المستودع إلى ملف APK لعدم وجود بنية مشروع Android أو إطار مدعوم (Gradle / Flutter / React Native)."
                reasons += "لم يتم العثور على AndroidManifest.xml أو ملفات بناء Android (build.gradle)."
                if (!repo.language.isNullOrBlank()) {
                    reasons += "اللغة الأساسية المكتشفة هي ${repo.language} بدون تهيئة لتطبيق Android."
                }
            }
        }

        // Build structured diagnostic checks
        val checks = mutableListOf<DiagnosticCheck>()

        checks += DiagnosticCheck(
            titleAr = "ملف AndroidManifest.xml",
            detailAr = if (manifestPath != null) "تم العثور عليه في المستودع" else "غير موجود في شجرة المشروع",
            status = if (manifestPath != null) CheckStatus.PASS else CheckStatus.FAIL,
            matchedPath = manifestPath
        )

        val buildSystemPath = appGradlePath ?: gradleBuildPath ?: pubspecPath
        checks += DiagnosticCheck(
            titleAr = "نظام بناء Android (Gradle / Flutter)",
            detailAr = if (buildSystemPath != null) "تم اكتشاف ملفات البناء بنجاح" else "لم يتم العثور على build.gradle أو pubspec.yaml",
            status = if (buildSystemPath != null) CheckStatus.PASS else CheckStatus.FAIL,
            matchedPath = buildSystemPath
        )

        checks += DiagnosticCheck(
            titleAr = "أداة Gradle Wrapper (gradlew)",
            detailAr = when {
                gradlewPath != null -> "متوفرة لضمان بناء متطابق"
                verdict == ConvertVerdict.CONVERTIBLE -> "غير موجودة — سيتم استخدام Gradle الافتراضي على الخادم"
                else -> "غير متوفرة"
            },
            status = when {
                gradlewPath != null -> CheckStatus.PASS
                verdict == ConvertVerdict.CONVERTIBLE -> CheckStatus.WARN
                else -> CheckStatus.FAIL
            },
            matchedPath = gradlewPath
        )

        checks += DiagnosticCheck(
            titleAr = "إصدارات APK الجاهزة (Releases)",
            detailAr = if (releaseApks.isNotEmpty()) {
                "يتوفر ${releaseApks.size} ملف APK جاهز للتحميل الفوري"
            } else {
                "لا توجد ملفات APK منشورة مسبقاً في Releases"
            },
            status = if (releaseApks.isNotEmpty()) CheckStatus.PASS else CheckStatus.WARN
        )

        checks += DiagnosticCheck(
            titleAr = "سير عمل GitHub Actions",
            detailAr = if (androidWorkflow != null) {
                "تم العثور على سير عمل نشط: ${androidWorkflow.name}"
            } else {
                "لا يوجد سير عمل بناء جاهز — يمكن إنشاء ملف بناء تلقائي"
            },
            status = if (androidWorkflow != null) CheckStatus.PASS else CheckStatus.WARN,
            matchedPath = androidWorkflow?.path
        )

        val workflowYaml = generateWorkflowYaml(
            framework = framework,
            defaultBranch = repo.defaultBranch.ifBlank { "main" },
            hasGradlew = gradlewPath != null
        )

        return RepoInspectionReport(
            fullName = repo.fullName,
            owner = repo.owner.login,
            repoName = repo.name,
            ownerAvatarUrl = repo.owner.avatarUrl,
            htmlUrl = repo.htmlUrl,
            description = repo.description.orEmpty(),
            defaultBranch = repo.defaultBranch.ifBlank { "main" },
            primaryLanguage = repo.language ?: "غير محدد",
            stars = repo.stargazersCount,
            sizeKb = repo.sizeKb,
            verdict = verdict,
            framework = framework,
            frameworkLabelAr = framework.labelAr,
            summaryAr = summaryAr,
            reasonsAr = reasons,
            checks = checks,
            releaseApks = releaseApks,
            workflowYaml = workflowYaml,
            existingWorkflowPath = androidWorkflow?.path,
            inspectedAt = System.currentTimeMillis()
        )
    }

    fun generateWorkflowYaml(
        framework: ProjectFramework,
        defaultBranch: String,
        hasGradlew: Boolean
    ): String {
        return when (framework) {
            ProjectFramework.FLUTTER -> """
                name: Repo2APK Flutter Build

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

                      - name: Set up Flutter
                        uses: subosito/flutter-action@v2
                        with:
                          channel: stable

                      - name: Install dependencies
                        run: flutter pub get

                      - name: Build Debug APK
                        run: flutter build apk --debug

                      - name: Upload APK Artifact
                        uses: actions/upload-artifact@v4
                        with:
                          name: app-apk
                          path: build/app/outputs/flutter-apk/*.apk
            """.trimIndent()

            ProjectFramework.REACT_NATIVE -> """
                name: Repo2APK React Native Build

                on:
                  workflow_dispatch:

                jobs:
                  build-apk:
                    runs-on: ubuntu-latest
                    steps:
                      - name: Checkout repository
                        uses: actions/checkout@v4

                      - name: Set up Node.js
                        uses: actions/setup-node@v4
                        with:
                          node-version: '20'

                      - name: Set up JDK 17
                        uses: actions/setup-java@v4
                        with:
                          distribution: temurin
                          java-version: '17'

                      - name: Install JS dependencies
                        run: npm install --legacy-peer-deps

                      - name: Build Android Debug APK
                        working-directory: android
                        run: |
                          chmod +x ./gradlew
                          ./gradlew assembleDebug

                      - name: Upload APK Artifact
                        uses: actions/upload-artifact@v4
                        with:
                          name: app-apk
                          path: android/app/build/outputs/apk/**/*.apk
            """.trimIndent()

            ProjectFramework.CAPACITOR_IONIC -> """
                name: Repo2APK Capacitor Build

                on:
                  workflow_dispatch:

                jobs:
                  build-apk:
                    runs-on: ubuntu-latest
                    steps:
                      - name: Checkout repository
                        uses: actions/checkout@v4

                      - name: Set up Node.js
                        uses: actions/setup-node@v4
                        with:
                          node-version: '20'

                      - name: Set up JDK 17
                        uses: actions/setup-java@v4
                        with:
                          distribution: temurin
                          java-version: '17'

                      - name: Build Web Assets & Sync Android
                        run: |
                          npm install --legacy-peer-deps
                          npm run build
                          npx cap sync android

                      - name: Build Debug APK
                        working-directory: android
                        run: |
                          chmod +x ./gradlew
                          ./gradlew assembleDebug

                      - name: Upload APK Artifact
                        uses: actions/upload-artifact@v4
                        with:
                          name: app-apk
                          path: android/app/build/outputs/apk/**/*.apk
            """.trimIndent()

            ProjectFramework.ANDROID_GRADLE, ProjectFramework.CORDOVA -> {
                val buildCommand = if (hasGradlew) {
                    "chmod +x ./gradlew\n          ./gradlew assembleDebug"
                } else {
                    "gradle assembleDebug"
                }
                """
                name: Repo2APK Android Build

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

                      - name: Build Debug APK
                        run: |
                          $buildCommand

                      - name: Upload APK Artifact
                        uses: actions/upload-artifact@v4
                        with:
                          name: app-apk
                          path: "**/build/outputs/apk/**/*.apk"
                """.trimIndent()
            }

            else -> ""
        }
    }
}
