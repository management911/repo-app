package com.example.domain

import java.net.URI
import java.net.URLEncoder

object GitHubUrlParser {

    private val ownerRegex = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})$")
    private val repoRegex = Regex("^[A-Za-z0-9._-]{1,100}$")
    private val allowedWebHosts = setOf("github.com", "www.github.com", "m.github.com")
    private val allowedParseHosts = setOf("github.com", "www.github.com", "m.github.com", "raw.githubusercontent.com")
    private val allowedDownloadHostSuffixes = listOf(
        "github.com",
        "githubusercontent.com"
    )

    fun parse(rawInput: String): ParsedGitHubRepo? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.length > 500) return null

        val sshNormalized = if (trimmed.startsWith("git@github.com:", ignoreCase = true)) {
            "https://github.com/" + trimmed.substringAfter("git@github.com:")
        } else {
            trimmed
        }

        val normalized = when {
            sshNormalized.startsWith("https://", ignoreCase = true) -> sshNormalized
            sshNormalized.startsWith("http://", ignoreCase = true) -> "https://" + sshNormalized.substring(7)
            sshNormalized.startsWith("github.com/", ignoreCase = true) -> "https://$sshNormalized"
            sshNormalized.startsWith("www.github.com/", ignoreCase = true) -> "https://$sshNormalized"
            sshNormalized.startsWith("m.github.com/", ignoreCase = true) -> "https://$sshNormalized"
            sshNormalized.startsWith("raw.githubusercontent.com/", ignoreCase = true) -> "https://$sshNormalized"
            !sshNormalized.contains("://") && sshNormalized.count { it == '/' } == 1 -> "https://github.com/$sshNormalized"
            else -> return null
        }

        val withoutQueryOrFragment = normalized
            .substringBefore('#')
            .substringBefore('?')

        val uri = runCatching { URI(withoutQueryOrFragment) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https") return null

        val host = uri.host?.lowercase() ?: return null
        if (host !in allowedParseHosts) return null

        val segments = (uri.path ?: "")
            .split('/')
            .filter { it.isNotBlank() }

        if (segments.size < 2) return null

        val owner = segments[0]
        val repo = segments[1].removeSuffix(".git")

        if (owner == ".." || repo == ".." || owner.contains("..") || repo.contains("..")) {
            return null
        }
        if (!ownerRegex.matches(owner) || !repoRegex.matches(repo)) {
            return null
        }

        return ParsedGitHubRepo(owner = owner, repo = repo)
    }

    fun encodeRepoPath(path: String): String {
        return path
            .trimStart('/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }
    }

    fun isSafeGitHubWebUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return scheme == "https" && host in allowedWebHosts
    }

    fun isSafeDownloadUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (scheme != "https") return false
        return allowedDownloadHostSuffixes.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }
}
