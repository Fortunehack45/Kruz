package com.kruz.app.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.kruz.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.SocketTimeoutException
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

    private const val TAG = "KruzAppUpdater"
    private const val PREFS_NAME = "kruz_direct_update"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val KEY_DISMISSED_VERSION = "dismissed_version_code"
    private const val KEY_PENDING_JSON = "pending_update_json"
    private const val KEY_PENDING_PATH = "pending_update_path"
    private const val KEY_AWAITING_PERMISSION = "awaiting_install_permission"
    private const val CHECK_INTERVAL_MS = 30L * 60L * 1000L
    private const val UPDATES_SUBDIR = "updates"
    private const val UNKNOWN_TOTAL_REPORT_STEP = 256L * 1024L
    private const val BACKEND_UPDATE_URL = "https://kruz-production.up.railway.app/v1/app/android-update"
    private const val GITHUB_DIRECT_MANIFEST_URL = "https://github.com/Fortunehack45/Kruz/releases/latest/download/kruz-direct-update.json"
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
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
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

    private fun isAllowedHost(rawHost: String?): Boolean {
        val host = rawHost?.lowercase(Locale.US).orEmpty()
        return host in ALLOWED_HOSTS || host.endsWith(".githubusercontent.com")
    }

    private fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return false
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        return isAllowedHost(uri.host)
    }

    private fun verifyApkPackageName(context: Context, file: File): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        val archivePkg = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, 0)
            }
            info?.packageName
        }.onFailure { err ->
            Log.w(TAG, "getPackageArchiveInfo failed for ${file.name}", err)
        }.getOrNull()
        return archivePkg == context.packageName
    }

    private fun computeFileSha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    private fun savePendingUpdate(
        context: Context,
        info: KruzAppUpdateInfo,
        filePath: String,
        awaitingPermission: Boolean,
    ) {
        val json = JSONObject()
            .put("versionCode", info.versionCode)
            .put("versionName", info.versionName)
            .put("downloadUrl", info.downloadUrl)
            .put("sha256", info.sha256 ?: JSONObject.NULL)
            .put("releaseNotes", info.releaseNotes)
            .put("mandatory", info.mandatory)
            .put("minVersionCode", info.minVersionCode)
            .toString()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_JSON, json)
            .putString(KEY_PENDING_PATH, filePath)
            .putBoolean(KEY_AWAITING_PERMISSION, awaitingPermission)
            .apply()
    }

    fun getPendingDownloadedUpdate(context: Context): KruzPendingUpdate? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_PENDING_JSON, null)?.takeIf { it.isNotBlank() } ?: return null
        val path = prefs.getString(KEY_PENDING_PATH, null)?.takeIf { it.isNotBlank() } ?: return null
        val awaiting = prefs.getBoolean(KEY_AWAITING_PERMISSION, false)
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: run {
            clearPendingUpdate(context)
            return null
        }
        val vCode = obj.optInt("versionCode", 0)
        val dlUrl = obj.optString("downloadUrl", "").trim()
        if (vCode <= 0 || !isAllowedDownloadUrl(dlUrl)) {
            clearPendingUpdate(context)
            return null
        }
        if (vCode <= currentVersionCode) {
            clearCachedUpdates(context)
            clearPendingUpdate(context)
            return null
        }
        val file = File(path)
        if (!file.exists() || !verifyApkPackageName(context, file)) {
            clearPendingUpdate(context)
            return null
        }
        val info = KruzAppUpdateInfo(
            versionCode = vCode,
            versionName = obj.optString("versionName", "1.0.${(vCode - 100).coerceAtLeast(1)}").trim(),
            downloadUrl = dlUrl,
            sha256 = obj.optString("sha256", "").trim().takeIf { it.isNotEmpty() && !it.equals("null", true) },
            releaseNotes = obj.optString("releaseNotes", "").trim(),
            mandatory = obj.optBoolean("mandatory", false),
            minVersionCode = obj.optInt("minVersionCode", 0),
        )
        return KruzPendingUpdate(info = info, filePath = file.absolutePath, awaitingInstallPermission = awaiting)
    }

    fun setAwaitingInstallPermission(context: Context, awaiting: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AWAITING_PERMISSION, awaiting)
            .apply()
    }

    fun clearPendingUpdate(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_JSON)
            .remove(KEY_PENDING_PATH)
            .remove(KEY_AWAITING_PERMISSION)
            .apply()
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

            val result = fetchFromBackend()
                ?: fetchUpdateManifestJson(GITHUB_DIRECT_MANIFEST_URL)
                ?: fetchFromGitHubLatest()

            if (result == null) {
                return@withContext if (force) {
                    KruzUpdateState.Error(null, "Couldn't check for updates right now. Please check your connection.")
                } else {
                    KruzUpdateState.Idle
                }
            }

            // Only throttle subsequent automatic checks after a successful lookup
            prefs.edit().putLong(KEY_LAST_CHECK_MS, now).apply()

            if (result.versionCode <= currentVersionCode) {
                clearCachedUpdates(context)
                clearPendingUpdate(context)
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
            if (!resp.isSuccessful) {
                Log.w(TAG, "Backend update check HTTP ${resp.code}")
                return@runCatching null
            }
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
    }.onFailure { Log.w(TAG, "Backend update check failed", it) }.getOrNull()

    private fun fetchFromGitHubLatest(): KruzAppUpdateInfo? = runCatching {
        val req = Request.Builder()
            .url(GITHUB_LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .get()
            .build()
        checkClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                Log.w(TAG, "GitHub API update check HTTP ${resp.code}")
                return@runCatching null
            }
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
    }.onFailure { Log.w(TAG, "GitHub API update check failed", it) }.getOrNull()

    private fun fetchUpdateManifestJson(url: String): KruzAppUpdateInfo? = runCatching {
        val req = Request.Builder().url(url).header("Accept", "application/json").get().build()
        checkClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                Log.w(TAG, "Direct manifest check HTTP ${resp.code}")
                return@runCatching null
            }
            val finalHost = resp.request.url.host
            if (!isAllowedHost(finalHost)) {
                Log.w(TAG, "Direct manifest redirected to disallowed host: $finalHost")
                return@runCatching null
            }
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
    }.onFailure { Log.w(TAG, "Direct manifest check failed", it) }.getOrNull()

    suspend fun downloadUpdate(
        context: Context,
        info: KruzAppUpdateInfo,
        onProgress: (Float) -> Unit,
        onBytesProgress: ((Float, Long, Long) -> Unit)? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isAllowedDownloadUrl(info.downloadUrl)) {
            return@withContext Result.failure(IllegalArgumentException("This update link isn't trusted."))
        }
        val updatesDir = File(context.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
        val targetFile = File(updatesDir, "kruz-update-${info.versionCode}.apk")
        val partFile = File(updatesDir, "kruz-update-${info.versionCode}.apk.part")
        val expectedSha = info.sha256?.trim()?.lowercase(Locale.US).orEmpty()

        // Reuse valid cached APK if already downloaded & verified
        if (targetFile.exists() && targetFile.length() > 0L) {
            val shaOk = expectedSha.isEmpty() || computeFileSha256(targetFile) == expectedSha
            if (shaOk && verifyApkPackageName(context, targetFile)) {
                savePendingUpdate(context, info, targetFile.absolutePath, awaitingPermission = false)
                val sz = targetFile.length()
                withContext(Dispatchers.Main.immediate) {
                    onProgress(1f)
                    onBytesProgress?.invoke(1f, sz, sz)
                }
                return@withContext Result.success(targetFile.absolutePath)
            }
        }

        // Remove older APKs and stale partial files
        updatesDir.listFiles()?.forEach { runCatching { it.delete() } }

        try {
            val req = Request.Builder()
                .url(info.downloadUrl)
                .header("Accept-Encoding", "identity")
                .get()
                .build()
            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Update download HTTP ${resp.code} for ${info.downloadUrl}")
                    return@withContext Result.failure(
                        IllegalStateException("Download failed (HTTP ${resp.code}). Please try again."),
                    )
                }
                val finalHost = resp.request.url.host
                if (!isAllowedHost(finalHost)) {
                    Log.w(TAG, "Update download redirected to disallowed host: $finalHost")
                    return@withContext Result.failure(SecurityException("This update link isn't trusted."))
                }
                val body = resp.body
                    ?: return@withContext Result.failure(IllegalStateException("Update file was empty. Please try again."))
                val totalBytes = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReportPct = -1
                var lastUnknownReportBytes = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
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
                                    val frac = pct / 100f
                                    withContext(Dispatchers.Main.immediate) {
                                        onProgress(frac)
                                        onBytesProgress?.invoke(frac, downloaded, totalBytes)
                                    }
                                }
                            } else if (downloaded - lastUnknownReportBytes >= UNKNOWN_TOTAL_REPORT_STEP) {
                                lastUnknownReportBytes = downloaded
                                val dlSnap = downloaded
                                withContext(Dispatchers.Main.immediate) {
                                    onBytesProgress?.invoke(-1f, dlSnap, -1L)
                                }
                            }
                        }
                        output.flush()
                    }
                }

                if (expectedSha.isNotEmpty()) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != expectedSha) {
                        Log.w(TAG, "SHA-256 mismatch: expected=$expectedSha actual=$actualSha")
                        runCatching { partFile.delete() }
                        return@withContext Result.failure(
                            SecurityException("Update checksum didn't match. Please try again."),
                        )
                    }
                }

                if (!verifyApkPackageName(context, partFile)) {
                    runCatching { partFile.delete() }
                    return@withContext Result.failure(
                        SecurityException("Downloaded file isn't a valid Kruz update package."),
                    )
                }

                if (targetFile.exists()) runCatching { targetFile.delete() }
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    runCatching { partFile.delete() }
                }

                savePendingUpdate(context, info, targetFile.absolutePath, awaitingPermission = false)
                val finalSize = targetFile.length()
                withContext(Dispatchers.Main.immediate) {
                    onProgress(1f)
                    onBytesProgress?.invoke(1f, finalSize, finalSize)
                }
                Result.success(targetFile.absolutePath)
            }
        } catch (err: SocketTimeoutException) {
            Log.w(TAG, "Update download timed out", err)
            runCatching { partFile.delete() }
            Result.failure(IllegalStateException("Download timed out. Please check your connection and try again."))
        } catch (err: Throwable) {
            Log.w(TAG, "Update download failed", err)
            runCatching { partFile.delete() }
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
        setAwaitingInstallPermission(context, true)
        val launched = runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { Log.w(TAG, "ACTION_MANAGE_UNKNOWN_APP_SOURCES failed", it) }.isSuccess

        if (!launched) {
            runCatching {
                val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }.onFailure { Log.w(TAG, "ACTION_APPLICATION_DETAILS_SETTINGS fallback failed", it) }
        }
    }

    fun launchInstaller(context: Context, filePath: String): Boolean {
        val apkFile = File(filePath)
        if (!apkFile.exists()) return false
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        }.onFailure { Log.w(TAG, "FileProvider.getUriForFile failed", it) }.getOrNull() ?: return false

        val primary = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_RETURN_RESULT, false)
        }
        val primaryOk = runCatching {
            context.startActivity(primary)
        }.onFailure { err ->
            if (err !is ActivityNotFoundException) Log.w(TAG, "Primary installer intent failed", err)
        }.isSuccess
        if (primaryOk) return true

        @Suppress("DEPRECATION")
        val fallback = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            data = uri
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
        }
        return runCatching {
            context.startActivity(fallback)
        }.onFailure { Log.w(TAG, "Fallback ACTION_INSTALL_PACKAGE intent failed", it) }.isSuccess
    }

    fun openDownloadInBrowser(context: Context, url: String): Boolean {
        if (!isAllowedDownloadUrl(url)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { Log.w(TAG, "openDownloadInBrowser failed", it) }.isSuccess
    }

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
