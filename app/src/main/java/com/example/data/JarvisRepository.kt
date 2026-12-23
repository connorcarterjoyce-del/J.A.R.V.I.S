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
    val habits: Flow<List<HabitEntity>> = dao.observeHabits()
    val expenses: Flow<List<ExpenseEntity>> = dao.observeExpenses()
    val voiceMemos: Flow<List<VoiceMemoEntity>> = dao.observeVoiceMemos()
    val placeTriggers: Flow<List<PlaceTriggerEntity>> = dao.observePlaceTriggers()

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

    suspend fun scheduleTask(
        title: String,
        detail: String,
        triggerAtMillis: Long,
        kind: String = "REMINDER",
        repeatRule: String = "NONE"
    ): Long = dao.insertTask(
        ScheduledTaskEntity(
            title = title,
            detail = detail,
            triggerAtMillis = triggerAtMillis,
            kind = kind,
            repeatRule = normalizeRepeatRule(repeatRule)
        )
    )

    suspend fun getTaskById(id: Long): ScheduledTaskEntity? = dao.getTaskById(id)

    suspend fun updateTaskTrigger(id: Long, triggerAtMillis: Long) =
        dao.updateTaskTrigger(id, triggerAtMillis)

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

    // Habits
    suspend fun getAllHabits(): List<HabitEntity> = dao.getAllHabits()

    suspend fun createHabit(name: String, targetPerDay: Int = 1): Long =
        dao.insertHabit(HabitEntity(name = name.trim(), targetPerDay = targetPerDay.coerceIn(1, 50)))

    suspend fun logHabitCheckIn(habit: HabitEntity, todayIso: String = todayDateString()): HabitEntity {
        val sameDay = habit.lastCompletedDate == todayIso
        val yesterday = yesterdayDateString(todayIso)
        val newDone = if (sameDay) habit.doneToday + 1 else 1
        val reachedTarget = newDone >= habit.targetPerDay
        val alreadyCountedToday = sameDay && habit.doneToday >= habit.targetPerDay
        val newStreak = when {
            alreadyCountedToday -> habit.streak
            reachedTarget && habit.lastCompletedDate == yesterday -> habit.streak + 1
            reachedTarget -> maxOf(1, habit.streak.takeIf { sameDay } ?: 1)
            else -> habit.streak
        }
        val updated = habit.copy(
            doneToday = newDone,
            streak = newStreak,
            lastCompletedDate = todayIso,
            totalCompletions = habit.totalCompletions + 1
        )
        dao.updateHabit(updated)
        return updated
    }

    suspend fun deleteHabit(id: Long) = dao.deleteHabit(id)

    // Expenses
    suspend fun getExpenses(limit: Int = 200): List<ExpenseEntity> = dao.getExpenses(limit)

    suspend fun logExpense(
        title: String,
        amount: Double,
        currency: String = "GBP",
        category: String = "General",
        note: String = ""
    ): Long = dao.insertExpense(
        ExpenseEntity(
            title = title.trim(),
            amount = amount,
            currency = currency.uppercase(Locale.ROOT).take(4).ifBlank { "GBP" },
            category = category.trim().ifBlank { "General" },
            note = note.trim()
        )
    )

    suspend fun deleteExpense(id: Long) = dao.deleteExpense(id)

    // Voice Memos
    suspend fun getVoiceMemos(limit: Int = 100): List<VoiceMemoEntity> = dao.getVoiceMemos(limit)

    suspend fun createVoiceMemo(title: String, filePath: String, durationSec: Int): Long =
        dao.insertVoiceMemo(VoiceMemoEntity(title = title.trim(), filePath = filePath, durationSec = durationSec))

    suspend fun updateVoiceMemo(memo: VoiceMemoEntity) = dao.updateVoiceMemo(memo)

    suspend fun deleteVoiceMemo(id: Long) = dao.deleteVoiceMemo(id)

    // Place / Wi-Fi Triggers
    suspend fun getAllPlaceTriggers(): List<PlaceTriggerEntity> = dao.getAllPlaceTriggers()

    suspend fun savePlaceTrigger(trigger: PlaceTriggerEntity): Long = dao.insertPlaceTrigger(trigger)

    suspend fun updatePlaceTrigger(trigger: PlaceTriggerEntity) = dao.updatePlaceTrigger(trigger)

    suspend fun deletePlaceTrigger(id: Long) = dao.deletePlaceTrigger(id)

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
        root.put("habits", JSONArray().apply {
            dao.getAllHabits().forEach {
                put(JSONObject().apply {
                    put("name", it.name)
                    put("targetPerDay", it.targetPerDay)
                    put("doneToday", it.doneToday)
                    put("streak", it.streak)
                    put("lastCompletedDate", it.lastCompletedDate)
                    put("totalCompletions", it.totalCompletions)
                })
            }
        })
        root.put("expenses", JSONArray().apply {
            dao.getExpenses(500).forEach {
                put(JSONObject().apply {
                    put("title", it.title)
                    put("amount", it.amount)
                    put("currency", it.currency)
                    put("category", it.category)
                    put("note", it.note)
                    put("createdAt", it.createdAt)
                })
            }
        })
        root.put("placeTriggers", JSONArray().apply {
            dao.getAllPlaceTriggers().forEach {
                put(JSONObject().apply {
                    put("name", it.name)
                    put("triggerType", it.triggerType)
                    put("wifiSsid", it.wifiSsid)
                    put("latitude", it.latitude)
                    put("longitude", it.longitude)
                    put("radiusMeters", it.radiusMeters)
                    put("actionMessage", it.actionMessage)
                    put("protocolName", it.protocolName)
                    put("enabled", it.enabled)
                })
            }
        })
        root.put("tasks", JSONArray().apply {
            dao.getPendingTasks().forEach {
                put(JSONObject().apply {
                    put("title", it.title)
                    put("detail", it.detail)
                    put("triggerAtMillis", it.triggerAtMillis)
                    put("kind", it.kind)
                    put("repeatRule", it.repeatRule)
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

    suspend fun importArchiveJson(json: String): Int {
        val root = JSONObject(json)
        var count = 0
        root.optJSONArray("memories")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                saveMemorySmart(
                    category = o.optString("category", "Fact"),
                    content = o.optString("content"),
                    tags = o.optString("tags"),
                    confirmed = o.optBoolean("confirmed", true),
                    confidence = o.optDouble("confidence", 1.0).toFloat()
                )
                count++
            }
        }
        root.optJSONArray("notes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                createNote(o.optString("title"), o.optString("body"), o.optBoolean("isTask", false))
                count++
            }
        }
        root.optJSONArray("skills")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                saveSkill(
                    o.optString("name"),
                    o.optString("description"),
                    o.optString("targetPackage"),
                    o.optJSONArray("steps")?.toString() ?: "[]"
                )
                count++
            }
        }
        root.optJSONArray("habits")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                dao.insertHabit(
                    HabitEntity(
                        name = o.optString("name"),
                        targetPerDay = o.optInt("targetPerDay", 1),
                        doneToday = o.optInt("doneToday", 0),
                        streak = o.optInt("streak", 0),
                        lastCompletedDate = o.optString("lastCompletedDate"),
                        totalCompletions = o.optInt("totalCompletions", 0)
                    )
                )
                count++
            }
        }
        root.optJSONArray("expenses")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                dao.insertExpense(
                    ExpenseEntity(
                        title = o.optString("title"),
                        amount = o.optDouble("amount", 0.0),
                        currency = o.optString("currency", "GBP"),
                        category = o.optString("category", "General"),
                        note = o.optString("note"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                )
                count++
            }
        }
        root.optJSONArray("placeTriggers")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                dao.insertPlaceTrigger(
                    PlaceTriggerEntity(
                        name = o.optString("name"),
                        triggerType = o.optString("triggerType", "PLACE"),
                        wifiSsid = o.optString("wifiSsid"),
                        latitude = o.optDouble("latitude", 0.0),
                        longitude = o.optDouble("longitude", 0.0),
                        radiusMeters = o.optInt("radiusMeters", 150),
                        actionMessage = o.optString("actionMessage"),
                        protocolName = o.optString("protocolName"),
                        enabled = o.optBoolean("enabled", true)
                    )
                )
                count++
            }
        }
        return count
    }

    companion object {
        val MEMORY_CATEGORIES = listOf("Fact", "Preference", "Routine", "Contact", "Context")

        fun normalizeRepeatRule(raw: String): String = when (raw.trim().uppercase(Locale.ROOT)) {
            "DAILY" -> "DAILY"
            "WEEKLY" -> "WEEKLY"
            "WEEKDAYS" -> "WEEKDAYS"
            else -> "NONE"
        }

        fun todayDateString(): String =
            java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())

        fun yesterdayDateString(todayIso: String): String {
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = runCatching { fmt.parse(todayIso) }.getOrNull() ?: java.util.Date()
            val cal = java.util.Calendar.getInstance().apply {
                time = date
                add(java.util.Calendar.DAY_OF_YEAR, -1)
            }
            return fmt.format(cal.time)
        }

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
