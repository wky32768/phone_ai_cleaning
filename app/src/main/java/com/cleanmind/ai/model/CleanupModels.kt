package com.cleanmind.ai.model

import java.util.UUID

enum class RiskLevel(val label: String) {
    SAFE("安全可删"),
    CAUTION("谨慎确认"),
    DANGER("高风险")
}

enum class CleanupSource(val label: String) {
    AI_AGENT("AI 侦探建议"),
    AI_VISION("AI 识图推荐"),
    DASHBOARD("扫描发现"),
    MANUAL("手动添加")
}

data class CleanupItem(
    val id: String = UUID.randomUUID().toString(),
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val risk: RiskLevel,
    val reason: String,
    val source: CleanupSource,
    val selected: Boolean = true
)

data class TrashEntry(
    val id: String,
    val originalPath: String,
    val trashPath: String,
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val deletedAt: Long
)

data class CleanupExecutionResult(
    val succeeded: Int,
    val failed: Int,
    val freedBytes: Long,
    val errors: List<String>
)
