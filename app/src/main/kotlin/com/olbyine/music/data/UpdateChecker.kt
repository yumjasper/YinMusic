package com.olbyine.music.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.olbyine.music.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/** Only the official YinMusic production application may use this updater. */
data class AppUpdate(
    val asset: YinReleaseAssetPolicy.Asset,
    val notes: String,
) {
    val version: String get() = asset.version
    val versionCode: Long get() = asset.code
    val size: Long get() = asset.size
}

class YinUpdateException(message: String) : IOException(message)

/**
 * Fixed, public release channel; no login, user metadata, external music routes,
 * browser hand-off or unverified arbitrary URLs are involved.
 */
class UpdateChecker(context: Context) {
    private val app = context.applicationContext
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .build()

    companion object {
        const val REPO = YinReleaseAssetPolicy.REPO
        val enabled: Boolean get() = BuildConfig.APPLICATION_ID == YinReleaseAssetPolicy.APPLICATION_ID
        private const val RELEASE_API = "https://api.github.com/repos/yumjasper/YinMusic/releases/latest"
        private const val MAX_METADATA_BYTES = 1024 * 1024
        private const val APK_MIME = "application/vnd.android.package-archive"
    }

    private fun requireProduction() {
        if (!enabled || app.packageName != YinReleaseAssetPolicy.APPLICATION_ID)
            throw YinUpdateException("此审核版本不接收正式发布渠道更新")
    }

    @Suppress("DEPRECATION")
    private fun installed(): PackageInfo = app.packageManager.getPackageInfo(
        app.packageName, PackageManager.GET_SIGNING_CERTIFICATES,
    )

