package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object GitHubUpdateChecker {
    private const val REPO_OWNER = "sumit-kaliraman-xddg"
    private const val REPO_NAME = "Milk-record"
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000

    suspend fun fetchLatestRelease(): Result<AppReleaseInfo?> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(LATEST_RELEASE_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MilkRecord-Android")
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                // No GitHub release published yet.
                return@withContext Result.success(null)
            }
            if (code !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("GitHub returned HTTP $code")
                )
            }

            val body = BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                reader.readText()
            }
            val json = JSONObject(body)
            val rawTag = json.optString("tag_name", "").trim()
            val versionName = normalizeVersionName(rawTag)
            if (versionName.isBlank()) {
                return@withContext Result.success(null)
            }

            val releaseNotes = json.optString("body", "").trim()
            val fallbackHtmlUrl = json.optString("html_url", "").trim()
            var apkDownloadUrl = ""

            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val downloadUrl = asset.optString("browser_download_url", "").trim()
                    if (name.endsWith(".apk", ignoreCase = true) && isSafeHttpsUrl(downloadUrl)) {
                        apkDownloadUrl = downloadUrl
                        break
                    }
                }
            }

            val finalUrl = apkDownloadUrl.ifBlank { fallbackHtmlUrl }
            if (!isSafeHttpsUrl(finalUrl)) {
                return@withContext Result.success(null)
            }

            val versionCode = computeVersionCode(versionName)
            Result.success(
                AppReleaseInfo(
                    latestVersionCode = versionCode,
                    latestVersionName = versionName,
                    downloadUrl = finalUrl,
                    releaseNotes = releaseNotes,
                    forceUpdate = false,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    internal fun normalizeVersionName(rawTag: String): String =
        rawTag.trim().removePrefix("v").removePrefix("V").trim()

    internal fun parseVersionParts(version: String): List<Int> {
        val cleaned = normalizeVersionName(version)
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isBlank()) return emptyList()
        return cleaned.split('.')
            .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }
    }

    internal fun isVersionNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remoteParts = parseVersionParts(remoteVersion)
        val currentParts = parseVersionParts(currentVersion)
        if (remoteParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    internal fun computeVersionCode(versionName: String): Long {
        val parts = parseVersionParts(versionName)
        val major = parts.getOrElse(0) { 0 }.toLong()
        val minor = parts.getOrElse(1) { 0 }.toLong()
        val patch = parts.getOrElse(2) { 0 }.toLong()
        return major * 10_000L + minor * 100L + patch
    }

    private fun isSafeHttpsUrl(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) && url.length > 8
}
