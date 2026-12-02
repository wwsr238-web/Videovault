package com.example.data.transfer

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class ImportedVideoResult(
    val videoId: String,
    val title: String,
    val originalFileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val checksumSha256: String,
    val localFile: File,
    val localThumbnailPath: String?,
    val thumbnailDataUri: String?
)

class VideoFileManager(private val context: Context) {
    private val appContext = context.applicationContext

    private fun userVideosDir(userId: String): File {
        val safeUid = sanitizeSegment(userId)
        return File(appContext.filesDir, "vault_videos/$safeUid").apply { mkdirs() }
    }

    private fun userThumbsDir(userId: String): File {
        val safeUid = sanitizeSegment(userId)
        return File(appContext.filesDir, "vault_thumbs/$safeUid").apply { mkdirs() }
    }

    fun getSafeVideoFile(userId: String, videoId: String, extension: String): File {
        val baseDir = userVideosDir(userId)
        val safeId = sanitizeSegment(videoId)
        val safeExt = extension.filter { it.isLetterOrDigit() }.lowercase().ifBlank { "mp4" }.take(10)
        val candidate = File(baseDir, "$safeId.$safeExt")
        require(candidate.canonicalPath.startsWith(baseDir.canonicalPath + File.separator)) {
            "Unsafe video file path"
        }
        return candidate
    }

    fun getSafePartFile(targetFile: File): File {
        val parent = targetFile.parentFile ?: appContext.filesDir
        val part = File(parent, "${targetFile.name}.part")
        require(part.canonicalPath.startsWith(parent.canonicalPath + File.separator)) {
            "Unsafe partial file path"
        }
        return part
    }

    fun getAvailableDeviceBytes(): Long {
        return try {
            val stat = StatFs(appContext.filesDir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    suspend fun importFromUri(
        sourceUri: Uri,
        userId: String,
        videoId: String,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit
    ): ImportedVideoResult = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        var originalName = "vault_video_${System.currentTimeMillis()}.mp4"
        var reportedSize = -1L

        resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { originalName = it }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }

        val mimeType = resolver.getType(sourceUri)?.takeIf { it.startsWith("video/") }
            ?: guessMimeType(originalName)
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            ?: originalName.substringAfterLast('.', "mp4").lowercase().ifBlank { "mp4" }

        val targetFile = getSafeVideoFile(userId, videoId, ext)
        val partFile = getSafePartFile(targetFile)
        val digest = MessageDigest.getInstance("SHA-256")
        var copied = 0L

        resolver.openInputStream(sourceUri)?.use { input ->
            FileOutputStream(partFile).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    copied += read
                    onProgress(copied, reportedSize.coerceAtLeast(copied))
                }
                output.fd.sync()
            }
        } ?: throw IllegalStateException("Unable to read selected video stream.")

        if (targetFile.exists()) targetFile.delete()
        check(partFile.renameTo(targetFile)) { "Failed to finalize vault video file." }

        val checksum = digest.digest().joinToString("") { "%02x".format(it) }
        val (durationMs, localThumbPath, thumbDataUri) = extractMetadataAndThumbnail(
            targetFile,
            userId,
            videoId
        )

        val cleanTitle = originalName.substringBeforeLast('.').ifBlank { "Vault Video" }.take(120)
        ImportedVideoResult(
            videoId = videoId,
            title = cleanTitle,
            originalFileName = originalName.take(180),
            mimeType = mimeType.take(80),
            sizeBytes = targetFile.length(),
            durationMs = durationMs,
            checksumSha256 = checksum,
            localFile = targetFile,
            localThumbnailPath = localThumbPath,
            thumbnailDataUri = thumbDataUri
        )
    }

    suspend fun finalizeTransferredFile(
        file: File,
        userId: String,
        videoId: String
    ): Triple<Long, String?, String?> = withContext(Dispatchers.IO) {
        extractMetadataAndThumbnail(file, userId, videoId)
    }

    suspend fun computeSha256(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun exportVideoBackup(
        sourceFile: File,
        destUri: Uri,
        onProgress: (Long, Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        require(sourceFile.exists()) { "Offline video file not found on device." }
        val total = sourceFile.length().coerceAtLeast(1L)
        var written = 0L
        appContext.contentResolver.openOutputStream(destUri)?.use { out ->
            FileInputStream(sourceFile).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    written += read
                    onProgress(written, total)
                }
                out.flush()
            }
        } ?: throw IllegalStateException("Could not open backup destination.")
    }

    fun deleteLocalFiles(localFilePath: String?, localThumbPath: String?) {
        localFilePath?.let { path ->
            runCatching {
                val f = File(path)
                if (f.exists()) f.delete()
                val part = File("${f.absolutePath}.part")
                if (part.exists()) part.delete()
            }
        }
        localThumbPath?.let { path ->
            runCatching {
                val f = File(path)
                if (f.exists()) f.delete()
            }
        }
    }

    private fun extractMetadataAndThumbnail(
        videoFile: File,
        userId: String,
        videoId: String
    ): Triple<Long, String?, String?> {
        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        var localThumbPath: String? = null
        var dataUri: String? = null
        try {
            retriever.setDataSource(videoFile.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val frameTimeUs = if (durationMs > 2000L) 1_500_000L else 0L
            val bitmap = retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
            if (bitmap != null) {
                val thumbFile = File(userThumbsDir(userId), "${sanitizeSegment(videoId)}.jpg")
                val scaledLocal = scaleBitmap(bitmap, 480)
                FileOutputStream(thumbFile).use { out ->
                    scaledLocal.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                localThumbPath = thumbFile.absolutePath

                val compact = scaleBitmap(bitmap, 160)
                val baos = ByteArrayOutputStream()
                compact.compress(Bitmap.CompressFormat.JPEG, 55, baos)
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                if (b64.length < 70_000) {
                    dataUri = "data:image/jpeg;base64,$b64"
                }
                if (scaledLocal != bitmap) scaledLocal.recycle()
                if (compact != bitmap) compact.recycle()
                bitmap.recycle()
            }
        } catch (_: Exception) {
            // Non-standard video codecs might fail thumbnail extraction while still playing via ExoPlayer
        } finally {
            runCatching { retriever.release() }
        }
        return Triple(durationMs, localThumbPath, dataUri)
    }

    private fun scaleBitmap(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val height = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, height, true)
    }

    private fun sanitizeSegment(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return cleaned.ifBlank { "default" }.take(128)
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "mp4").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "video/mp4"
    }
}
