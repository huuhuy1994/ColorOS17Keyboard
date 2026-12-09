package com.example.coloros17ime.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Seamless In-Place App Updater:
 * - Installs APK updates directly over the existing installation WITHOUT uninstalling
 *   (preserving all settings, shortcuts, learned words, pinned clips, and wallpaper).
 * - Supports both 1-tap GitHub Releases auto-update AND 1-tap local .apk file installation.
 */
object InAppUpdateManager {

    data class ReleaseInfo(
        val tagName: String,
        val versionCodeHint: Int,
        val apkDownloadUrl: String,
        val apkName: String,
        val notes: String,
        val isNewer: Boolean
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    fun getCurrentVersionInfo(context: Context): Pair<String, Long> {
        return try {
            val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val verName = pi.versionName ?: "14.0.0"
            val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pi.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }
            verName to verCode
        } catch (_: Exception) {
            "14.0.0" to 14000L
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    /**
     * Checks GitHub Releases API (`owner/repo`) for a newer signed APK.
     */
    fun checkGitHubRelease(
        context: Context,
        repoSlug: String,
        onResult: (Result<ReleaseInfo>) -> Unit
    ) {
        val cleanedRepo = repoSlug.trim().removePrefix("https://github.com/").trim('/')
        if (!cleanedRepo.contains("/")) {
            onResult(Result.failure(IllegalArgumentException("Nhập đúng dạng: ten-github/ColorOS17Keyboard")))
            return
        }
        val (curName, curCode) = getCurrentVersionInfo(context)

        executor.execute {
            var conn: HttpURLConnection? = null
            try {
                val apiUrl = URL("https://api.github.com/repos/$cleanedRepo/releases/latest")
                conn = (apiUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 9000
                    readTimeout = 9000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "ColorOS17Keyboard-Updater")
                }
                val code = conn.responseCode
                if (code != 200) {
                    throw IllegalStateException("Chưa có bản Release trên GitHub (HTTP $code)")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "")
                val notes = json.optString("body", "")
                val assets = json.optJSONArray("assets")

                var apkUrl = ""
                var apkName = "update.apk"
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", "")
                            apkName = name
                            break
                        }
                    }
                }
                if (apkUrl.isEmpty()) {
                    throw IllegalStateException("Bản Release $tag chưa đính kèm file .apk")
                }

                val remoteCode = Regex("""versionCode\s*=\s*(\d+)""").find(notes)?.groupValues?.get(1)?.toIntOrNull()
                    ?: parseVersionCodeFromTag(tag)
                val cleanTag = tag.removePrefix("v").removePrefix("V")
                val isNewer = if (remoteCode > 0) {
                    remoteCode > curCode
                } else {
                    cleanTag.isNotEmpty() && cleanTag != curName
                }

                val info = ReleaseInfo(
                    tagName = tag.ifEmpty { "latest" },
                    versionCodeHint = remoteCode,
                    apkDownloadUrl = apkUrl,
                    apkName = apkName,
                    notes = notes,
                    isNewer = isNewer
                )
                mainHandler.post { onResult(Result.success(info)) }
            } catch (e: Exception) {
                mainHandler.post { onResult(Result.failure(e)) }
            } finally {
                conn?.disconnect()
            }
        }
    }

    fun downloadAndInstallApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Int) -> Unit,
        onFinished: (Result<File>) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            var conn: HttpURLConnection? = null
            try {
                val updatesDir = File(appCtx.cacheDir, "updates").apply { mkdirs() }
                val outFile = File(updatesDir, "ColorOS17Keyboard-update.apk")
                if (outFile.exists()) outFile.delete()

                conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 12000
                    readTimeout = 20000
                    setRequestProperty("User-Agent", "ColorOS17Keyboard-Updater")
                }
                val total = conn.contentLengthLong.coerceAtLeast(1L)
                var copied = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16384)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            copied += read
                            val pct = ((copied * 100L) / total).toInt().coerceIn(1, 99)
                            mainHandler.post { onProgress(pct) }
                        }
                    }
                }
                verifyApkPackageMatches(appCtx, outFile)
                mainHandler.post {
                    onProgress(100)
                    launchInPlaceInstaller(appCtx, outFile)
                    onFinished(Result.success(outFile))
                }
            } catch (e: Exception) {
                mainHandler.post { onFinished(Result.failure(e)) }
            } finally {
                conn?.disconnect()
            }
        }
    }

    /**
     * Installs an APK file selected locally from Downloads/Storage directly over the existing app.
     */
    fun installLocalApkUri(
        context: Context,
        uri: Uri,
        onFinished: (Result<File>) -> Unit
    ) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val updatesDir = File(appCtx.cacheDir, "updates").apply { mkdirs() }
                val outFile = File(updatesDir, "ColorOS17Keyboard-local-update.apk")
                if (outFile.exists()) outFile.delete()

                appCtx.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 16384)
                    }
                } ?: throw IllegalStateException("Không thể đọc file APK đã chọn")

                verifyApkPackageMatches(appCtx, outFile)
                mainHandler.post {
                    launchInPlaceInstaller(appCtx, outFile)
                    onFinished(Result.success(outFile))
                }
            } catch (e: Exception) {
                mainHandler.post { onFinished(Result.failure(e)) }
            }
        }
    }

    private fun verifyApkPackageMatches(context: Context, apkFile: File) {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        } ?: throw IllegalArgumentException("File không phải gói cài đặt Android (.apk) hợp lệ")

        if (pkgInfo.packageName != context.packageName) {
            throw IllegalArgumentException(
                "File APK khác mã gói (${pkgInfo.packageName}), không thể cập nhật đè lên ColorOS 17 Keyboard."
            )
        }
    }

    private fun launchInPlaceInstaller(context: Context, apkFile: File) {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
        }
        context.startActivity(intent)
    }

    internal fun parseVersionCodeFromTag(tag: String): Int {
        // e.g. "v14.0.12" -> 14012
        val nums = Regex("""\d+""").findAll(tag).mapNotNull { it.value.toIntOrNull() }.toList()
        return when {
            nums.size >= 3 -> nums[0] * 1000 + nums[1] * 100 + nums[2]
            nums.size == 2 -> nums[0] * 1000 + nums[1]
            else -> 0
        }
    }
}
