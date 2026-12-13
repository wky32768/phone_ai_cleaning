package com.cleanmind.ai.data

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import com.cleanmind.ai.model.CleanupExecutionResult
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.TrashEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class TrashManager(private val context: Context) {

    private val externalRoot: File
        get() = Environment.getExternalStorageDirectory()

    private val trashRoot: File
        get() {
            val primary = File(externalRoot, TRASH_DIR_NAME)
            if (primary.exists() || primary.mkdirs()) {
                // Create .nomedia so trashed images/videos don't show up in Gallery
                val noMedia = File(primary, ".nomedia")
                if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
                return primary
            }
            val fallback = File(context.getExternalFilesDir(null) ?: context.filesDir, "trash")
            fallback.mkdirs()
            return fallback
        }

    private val manifestFile: File
        get() = File(context.filesDir, "trash_manifest.json")

    /**
     * Hardcoded safety guardrail: prevents deleting storage root or protected top-level folders directly.
     */
    fun isProtectedPath(path: String): Boolean {
        val canonical = runCatching { File(path).canonicalPath }.getOrDefault(path).trimEnd('/')
        if (canonical == com.cleanmind.ai.shizuku.AndroidDataUserService.BUGREPORTS_ROOT ||
            canonical.startsWith("${com.cleanmind.ai.shizuku.AndroidDataUserService.BUGREPORTS_ROOT}/")
        ) {
            return false
        }
        val rootCanonical = runCatching { externalRoot.canonicalPath }.getOrDefault("/storage/emulated/0").trimEnd('/')

        if (canonical == rootCanonical || canonical.isEmpty() || canonical == "/") return true
        if (!canonical.startsWith("$rootCanonical/")) return true

        val relative = canonical.removePrefix("$rootCanonical/")
        val protectedTopLevels = setOf(
            "Android",
            "Android/data",
            "Android/obb",
            "Android/media",
            "DCIM",
            "DCIM/Camera",
            "Pictures",
            "Download",
            "Documents",
            "Movies",
            "Music",
            TRASH_DIR_NAME
        )
        return protectedTopLevels.any { it.equals(relative, ignoreCase = true) }
    }

    suspend fun loadTrashEntries(): List<TrashEntry> = withContext(Dispatchers.IO) {
        if (!manifestFile.exists()) return@withContext emptyList()
        runCatching {
            val text = manifestFile.readText()
            val arr = JSONArray(text)
            val result = mutableListOf<TrashEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val trashPath = obj.getString("trashPath")
                if (File(trashPath).exists()) {
                    result.add(
                        TrashEntry(
                            id = obj.getString("id"),
                            originalPath = obj.getString("originalPath"),
                            trashPath = trashPath,
                            name = obj.getString("name"),
                            sizeBytes = obj.getLong("sizeBytes"),
                            isDirectory = obj.getBoolean("isDirectory"),
                            deletedAt = obj.getLong("deletedAt")
                        )
                    )
                }
            }
            result.sortedByDescending { it.deletedAt }
        }.getOrDefault(emptyList())
    }

    private fun saveTrashEntries(entries: List<TrashEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("originalPath", e.originalPath)
                    put("trashPath", e.trashPath)
                    put("name", e.name)
                    put("sizeBytes", e.sizeBytes)
                    put("isDirectory", e.isDirectory)
                    put("deletedAt", e.deletedAt)
                }
            )
        }
        manifestFile.writeText(arr.toString(2))
    }

    suspend fun executeCleanup(
        items: List<CleanupItem>,
        moveToTrash: Boolean,
        shizukuDelete: (suspend (String) -> Long)? = null
    ): CleanupExecutionResult = withContext(Dispatchers.IO) {
        val existingEntries = loadTrashEntries().toMutableList()
        var succeeded = 0
        var failed = 0
        var freedBytes = 0L
        val errors = mutableListOf<String>()
        val changedPaths = mutableListOf<String>()

        for (item in items) {
            if (isProtectedPath(item.path)) {
                failed++
                errors.add("安全拦截：禁止直接删除核心根目录 ${item.path}")
                continue
            }

            // Route restricted Android/data & Android/obb paths through Shizuku privileged service
            if (com.cleanmind.ai.shizuku.ShizukuManager.isRestrictedAndroidPath(item.path)) {
                val freed = shizukuDelete?.invoke(item.path) ?: -1L
                if (freed >= 0L) {
                    succeeded++
                    freedBytes += if (freed > 0L) freed else item.sizeBytes
                } else {
                    failed++
                    errors.add("删除 Android/data 项失败：${item.name}（请确认 Shizuku 已授权）")
                }
                continue
            }

            val file = File(item.path)
            if (!file.exists()) {
                succeeded++
                continue
            }
            val actualSize = calculateSize(file)
            if (moveToTrash) {
                val id = UUID.randomUUID().toString().take(8)
                val dest = File(trashRoot, "${id}_${file.name}")
                val moved = moveFileOrDir(file, dest)
                if (moved) {
                    existingEntries.add(
                        0,
                        TrashEntry(
                            id = id,
                            originalPath = file.absolutePath,
                            trashPath = dest.absolutePath,
                            name = file.name,
                            sizeBytes = actualSize,
                            isDirectory = dest.isDirectory,
                            deletedAt = System.currentTimeMillis()
                        )
                    )
                    succeeded++
                    freedBytes += actualSize
                    changedPaths.add(file.absolutePath)
                } else {
                    failed++
                    errors.add("移入回收站失败：${file.name}")
                }
            } else {
                val deleted = deleteRecursivelySafe(file)
                if (deleted) {
                    succeeded++
                    freedBytes += actualSize
                    changedPaths.add(file.absolutePath)
                } else {
                    failed++
                    errors.add("彻底删除失败：${file.name}（可能无写权限）")
                }
            }
        }

        if (moveToTrash) {
            saveTrashEntries(existingEntries)
        }
        if (changedPaths.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(context, changedPaths.toTypedArray(), null, null)
            }
        }
        CleanupExecutionResult(succeeded, failed, freedBytes, errors)
    }

    suspend fun restoreEntry(entry: TrashEntry): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(entry.trashPath)
            if (!src.exists()) error("回收站中的文件已不存在")
            var dest = File(entry.originalPath)
            dest.parentFile?.mkdirs()
            if (dest.exists()) {
                val parent = dest.parentFile ?: externalRoot
                dest = File(parent, "restored_${System.currentTimeMillis()}_${dest.name}")
            }
            if (!moveFileOrDir(src, dest)) {
                error("还原文件失败：${entry.name}")
            }
            val updated = loadTrashEntries().filterNot { it.id == entry.id }
            saveTrashEntries(updated)
            runCatching {
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null, null)
            }
            Unit
        }
    }

    suspend fun permanentlyDeleteEntry(entry: TrashEntry): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(entry.trashPath)
            val size = if (file.exists()) calculateSize(file) else entry.sizeBytes
            if (file.exists() && !deleteRecursivelySafe(file)) {
                error("彻底删除失败：${entry.name}")
            }
            val updated = loadTrashEntries().filterNot { it.id == entry.id }
            saveTrashEntries(updated)
            size
        }
    }

    suspend fun emptyTrash(): CleanupExecutionResult = withContext(Dispatchers.IO) {
        val entries = loadTrashEntries()
        var succeeded = 0
        var failed = 0
        var freedBytes = 0L
        val errors = mutableListOf<String>()
        val remaining = mutableListOf<TrashEntry>()

        for (entry in entries) {
            val file = File(entry.trashPath)
            val size = if (file.exists()) calculateSize(file) else entry.sizeBytes
            if (!file.exists() || deleteRecursivelySafe(file)) {
                succeeded++
                freedBytes += size
            } else {
                failed++
                remaining.add(entry)
                errors.add("清空失败：${entry.name}")
            }
        }
        saveTrashEntries(remaining)
        CleanupExecutionResult(succeeded, failed, freedBytes, errors)
    }

    private fun moveFileOrDir(src: File, dest: File): Boolean {
        if (src.renameTo(dest)) return true
        return runCatching {
            if (src.isDirectory) {
                src.copyRecursively(dest, overwrite = true)
                src.deleteRecursively()
            } else {
                src.copyTo(dest, overwrite = true)
                src.delete()
            }
        }.getOrDefault(false)
    }

    private fun deleteRecursivelySafe(file: File): Boolean {
        return runCatching {
            if (file.isDirectory) file.deleteRecursively() else file.delete()
        }.getOrDefault(false)
    }

    private fun calculateSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var sum = 0L
        file.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    companion object {
        const val TRASH_DIR_NAME = ".CleanMindTrash"
    }
}
