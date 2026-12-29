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
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.IOException
import java.security.MessageDigest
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
 * Fixed, public release channels; no login, user metadata, external music routes,
 * browser hand-off or unverified arbitrary URLs are involved.
 */
class UpdateChecker(context: Context) {
    private val app = context.applicationContext
    private val channel = YinReleaseChannel(BuildConfig.VERSION_NAME)

    /** Keep blocking HTTP off the UI thread, and cancel the live Call immediately on coroutine cancellation. */
    private suspend fun <T> transport(operation: (YinReleaseChannel.Token) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val token = YinReleaseChannel.Token()
            continuation.invokeOnCancellation { token.cancel() }
            Dispatchers.IO.dispatch(continuation.context, Runnable {
                try {
                    token.check()
                    val value = operation(token)
                    token.check()
                    continuation.resumeWith(Result.success(value))
                } catch (e: Exception) {
                    continuation.resumeWith(Result.failure(
                        if (e is IOException) YinUpdateException(e.message ?: "更新连接失败，请重试") else e
                    ))
                }
            })
        }

    companion object {
        const val REPO = YinReleaseAssetPolicy.REPO
        val enabled: Boolean get() = BuildConfig.APPLICATION_ID == YinReleaseAssetPolicy.APPLICATION_ID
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

    suspend fun check(status: (String) -> Unit = {}): AppUpdate? = withContext(Dispatchers.IO) {
        requireProduction()
        val current = installed().longVersionCode
        val release = transport { token -> channel.check(Build.SUPPORTED_ABIS.toList(), current, token, status) }
        release?.let { AppUpdate(it.asset, it.notes) }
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
        if (!file.isFile || !YinReleaseAssetPolicy.bytesMatch(update.asset, file.length(), digest(file)))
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

    /** Same signed version may switch to Gitee; the partial file never becomes an installable cache. */
    suspend fun download(update: AppUpdate, progress: (Int) -> Unit, status: (String) -> Unit): File = withContext(Dispatchers.IO) {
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
        // A killed process can leave an orphaned partial; verified cache entries have a different name.
        target.parentFile?.listFiles()?.filter { it.isFile && it.name.startsWith("pending-") && it.name.endsWith(".apk") }
            ?.forEach { it.delete() }
        val temporary = File.createTempFile("pending-", ".apk", target.parentFile)
        try {
            val source = transport { token -> channel.download(update.asset, temporary, token, progress, status) }
            currentCoroutineContext().ensureActive()
            status("${source.display} 下载完成，正在验证原签名及安装包")
            verify(temporary, update)
            currentCoroutineContext().ensureActive()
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
