package com.example.data

import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class JarvisRepository(private val dao: JarvisDao) {

    val memories: Flow<List<MemoryEntity>> = dao.observeMemories()
    val conversations: Flow<List<ConversationEntity>> = dao.observeConversations()
    val notifications: Flow<List<NotificationEntity>> = dao.observeNotifications()
    val tasks: Flow<List<ScheduledTaskEntity>> = dao.observeTasks()
    val notes: Flow<List<NoteEntity>> = dao.observeNotes()
    val actionLogs: Flow<List<ActionLogEntity>> = dao.observeActionLogs()
    val screenHistory: Flow<List<ScreenHistoryEntity>> = dao.observeScreenHistory()
    val skills: Flow<List<SkillEntity>> = dao.observeSkills()

    fun messagesFor(conversationId: Long): Flow<List<MessageEntity>> =
        dao.observeMessages(conversationId)

    /**
     * Saves a memory, merging duplicates automatically via Jaccard token similarity >= 0.72.
     */
    suspend fun saveMemorySmart(
        category: String,
        content: String,
        tags: String = "",
        confirmed: Boolean = true,
        confidence: Float = if (confirmed) 1.0f else 0.7f
    ): Pair<Long, Boolean> {
        val cleanContent = content.trim()
        val existing = dao.getAllMemories()
        val duplicate = existing.firstOrNull { mem ->
            mem.category.equals(category, ignoreCase = true) &&
                jaccardSimilarity(mem.content, cleanContent) >= 0.72
        }
        return if (duplicate != null) {
            val merged = duplicate.copy(
                content = if (cleanContent.length >= duplicate.content.length) cleanContent else duplicate.content,
                tags = mergeTags(duplicate.tags, tags),
                confirmed = duplicate.confirmed || confirmed,
                confidence = maxOf(duplicate.confidence, confidence),
                updatedAt = System.currentTimeMillis()
            )
            dao.updateMemory(merged)
            merged.id to true
        } else {
            val id = dao.insertMemory(
                MemoryEntity(
                    category = normalizeCategory(category),
                    content = cleanContent,
                    tags = tags.trim(),
                    confirmed = confirmed,
                    confidence = confidence
                )
            )
            id to false
        }
    }

    suspend fun searchMemories(query: String, limit: Int = 8): List<MemoryEntity> {
        val all = dao.getAllMemories()
        if (query.isBlank()) return all.take(limit)
        val qTokens = tokenize(query)
        return all.map { mem ->
            val memTokens = tokenize("${mem.category} ${mem.content} ${mem.tags}")
            val overlap = qTokens.count { it in memTokens }.toDouble()
            val jaccard = jaccardTokens(qTokens, memTokens)
            val substringBonus = if (mem.content.contains(query, ignoreCase = true)) 0.6 else 0.0
            mem to (overlap * 0.4 + jaccard + substringBonus)
        }.filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    suspend fun updateMemory(entity: MemoryEntity) =
        dao.updateMemory(entity.copy(updatedAt = System.currentTimeMillis()))

    suspend fun deleteMemory(id: Long) = dao.deleteMemory(id)

    suspend fun getAllMemories(): List<MemoryEntity> = dao.getAllMemories()

    suspend fun startConversation(title: String, mode: String): Long =
        dao.insertConversation(ConversationEntity(title = title.take(64), specialistMode = mode))

    suspend fun addMessage(conversationId: Long, role: String, content: String, mode: String = ""): Long {
        dao.touchConversation(conversationId, System.currentTimeMillis(), mode.ifBlank { "REASONING" })
        return dao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = role,
                content = content,
                specialistMode = mode
            )
        )
    }

    suspend fun getMessages(conversationId: Long): List<MessageEntity> = dao.getMessages(conversationId)

    suspend fun deleteConversation(id: Long) = dao.deleteConversation(id)

    suspend fun addNotification(packageName: String, appLabel: String, title: String, text: String) {
        dao.insertNotification(
            NotificationEntity(packageName = packageName, appLabel = appLabel, title = title, text = text)
        )
    }

    suspend fun getRecentNotifications(limit: Int = 15): List<NotificationEntity> =
        dao.getRecentNotifications(limit)

    suspend fun clearNotifications() = dao.clearNotifications()

    suspend fun scheduleTask(title: String, detail: String, triggerAtMillis: Long, kind: String = "REMINDER"): Long =
        dao.insertTask(ScheduledTaskEntity(title = title, detail = detail, triggerAtMillis = triggerAtMillis, kind = kind))

    suspend fun getPendingTasks(): List<ScheduledTaskEntity> = dao.getPendingTasks()

    suspend fun setTaskCompleted(id: Long, completed: Boolean) = dao.setTaskCompleted(id, completed)

    suspend fun deleteTask(id: Long) = dao.deleteTask(id)

    suspend fun getAllNotes(): List<NoteEntity> = dao.getAllNotes()

    suspend fun createNote(title: String, body: String, isTask: Boolean = false): Long =
        dao.insertNote(NoteEntity(title = title.trim(), body = body.trim(), isTask = isTask))

    suspend fun updateNote(note: NoteEntity) = dao.updateNote(note.copy(updatedAt = System.currentTimeMillis()))

    suspend fun deleteNote(id: Long) = dao.deleteNote(id)

    suspend fun logAction(toolName: String, summary: String, status: String, mode: String = "", durationMs: Long = 0) {
        dao.insertActionLog(
            ActionLogEntity(
                toolName = toolName,
                summary = summary.take(300),
                status = status,
                specialistMode = mode,
                durationMs = durationMs
            )
        )
    }

    suspend fun recordScreenHistory(packageName: String, summary: String, redacted: Boolean) {
        dao.insertScreenHistory(
            ScreenHistoryEntity(packageName = packageName, redacted = redacted, summary = summary.take(500))
        )
    }

    suspend fun getRecentScreenHistory(limit: Int = 10): List<ScreenHistoryEntity> =
        dao.getRecentScreenHistory(limit)

    suspend fun clearScreenHistory() = dao.clearScreenHistory()

    suspend fun saveSkill(name: String, description: String, targetPackage: String, stepsJson: String): Long =
        dao.insertSkill(
            SkillEntity(name = name.trim(), description = description.trim(), targetPackage = targetPackage, stepsJson = stepsJson)
        )

    suspend fun getAllSkills(): List<SkillEntity> = dao.getAllSkills()

    suspend fun findSkill(nameOrQuery: String): SkillEntity? {
        val all = dao.getAllSkills()
        return all.firstOrNull { it.name.equals(nameOrQuery, ignoreCase = true) }
            ?: all.firstOrNull {
                it.name.contains(nameOrQuery, ignoreCase = true) ||
                    it.description.contains(nameOrQuery, ignoreCase = true)
            }
    }

    suspend fun incrementSkillUse(id: Long) = dao.incrementSkillUse(id)

    suspend fun deleteSkill(id: Long) = dao.deleteSkill(id)

    suspend fun exportArchiveJson(): String {
        val root = JSONObject()
        root.put("exportedAt", System.currentTimeMillis())
        root.put("memories", JSONArray().apply {
            dao.getAllMemories().forEach {
                put(JSONObject().apply {
                    put("category", it.category)
                    put("content", it.content)
                    put("tags", it.tags)
                    put("confirmed", it.confirmed)
                    put("confidence", it.confidence)
                })
            }
        })
        root.put("notes", JSONArray().apply {
            dao.getAllNotes().forEach {
                put(JSONObject().apply {
                    put("title", it.title)
                    put("body", it.body)
                    put("isTask", it.isTask)
                    put("completed", it.completed)
                })
            }
        })
        root.put("skills", JSONArray().apply {
            dao.getAllSkills().forEach {
                put(JSONObject().apply {
                    put("name", it.name)
                    put("description", it.description)
                    put("targetPackage", it.targetPackage)
                    put("steps", runCatching { JSONArray(it.stepsJson) }.getOrDefault(JSONArray()))
                })
            }
        })
        root.put("recentLogs", JSONArray().apply {
            dao.getRecentLogs(50).forEach {
                put(JSONObject().apply {
                    put("toolName", it.toolName)
                    put("summary", it.summary)
                    put("status", it.status)
                    put("timestamp", it.timestamp)
                })
            }
        })
        return root.toString(2)
    }

    companion object {
        val MEMORY_CATEGORIES = listOf("Fact", "Preference", "Routine", "Contact", "Context")

        fun normalizeCategory(raw: String): String {
            return MEMORY_CATEGORIES.firstOrNull { it.equals(raw.trim(), ignoreCase = true) } ?: "Fact"
        }

        fun tokenize(text: String): Set<String> {
            return text.lowercase(Locale.ROOT)
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length > 1 }
                .toSet()
        }

        fun jaccardSimilarity(a: String, b: String): Double = jaccardTokens(tokenize(a), tokenize(b))

        private fun jaccardTokens(a: Set<String>, b: Set<String>): Double {
            if (a.isEmpty() && b.isEmpty()) return 1.0
            if (a.isEmpty() || b.isEmpty()) return 0.0
            val inter = a.count { it in b }.toDouble()
            val union = (a + b).size.toDouble()
            return inter / union
        }

        private fun mergeTags(existing: String, incoming: String): String {
            val all = (existing.split(",") + incoming.split(","))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            return all.joinToString(", ")
        }
    }
}
