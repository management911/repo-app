package com.example.data.remote

import com.example.domain.GitHubUrlParser
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object GitHubNetworkClient {

    private const val GITHUB_API_BASE_URL = "https://api.github.com/"
    private const val MAX_RAW_BYTES = 24_000

    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val rawClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun createApiService(tokenProvider: () -> String?): GitHubApiService {
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val requestBuilder = original.newBuilder()
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", "Repo2APK-Android/1.0")

                val token = tokenProvider()?.trim()
                if (!token.isNullOrEmpty()) {
                    requestBuilder.header("Authorization", "Bearer $token")
                }

                chain.proceed(requestBuilder.build())
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(GITHUB_API_BASE_URL)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GitHubApiService::class.java)
    }

    suspend fun fetchPublicRawFile(
        owner: String,
        repo: String,
        branch: String,
        path: String
    ): String? = withContext(Dispatchers.IO) {
        val encodedBranch = GitHubUrlParser.encodeRepoPath(branch)
        val encodedPath = GitHubUrlParser.encodeRepoPath(path)
        if (encodedBranch.isBlank() || encodedPath.isBlank()) return@withContext null

        val url = "https://raw.githubusercontent.com/$owner/$repo/$encodedBranch/$encodedPath"
        if (!GitHubUrlParser.isSafeDownloadUrl(url)) return@withContext null

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Repo2APK-Android/1.0")
            .get()
            .build()

        runCatching {
            rawClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val stream = body.byteStream()
                val buffer = ByteArray(MAX_RAW_BYTES)
                var totalRead = 0
                while (totalRead < MAX_RAW_BYTES) {
                    val read = stream.read(buffer, totalRead, MAX_RAW_BYTES - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                if (totalRead <= 0) return@use null
                // Skip files containing NUL bytes (binary content)
                for (i in 0 until totalRead.coerceAtMost(512)) {
                    if (buffer[i] == 0.toByte()) return@use null
                }
                String(buffer, 0, totalRead, Charsets.UTF_8)
            }
        }.getOrNull()
    }
}
