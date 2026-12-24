package app.tolv.android

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object GymExerciseMediaHelper {

    private const val TAG = "TOLV_MEDIA"
    private const val MAX_BYTES = 20 * 1024 * 1024 // 20 MB cap
    private const val MAX_LIBRARY_THUMB_BYTES = 5 * 1024 * 1024 // 5 MB cap
    private const val THUMB_CACHE_DIR = "exercise_lib_thumbs"

    fun getMediaDir(context: Context): File {
        val dir = File(context.filesDir, "exercise_media")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getOrDownloadLibraryThumb(
        context: Context,
        exerciseId: String,
        poseIndex: Int = 0
    ): File? {
        val safePose = poseIndex.coerceIn(0, 1)
        val safeId = exerciseId.replace(Regex("[^A-Za-z0-9_.\\-]"), "_")
        if (safeId.isBlank()) return null

        val cacheDir = File(context.cacheDir, THUMB_CACHE_DIR).apply {
            if (!exists()) mkdirs()
        }
        val cacheFile = File(cacheDir, "${safeId}_${safePose}.jpg")
        if (cacheFile.exists() && cacheFile.length() > 100L) {
            return cacheFile
        }

        val tempFile = File(cacheDir, ".tmp_${UUID.randomUUID()}")
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(ExerciseImageLibrary.imageUrl(exerciseId, safePose))
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 8000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "Library image HTTP ${conn.responseCode} for $exerciseId/$safePose")
                return null
            }
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_LIBRARY_THUMB_BYTES) {
                        Log.w(TAG, "Library image exceeds 5MB limit for $exerciseId")
                        return null
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            if (bytes.size < 8) return null

            FileOutputStream(tempFile).use { fos ->
                fos.write(bytes)
                fos.flush()
            }
            if (cacheFile.exists()) {
                cacheFile.delete()
            }
            if (tempFile.renameTo(cacheFile)) {
                cacheFile
            } else {
                // Fallback copy if atomic rename fails across paths
                tempFile.copyTo(cacheFile, overwrite = true)
                tempFile.delete()
                cacheFile
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed downloading library image for $exerciseId/$safePose: ${e.message}")
            null
        } finally {
            conn?.disconnect()
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    fun saveLibraryImage(
        context: Context,
        exerciseId: String,
        poseIndex: Int = 0
    ): Pair<String, String>? {
        val cached = getOrDownloadLibraryThumb(context, exerciseId, poseIndex) ?: return null
        return try {
            val bytes = cached.readBytes()
            persistMediaBytes(context, bytes, "image/jpeg")
        } catch (e: Exception) {
            Log.e(TAG, "Failed persisting library image for $exerciseId", e)
            null
        }
    }

    fun saveImageFromClipboard(context: Context): Pair<String, String>? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        for (i in 0 until clip.itemCount) {
            val uri = clip.getItemAt(i)?.uri
            if (uri != null) {
                val saved = saveImageFromUri(context, uri)
                if (saved != null) return saved
            }
        }
        return null
    }

    fun saveImageFromUri(context: Context, uri: Uri): Pair<String, String>? {
        return try {
            val resolver = context.contentResolver
            val bytes = resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_BYTES) {
                        Log.w(TAG, "Media exceeds 20MB limit, aborting import")
                        return null
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: return null

            persistMediaBytes(context, bytes, resolver.getType(uri))
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving image from uri $uri", e)
            null
        }
    }

    private fun persistMediaBytes(
        context: Context,
        bytes: ByteArray,
        fallbackMime: String?
    ): Pair<String, String>? {
        if (bytes.size < 8) return null
        val (ext, mime) = detectFormat(bytes, fallbackMime)
        val dir = getMediaDir(context)
        val filename = "ex_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext"
        val destFile = File(dir, filename)
        FileOutputStream(destFile).use { fos ->
            fos.write(bytes)
            fos.flush()
        }
        return destFile.absolutePath to mime
    }

    fun deleteMediaFile(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path)
            if (file.exists() && file.parentFile?.name == "exercise_media") {
                file.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not delete media file $path", e)
        }
    }

    private fun detectFormat(bytes: ByteArray, fallbackMime: String?): Pair<String, String> {
        // GIF87a / GIF89a
        if (bytes.size >= 6 &&
            bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte()
        ) {
            return "gif" to "image/gif"
        }
        // PNG
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            return "png" to "image/png"
        }
        // JPEG
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return "jpg" to "image/jpeg"
        }
        // RIFF....WEBP
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return "webp" to "image/webp"
        }

        return when {
            fallbackMime?.contains("gif", ignoreCase = true) == true -> "gif" to "image/gif"
            fallbackMime?.contains("webp", ignoreCase = true) == true -> "webp" to "image/webp"
            fallbackMime?.contains("png", ignoreCase = true) == true -> "png" to "image/png"
            else -> "jpg" to "image/jpeg"
        }
    }
}
