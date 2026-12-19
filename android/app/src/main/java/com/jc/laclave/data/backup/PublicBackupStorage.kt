package com.jc.laclave.data.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

data class DiscoveredBackup(
    val fileName: String,
    val uri: Uri
)

object PublicBackupStorage {

    private const val RELATIVE_DIR = "Documents/LaClave/"
    private const val RELATIVE_DIR_NO_SLASH = "Documents/LaClave"
    private const val TOTP_RELATIVE_DIR = "Documents/LaClave/TOTP/"
    private const val BACKUP_MIME_TYPE = "application/octet-stream"
    private const val EXT_LACLAVE = ".laclave"
    private const val EXT_TXT = ".txt"

    private fun isSupportedBackupName(name: String): Boolean =
        name.endsWith(EXT_LACLAVE, ignoreCase = true) || name.endsWith(EXT_TXT, ignoreCase = true)

    /** 比较器（旧 < 新）：先按去后缀文件名升序，同名时 .laclave 优先于 .txt */
    internal val backupRecencyComparator = Comparator<DiscoveredBackup> { a, b ->
        val baseA = a.fileName.substringBeforeLast('.', a.fileName)
        val baseB = b.fileName.substringBeforeLast('.', b.fileName)
        val baseCmp = baseA.compareTo(baseB)
        if (baseCmp != 0) return@Comparator baseCmp
        val aIsNew = a.fileName.endsWith(EXT_LACLAVE, ignoreCase = true)
        val bIsNew = b.fileName.endsWith(EXT_LACLAVE, ignoreCase = true)
        if (aIsNew != bIsNew) return@Comparator if (aIsNew) 1 else -1
        a.fileName.compareTo(b.fileName)
    }

    fun saveBackupToDocuments(context: Context, fileName: String, content: String): Boolean {
        return saveTextToPublicDir(context, RELATIVE_DIR, "LaClave", fileName, content)
    }

    /**
     * TOTP 独立导出写入隔离子目录 Documents/LaClave/TOTP/，避免与主库恢复发现冲突
     */
    fun saveTotpExportToDocuments(context: Context, fileName: String, content: String): Boolean {
        return saveTextToPublicDir(context, TOTP_RELATIVE_DIR, "LaClave/TOTP", fileName, content)
    }

    /**
     * 开放格式密码本流式直写至 Documents/LaClave/（不存在自动创建，同名文件当天直接覆盖）
     */
    fun saveOpenExportToDocuments(
        context: Context,
        fileName: String,
        mimeType: String,
        writerBlock: (OutputStream) -> Unit
    ): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
                val selectionArgs = arrayOf(RELATIVE_DIR, fileName)
                resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), selection, selectionArgs, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val existingId = cursor.getLong(0)
                        val existingUri = ContentUris.withAppendedId(collection, existingId)
                        resolver.delete(existingUri, null, null)
                    }
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_DIR)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values) ?: return false
                try {
                    val os = resolver.openOutputStream(uri) ?: return false
                    os.use { stream ->
                        writerBlock(stream)
                        stream.flush()
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val targetDir = File(docsDir, "LaClave")
                if (!targetDir.exists() && !targetDir.mkdirs()) return false
                val tmpFile = File(targetDir, "$fileName.tmp")
                val finalFile = File(targetDir, fileName)
                try {
                    FileOutputStream(tmpFile).use { stream ->
                        writerBlock(stream)
                        stream.flush()
                    }
                    if (finalFile.exists()) finalFile.delete()
                    check(tmpFile.renameTo(finalFile)) { "原子重命名导出文件失败" }
                    true
                } catch (e: Exception) {
                    if (tmpFile.exists()) tmpFile.delete()
                    throw e
                }
            }
        }.getOrDefault(false)
    }

    private fun saveTextToPublicDir(
        context: Context,
        relativeDir: String,
        legacySubDir: String,
        fileName: String,
        content: String
    ): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
                val selectionArgs = arrayOf(relativeDir, fileName)
                resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), selection, selectionArgs, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val existingId = cursor.getLong(0)
                        val existingUri = ContentUris.withAppendedId(collection, existingId)
                        resolver.delete(existingUri, null, null)
                    }
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, BACKUP_MIME_TYPE)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values) ?: return false
                try {
                    resolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(content)
                    } ?: return false
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val targetDir = File(docsDir, legacySubDir)
                if (!targetDir.exists() && !targetDir.mkdirs()) return false
                val tmpFile = File(targetDir, "$fileName.tmp")
                val finalFile = File(targetDir, fileName)
                try {
                    tmpFile.writeText(content, Charsets.UTF_8)
                    if (finalFile.exists()) finalFile.delete()
                    check(tmpFile.renameTo(finalFile)) { "原子重命名导出文件失败" }
                } catch (e: Exception) {
                    runCatching { if (tmpFile.exists()) tmpFile.delete() }
                    throw e
                }
                true
            }
        }.getOrDefault(false)
    }

    fun findLatestBackup(context: Context): DiscoveredBackup? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME
                )
                val selection =
                    "(${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} = ?) AND " +
                        "(${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?)"
                val selectionArgs = arrayOf(RELATIVE_DIR, RELATIVE_DIR_NO_SLASH, "%$EXT_LACLAVE", "%$EXT_TXT")
                val candidates = mutableListOf<DiscoveredBackup>()
                resolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val name = cursor.getString(1) ?: continue
                        val uri = ContentUris.withAppendedId(collection, id)
                        candidates.add(DiscoveredBackup(name, uri))
                    }
                }
                candidates.maxWithOrNull(backupRecencyComparator)
            } else {
                @Suppress("DEPRECATION")
                val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val targetDir = File(docsDir, "LaClave")
                targetDir.listFiles { _, name -> isSupportedBackupName(name) }
                    ?.map { DiscoveredBackup(it.name, Uri.fromFile(it)) }
                    ?.maxWithOrNull(backupRecencyComparator)
            }
        }.getOrNull()
    }

    fun readBackupText(context: Context, uri: Uri): String {
        val maxBytes = BackupCryptoService.MAX_BACKUP_IMPORT_BYTES
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                require(total <= maxBytes) { "备份文件超过 10MB 上限" }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: error("无法读取备份文件")
        return bytes.toString(Charsets.UTF_8)
    }
}

