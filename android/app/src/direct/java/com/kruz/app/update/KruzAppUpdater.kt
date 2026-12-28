package com.kruz.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.kruz.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Direct APK distribution build self-updater.
 * Compiled exclusively into the `direct` flavor (excluded completely from `play` builds).
 */
object KruzAppUpdater {
    const val isSupported: Boolean = true
    const val distributionLabel: String = "Direct APK"
    val currentVersionName: String get() = BuildConfig.VERSION_NAME
    val currentVersionCode: Int get() = BuildConfig.VERSION_CODE

    private const val PREFS_NAME = "kruz_direct_update"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val KEY_DISMISSED_VERSION = "dismissed_version_code"
    private const val CHECK_INTERVAL_MS = 30L * 60L * 1000L
    private const val UPDATES_SUBDIR = "updates"
    private const val BACKEND_UPDATE_URL = "https://kruz-production.up.railway.app/v1/app/android-update"
    private const val GITHUB_LATEST_URL = "https://api.github.com/repos/Fortunehack45/Kruz/releases/latest"

    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "kruz-production.up.railway.app",
        "app.kruzsocial.xyz",
        "zdtajtdueppkadhjqvgb.supabase.co",
    )

    private val checkClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun isRobolectric(): Boolean = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    fun isInstalledFromPlayStore(context: Context): Boolean = runCatching {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
        installer == "com.android.vending"
    }.getOrDefault(false)

    private fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return false
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        return host in ALLOWED_HOSTS
    }

    suspend fun checkForUpdate(context: Context, force: Boolean = false): KruzUpdateState =
        withContext(Dispatchers.IO) {
            if (isRobolectric() || isInstalledFromPlayStore(context)) {
                return@withContext KruzUpdateState.Idle
            }

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if (!force) {
                val lastCheck = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
                if (now - lastCheck < CHECK_INTERVAL_MS) {
                    return@withContext KruzUpdateState.Idle
                }
            }

            val result = fetchFromBackend() ?: fetchFromGitHubLatest()
            prefs.edit().putLong(KEY_LAST_CHECK_MS, now).apply()

            if (result == null) {
                return@withContext if (force) {
                    KruzUpdateState.Error(null, "Couldn't check for updates right now.")
                } else {
                    KruzUpdateState.Idle
                }
            }

            if (result.versionCode <= currentVersionCode) {
                return@withContext if (force) KruzUpdateState.UpToDate else KruzUpdateState.Idle
            }

            val dismissed = prefs.getInt(KEY_DISMISSED_VERSION, 0)
            if (!force && !result.mandatory && dismissed == result.versionCode) {
                return@withContext KruzUpdateState.Idle
            }

            KruzUpdateState.Available(result)
        }

    private fun fetchFromBackend(): KruzAppUpdateInfo? = runCatching {
        val url = "$BACKEND_UPDATE_URL?channel=direct&buildType=${BuildConfig.BUILD_TYPE}&currentVersionCode=$currentVersionCode"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        checkClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val bodyStr = resp.body?.string().orEmpty()
            if (bodyStr.isBlank()) return@runCatching null
            val obj = JSONObject(bodyStr)
            if (!obj.optBoolean("ok", false)) return@runCatching null
            val dlUrl = obj.optString("downloadUrl", "").trim()
            val vCode = obj.optInt("versionCode", 0)
            if (vCode <= 0 || !isAllowedDownloadUrl(dlUrl)) return@runCatching null
            val minCode = obj.optInt("minVersionCode", 0)
            val mandatory = obj.optBoolean("mandatory", false) || (minCode > 0 && currentVersionCode < minCode)
            KruzAppUpdateInfo(
                versionCode = vCode,
                versionName = obj.optString("versionName", "1.0.${(vCode - 100).coerceAtLeast(1)}").trim(),
                downloadUrl = dlUrl,
                sha256 = obj.optString("sha256", "").trim().takeIf { it.isNotEmpty() && !it.equals("null", true) },
                releaseNotes = obj.optString("releaseNotes", "").trim(),
                mandatory = mandatory,
                minVersionCode = minCode,
            )
        }
    }.getOrNull()

    private fun fetchFromGitHubLatest(): KruzAppUpdateInfo? = runCatching {
        val req = Request.Builder()
            .url(GITHUB_LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .get()
            .build()
        checkClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val bodyStr = resp.body?.string().orEmpty()
            if (bodyStr.isBlank()) return@runCatching null
            val rel = JSONObject(bodyStr)
            val assets = rel.optJSONArray("assets") ?: return@runCatching null

            // Prefer attached kruz-direct-update.json manifest
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").equals("kruz-direct-update.json", ignoreCase = true)) {
                    val mUrl = a.optString("browser_download_url", "").trim()
                    if (isAllowedDownloadUrl(mUrl)) {
                        val manifest = fetchUpdateManifestJson(mUrl)
                        if (manifest != null) return@runCatching manifest
                    }
                }
            }

            // Fallback: pick .apk asset and derive build number
            var apkName = ""
            var apkUrl = ""
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                val url = a.optString("browser_download_url", "").trim()
                if (name.lowercase(Locale.US).endsWith(".apk") && isAllowedDownloadUrl(url)) {
                    if (apkUrl.isEmpty() || name.contains("direct", ignoreCase = true)) {
                        apkName = name
                        apkUrl = url
                    }
                }
            }
            if (apkUrl.isEmpty()) return@runCatching null
            val tag = rel.optString("tag_name", "")
            val num = Regex("""(?:direct-release-|debug-build-|b)(\d+)""", RegexOption.IGNORE_CASE)
                .find("$apkName $tag")
                ?.groupValues
                ?.getOrNull(1)
                ?.toIntOrNull()
                ?: Regex("""(\d+)""").find(tag)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: return@runCatching null

            KruzAppUpdateInfo(
                versionCode = 100 + num,
                versionName = "1.0.$num",
                downloadUrl = apkUrl,
                sha256 = null,
                releaseNotes = rel.optString("body", "").trim().take(600),
                mandatory = false,
                minVersionCode = 0,
            )
        }
    }.getOrNull()

    private fun fetchUpdateManifestJson(url: String): KruzAppUpdateInfo? = runCatching {
        val req = Request.Builder().url(url).header("Accept", "application/json").get().build()
        checkClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val obj = JSONObject(resp.body?.string().orEmpty())
            val dlUrl = obj.optString("downloadUrl", "").trim()
            val vCode = obj.optInt("versionCode", 0)
            if (vCode <= 0 || !isAllowedDownloadUrl(dlUrl)) return@runCatching null
            val minCode = obj.optInt("minVersionCode", 0)
            val mandatory = obj.optBoolean("mandatory", false) || (minCode > 0 && currentVersionCode < minCode)
            KruzAppUpdateInfo(
                versionCode = vCode,
                versionName = obj.optString("versionName", "1.0.${(vCode - 100).coerceAtLeast(1)}").trim(),
                downloadUrl = dlUrl,
                sha256 = obj.optString("sha256", "").trim().takeIf { it.isNotEmpty() && !it.equals("null", true) },
                releaseNotes = obj.optString("releaseNotes", "").trim(),
                mandatory = mandatory,
                minVersionCode = minCode,
            )
        }
    }.getOrNull()

    suspend fun downloadUpdate(
        context: Context,
        info: KruzAppUpdateInfo,
        onProgress: (Float) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isAllowedDownloadUrl(info.downloadUrl)) {
            return@withContext Result.failure(IllegalArgumentException("This update link isn't trusted."))
        }
        val updatesDir = File(context.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
        val targetFile = File(updatesDir, "kruz-update-${info.versionCode}.apk")

        try {
            val req = Request.Builder().url(info.downloadUrl).get().build()
            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Couldn't download the update. Please try again."))
                }
                val finalHost = resp.request.url.host.lowercase(Locale.US)
                if (finalHost !in ALLOWED_HOSTS) {
                    return@withContext Result.failure(SecurityException("This update link isn't trusted."))
                }
                val body = resp.body
                    ?: return@withContext Result.failure(IllegalStateException("Update file was empty. Please try again."))
                val totalBytes = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReportPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportPct) {
                                    lastReportPct = pct
                                    onProgress(pct / 100f)
                                }
                            }
                        }
                        output.flush()
                    }
                }

                val expectedSha = info.sha256?.trim()?.lowercase(Locale.US).orEmpty()
                if (expectedSha.isNotEmpty()) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != expectedSha) {
                        runCatching { targetFile.delete() }
                        return@withContext Result.failure(
                            SecurityException("Could not verify update file. Please try again."),
                        )
                    }
                }

                val archivePkg = runCatching {
                    context.packageManager.getPackageArchiveInfo(targetFile.absolutePath, 0)?.packageName
                }.getOrNull()
                if (archivePkg != context.packageName) {
                    runCatching { targetFile.delete() }
                    return@withContext Result.failure(
                        SecurityException("Could not verify update file. Please try again."),
                    )
                }

                onProgress(1f)
                Result.success(targetFile.absolutePath)
            }
        } catch (_: Throwable) {
            runCatching { targetFile.delete() }
            Result.failure(IllegalStateException("Couldn't download the update. Please check your connection and try again."))
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchInstaller(context: Context, filePath: String): Boolean = runCatching {
        val apkFile = File(filePath)
        if (!apkFile.exists()) return@runCatching false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    fun dismissVersion(context: Context, versionCode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_DISMISSED_VERSION, versionCode)
            .apply()
    }

    fun clearCachedUpdates(context: Context) {
        val updatesDir = File(context.cacheDir, UPDATES_SUBDIR)
        if (updatesDir.exists()) {
            updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }
}