    suspend fun check(): AppUpdate? = withContext(Dispatchers.IO) {
        requireProduction()
        val request = Request.Builder()
            .url(RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "YinMusic/${BuildConfig.VERSION_NAME}")
            .build()
        val json = client.newCall(request).execute().use { response ->
            if (response.code == 404) throw YinUpdateException("尚无公开的 YinMusic 稳定版本")
            if (!response.isSuccessful) throw YinUpdateException("无法检查更新（HTTP ${response.code}）")
            val body = response.body ?: throw YinUpdateException("发布渠道响应为空")
            val bytes = ByteArrayOutputStream()
            body.byteStream().use { stream ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = stream.read(buffer)
                    if (count == -1) break
                    total += count
                    if (total > MAX_METADATA_BYTES) throw YinUpdateException("发布信息超出允许大小")
                    bytes.write(buffer, 0, count)
                }
            }
            JSONObject(bytes.toString(Charsets.UTF_8.name()))
        }
        if (json.optBoolean("draft", true) || json.optBoolean("prerelease", true))
            throw YinUpdateException("发布渠道未提供稳定版本")
        val tag = json.optString("tag_name")
        if (!YinReleaseAssetPolicy.stableTag(tag))
            throw YinUpdateException("发布版本号格式不正确")
        val items = json.optJSONArray("assets") ?: throw YinUpdateException("发布包缺少附件信息")
        val candidates = ArrayList<YinReleaseAssetPolicy.Asset>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (item.optString("state") != "uploaded") continue
            val asset = YinReleaseAssetPolicy.parse(
                tag, item.optString("name"), item.optString("browser_download_url"),
                item.optString("digest"), item.optLong("size", -1),
            ) ?: continue
            candidates.add(asset)
        }
        val asset = YinReleaseAssetPolicy.choose(candidates, Build.SUPPORTED_ABIS.toList())
            ?: throw YinUpdateException("最新发布没有适配本机且具 SHA-256 校验值的正式安装包")
        if (!YinReleaseAssetPolicy.newer(asset, installed().longVersionCode)) return@withContext null
        AppUpdate(asset, json.optString("body").take(6000))
    }

    private fun cacheFile(update: AppUpdate): File = File(
        File(app.cacheDir, "yin-release-updates").apply {
            if (!isDirectory && !mkdirs()) throw YinUpdateException("无法建立更新缓存")
        },
        "${update.asset.sha256}-${update.asset.name}",
    )

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }

    private suspend fun digest(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = stream.read(buffer)
                if (count == -1) break
                md.update(buffer, 0, count)
            }
        }
        return hex(md.digest())
    }

    private fun signers(info: PackageInfo): List<String> =
        info.signingInfo?.apkContentsSigners?.map { signature ->
            hex(MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()))
        }.orEmpty()

    @Suppress("DEPRECATION")
    private suspend fun verify(file: File, update: AppUpdate) {
        requireProduction()
        if (!file.isFile || file.length() != update.asset.size || !YinReleaseAssetPolicy.bytesMatch(update.asset, file.length(), digest(file)))
            throw YinUpdateException("安装包 SHA-256 或文件大小校验失败")
        val existing = installed()
        val archive = app.packageManager.getPackageArchiveInfo(
            file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES,
        ) ?: throw YinUpdateException("无法验证 APK 签名或读取安装包")
        val abis = ZipFile(file).use { zip ->
            val result = mutableSetOf<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                currentCoroutineContext().ensureActive()
                val name = entries.nextElement().name
                if (name.startsWith("lib/") && name.endsWith(".so")) {
                    val segments = name.split("/")
                    if (segments.size != 3) throw YinUpdateException("APK 原生库路径异常")
                    result.add(segments[1])
                }
            }
            result
        }
        if (!Build.SUPPORTED_ABIS.contains(update.asset.abi) ||
            !YinReleaseAssetPolicy.archiveIdentity(
                update.asset, archive.packageName, archive.longVersionCode, archive.versionName,
                existing.longVersionCode, signers(existing), signers(archive), abis,
            )) {
            throw YinUpdateException("APK 包名、版本、签名或 ABI 与当前正式应用不匹配")
        }
    }

    /** Fetch only pinned GitHub release URL, and explicitly validate every download redirect. */
    suspend fun download(update: AppUpdate, progress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        requireProduction()
        if (!YinReleaseAssetPolicy.newer(update.asset, installed().longVersionCode))
            throw YinUpdateException("不会安装当前或更早版本")
        val target = cacheFile(update)
        if (target.exists()) {
            try {
                verify(target, update)
                progress(100)
                return@withContext target
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (_: Exception) { if (!target.delete()) throw YinUpdateException("无法清理损坏的更新缓存") }
        }
        val temporary = File.createTempFile("pending-", ".apk", target.parentFile)
        try {
            var url = update.asset.url.toHttpUrl()
            var redirects = 0
            val md = MessageDigest.getInstance("SHA-256")
            var done = false
            while (!done) {
                currentCoroutineContext().ensureActive()
                if (!YinReleaseAssetPolicy.downloadHost(url.scheme, url.host, url.port, url.username, url.password) ||
                    url.host == "github.com" && url.toString() != update.asset.url)
                    throw YinUpdateException("下载地址不属于受信任的 GitHub 发布渠道")
                val request = Request.Builder().url(url)
                    .header("User-Agent", "YinMusic/${BuildConfig.VERSION_NAME}")
                    .header("Accept-Encoding", "identity")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.code in listOf(301, 302, 303, 307, 308)) {
                        if (++redirects > 5) throw YinUpdateException("下载重定向过多")
                        val location = response.header("Location") ?: throw YinUpdateException("下载地址无效")
                        url = url.resolve(location) ?: throw YinUpdateException("下载地址无效")
                    } else {
                        if (!response.isSuccessful) throw YinUpdateException("下载失败（HTTP ${response.code}）")
                        val body = response.body ?: throw YinUpdateException("安装包内容为空")
                        val declared = body.contentLength()
                        if (declared >= 0 && declared != update.asset.size) throw YinUpdateException("安装包文件大小校验失败")
                        var count = 0L
                        var last = -1
                        body.byteStream().use { input ->
                            temporary.outputStream().buffered().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    count += read
                                    if (count > update.asset.size) throw YinUpdateException("安装包超过声明大小")
                                    md.update(buffer, 0, read)
                                    output.write(buffer, 0, read)
                                    val percent = ((count * 100) / update.asset.size).toInt().coerceAtMost(99)
                                    if (percent != last) {
                                        progress(percent)
                                        last = percent
                                    }
                                }
                            }
                        }
                        if (!YinReleaseAssetPolicy.bytesMatch(update.asset, count, hex(md.digest())))
                            throw YinUpdateException("安装包 SHA-256 或文件大小校验失败")
                        done = true
                    }
                }
            }
            verify(temporary, update)
            if (!temporary.renameTo(target)) throw YinUpdateException("无法保存已验证的安装包")
            progress(100)
            target
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    fun canInstall(): Boolean = enabled && app.packageManager.canRequestPackageInstalls()

    /** The user, not the app, chooses whether to grant unknown-app installation access. */
    fun requestInstallAccess() {
        requireProduction()
        app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Revalidate the actual cached bytes before handing a read-only URI to Android's confirmation UI. */
    suspend fun installIntent(update: AppUpdate): Intent = withContext(Dispatchers.IO) {
        requireProduction()
        if (!canInstall()) throw YinUpdateException("请先允许 YinMusic 安装应用，再手动重试")
        val target = cacheFile(update)
        verify(target, update)
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.yinupdates", target)
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .apply { clipData = ClipData.newRawUri("YinMusic update", uri) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
