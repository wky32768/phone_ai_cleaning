package com.cleanmind.ai.data

import android.content.Context
import com.cleanmind.ai.model.ChatMessage
import com.cleanmind.ai.model.ChatRole
import com.cleanmind.ai.model.CleanupItem
import com.cleanmind.ai.model.CleanupSource
import com.cleanmind.ai.model.RiskLevel
import com.cleanmind.ai.model.ToolTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LifetimeCleanupStats(
    val totalFreedBytes: Long = 0L,
    val totalCleanedItems: Int = 0,
    val totalCompressedPhotos: Int = 0
)

/**
 * Lightweight JSON persistence so low-memory background process kills on crowded phones
 * never wipe the user's red-marked Cleanup Queue, AI Detective chat, Vision review history, or freed stats.
 */
class AppStateStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("cleanmind_lifetime_stats", Context.MODE_PRIVATE)
    private val queueFile: File get() = File(context.filesDir, "cleanup_queue.json")
    private val chatFile: File get() = File(context.filesDir, "chat_history.json")
    private val reviewedVisionFile: File get() = File(context.filesDir, "vision_reviewed.json")

    fun loadLifetimeStats(): LifetimeCleanupStats {
        return LifetimeCleanupStats(
            totalFreedBytes = prefs.getLong("total_freed_bytes", 0L),
            totalCleanedItems = prefs.getInt("total_cleaned_items", 0),
            totalCompressedPhotos = prefs.getInt("total_compressed_photos", 0)
        )
    }

    fun recordFreedSpace(freedBytes: Long, cleanedItems: Int = 0, compressedPhotos: Int = 0): LifetimeCleanupStats {
        val prev = loadLifetimeStats()
        val updated = LifetimeCleanupStats(
            totalFreedBytes = prev.totalFreedBytes + freedBytes.coerceAtLeast(0L),
            totalCleanedItems = prev.totalCleanedItems + cleanedItems.coerceAtLeast(0),
            totalCompressedPhotos = prev.totalCompressedPhotos + compressedPhotos.coerceAtLeast(0)
        )
        prefs.edit()
            .putLong("total_freed_bytes", updated.totalFreedBytes)
            .putInt("total_cleaned_items", updated.totalCleanedItems)
            .putInt("total_compressed_photos", updated.totalCompressedPhotos)
            .apply()
        return updated
    }

    suspend fun loadCleanupQueue(): List<CleanupItem> = withContext(Dispatchers.IO) {
        if (!queueFile.exists()) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(queueFile.readText())
            List(arr.length()) { i -> parseCleanupItem(arr.getJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    suspend fun saveCleanupQueue(items: List<CleanupItem>) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            items.forEach { arr.put(serializeCleanupItem(it)) }
            queueFile.writeText(arr.toString())
        }
    }

    suspend fun loadChatHistory(): List<ChatMessage> = withContext(Dispatchers.IO) {
        if (!chatFile.exists()) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(chatFile.readText())
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                val tracesArr = obj.optJSONArray("toolTraces") ?: JSONArray()
                val traces = List(tracesArr.length()) { t ->
                    val to = tracesArr.getJSONObject(t)
                    ToolTrace(
                        toolName = to.optString("toolName"),
                        argsSummary = to.optString("argsSummary"),
                        resultSummary = to.optString("resultSummary")
                    )
                }
                val propArr = obj.optJSONArray("proposedItems") ?: JSONArray()
                val proposed = List(propArr.length()) { p -> parseCleanupItem(propArr.getJSONObject(p)) }
                ChatMessage(
                    id = obj.optString("id"),
                    role = runCatching { ChatRole.valueOf(obj.optString("role", "ASSISTANT")) }.getOrDefault(ChatRole.ASSISTANT),
                    content = obj.optString("content"),
                    toolTraces = traces,
                    proposedItems = proposed,
                    isError = obj.optBoolean("isError", false),
                    timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveChatHistory(messages: List<ChatMessage>) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            messages.takeLast(40).forEach { m ->
                val tracesArr = JSONArray()
                m.toolTraces.forEach { t ->
                    tracesArr.put(
                        JSONObject()
                            .put("toolName", t.toolName)
                            .put("argsSummary", t.argsSummary)
                            .put("resultSummary", t.resultSummary)
                    )
                }
                val propArr = JSONArray()
                m.proposedItems.forEach { p -> propArr.put(serializeCleanupItem(p)) }
                arr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("role", m.role.name)
                        .put("content", m.content)
                        .put("toolTraces", tracesArr)
                        .put("proposedItems", propArr)
                        .put("isError", m.isError)
                        .put("timestamp", m.timestamp)
                )
            }
            chatFile.writeText(arr.toString())
        }
    }

    suspend fun loadReviewedVisionPaths(): Set<String> = withContext(Dispatchers.IO) {
        if (!reviewedVisionFile.exists()) return@withContext emptySet()
        runCatching {
            val arr = JSONArray(reviewedVisionFile.readText())
            val set = LinkedHashSet<String>(arr.length())
            for (i in 0 until arr.length()) set.add(arr.getString(i))
            set
        }.getOrDefault(emptySet())
    }

    suspend fun saveReviewedVisionPaths(paths: Set<String>) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            paths.toList().takeLast(2000).forEach { arr.put(it) }
            reviewedVisionFile.writeText(arr.toString())
        }
    }

    private fun serializeCleanupItem(it: CleanupItem): JSONObject = JSONObject()
        .put("id", it.id)
        .put("path", it.path)
        .put("name", it.name)
        .put("sizeBytes", it.sizeBytes)
        .put("isDirectory", it.isDirectory)
        .put("risk", it.risk.name)
        .put("reason", it.reason)
        .put("source", it.source.name)
        .put("selected", it.selected)

    private fun parseCleanupItem(obj: JSONObject): CleanupItem = CleanupItem(
        id = obj.optString("id"),
        path = obj.getString("path"),
        name = obj.optString("name"),
        sizeBytes = obj.optLong("sizeBytes", 0L),
        isDirectory = obj.optBoolean("isDirectory", false),
        risk = runCatching { RiskLevel.valueOf(obj.optString("risk", "CAUTION")) }.getOrDefault(RiskLevel.CAUTION),
        reason = obj.optString("reason"),
        source = runCatching { CleanupSource.valueOf(obj.optString("source", "MANUAL")) }.getOrDefault(CleanupSource.MANUAL),
        selected = obj.optBoolean("selected", true)
    )
}
