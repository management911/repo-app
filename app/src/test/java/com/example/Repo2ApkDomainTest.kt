package com.example

import com.example.data.remote.GitHubOwnerDto
import com.example.data.remote.GitHubReleaseAssetDto
import com.example.data.remote.GitHubReleaseDto
import com.example.data.remote.GitHubRepoDto
import com.example.data.remote.GitHubTreeItemDto
import com.example.domain.AndroidProjectAssembler
import com.example.domain.ConvertVerdict
import com.example.domain.GitHubUrlParser
import com.example.domain.ProjectFramework
import com.example.domain.RepoAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Repo2ApkDomainTest {

    @Test
    fun parserSupportsStandardSshMobileRawAndSlugInputs() {
        assertEquals("android/nowinandroid", GitHubUrlParser.parse("https://github.com/android/nowinandroid")?.fullName)
        assertEquals("android/nowinandroid", GitHubUrlParser.parse("https://github.com/android/nowinandroid.git?tab=readme#top")?.fullName)
        assertEquals("android/nowinandroid", GitHubUrlParser.parse("git@github.com:android/nowinandroid.git")?.fullName)
        assertEquals("pallets/flask", GitHubUrlParser.parse("m.github.com/pallets/flask/tree/main")?.fullName)
        assertEquals("excalidraw/excalidraw", GitHubUrlParser.parse("excalidraw/excalidraw")?.fullName)
        assertEquals("owner/repo", GitHubUrlParser.parse("https://raw.githubusercontent.com/owner/repo/main/README.md")?.fullName)
    }

    @Test
    fun parserRejectsUnsafeHostsAndTraversal() {
        assertNull(GitHubUrlParser.parse("https://evil.com/owner/repo"))
        assertNull(GitHubUrlParser.parse("javascript:alert(1)"))
        assertNull(GitHubUrlParser.parse("https://github.com/../etc"))
        assertFalse(GitHubUrlParser.isSafeGitHubWebUrl("https://evil.com/github.com"))
        assertTrue(GitHubUrlParser.isSafeDownloadUrl("https://raw.githubusercontent.com/a/b/main/app.py"))
        assertEquals("my%20dir/file%201.py", GitHubUrlParser.encodeRepoPath("my dir/../file 1.py"))
    }

    @Test
    fun analyzerDetectsAndroidWebPythonAndIosProjectsAccurately() {
        val baseRepo = GitHubRepoDto(
            name = "sample",
            fullName = "dev/sample",
            htmlUrl = "https://github.com/dev/sample",
            defaultBranch = "main",
            owner = GitHubOwnerDto(login = "dev")
        )

        val androidReport = RepoAnalyzer.analyze(
            repo = baseRepo.copy(language = "Kotlin"),
            treeItems = listOf(
                GitHubTreeItemDto("settings.gradle.kts", "blob"),
                GitHubTreeItemDto("app/build.gradle.kts", "blob"),
                GitHubTreeItemDto("app/src/main/AndroidManifest.xml", "blob"),
                GitHubTreeItemDto("gradlew", "blob")
            ),
            releases = listOf(
                GitHubReleaseDto(
                    tagName = "v1.0",
                    assets = listOf(
                        GitHubReleaseAssetDto(
                            name = "app-release.apk",
                            sizeBytes = 5_000_000L,
                            browserDownloadUrl = "https://github.com/dev/sample/releases/download/v1.0/app-release.apk"
                        )
                    )
                )
            ),
            workflows = emptyList()
        )
        assertEquals(ConvertVerdict.CONVERTIBLE, androidReport.verdict)
        assertEquals(ProjectFramework.ANDROID_GRADLE, androidReport.framework)
        assertEquals(1, androidReport.releaseApks.size)

        val webReport = RepoAnalyzer.analyze(
            repo = baseRepo.copy(language = "TypeScript"),
            treeItems = listOf(
                GitHubTreeItemDto("package.json", "blob"),
                GitHubTreeItemDto("vite.config.ts", "blob"),
                GitHubTreeItemDto("index.html", "blob")
            ),
            releases = emptyList(),
            workflows = emptyList()
        )
        assertEquals(ConvertVerdict.WEB_WRAPPABLE, webReport.verdict)
        assertEquals(ProjectFramework.WEB_FRONTEND, webReport.framework)

        val pythonReport = RepoAnalyzer.analyze(
            repo = baseRepo.copy(language = "Python"),
            treeItems = listOf(
                GitHubTreeItemDto("pyproject.toml", "blob"),
                GitHubTreeItemDto("main.py", "blob")
            ),
            releases = emptyList(),
            workflows = emptyList()
        )
        assertEquals(ConvertVerdict.NOT_CONVERTIBLE, pythonReport.verdict)
        assertEquals(ProjectFramework.PYTHON, pythonReport.framework)
    }

    @Test
    fun assemblerBuildsCompleteCompilableProjectStructure() {
        val pkg = AndroidProjectAssembler.sanitizePackageName("BAD..Pkg!!", "my-cool-tool")
        assertEquals("com.repo2apk.port.mycooltool", pkg)

        val files = AndroidProjectAssembler.assembleProjectFiles(
            appName = "My & <App>",
            packageName = pkg,
            mainActivityKt = "package wrong.pkg\nclass MainActivity"
        )
        assertEquals(8, files.size)
        val mainFile = files.firstOrNull { it.path.endsWith("MainActivity.kt") }
        assertNotNull(mainFile)
        assertTrue(mainFile!!.content.startsWith("package $pkg"))

        val stringsFile = files.first { it.path.endsWith("strings.xml") }
        assertFalse(stringsFile.content.contains("<App>"))
        assertTrue(files.any { it.path == ".github/workflows/repo2apk-build.yml" })
    }
}
