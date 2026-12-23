package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JarvisDao {
    // Memories
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    fun observeMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY updatedAt DESC")
    suspend fun getAllMemories(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryEntity): Long

    @Update
    suspend fun updateMemory(memory: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemory(id: Long)

    // Conversations & Messages
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ConversationEntity): Long

    @Query("UPDATE conversations SET updatedAt = :timestamp, specialistMode = :mode WHERE id = :id")
    suspend fun touchConversation(id: Long, timestamp: Long, mode: String)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: Long)

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    suspend fun getMessages(conversationId: Long): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity): Long

    // Notifications
    @Query("SELECT * FROM notifications ORDER BY postedAt DESC LIMIT 100")
    fun observeNotifications(): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications ORDER BY postedAt DESC LIMIT :limit")
    suspend fun getRecentNotifications(limit: Int): List<NotificationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(entity: NotificationEntity): Long

    @Query("DELETE FROM notifications")
    suspend fun clearNotifications()

    // Scheduled Tasks / Reminders
    @Query("SELECT * FROM scheduled_tasks ORDER BY completed ASC, triggerAtMillis ASC")
    fun observeTasks(): Flow<List<ScheduledTaskEntity>>

    @Query("SELECT * FROM scheduled_tasks WHERE completed = 0 ORDER BY triggerAtMillis ASC")
    suspend fun getPendingTasks(): List<ScheduledTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: ScheduledTaskEntity): Long

    @Query("UPDATE scheduled_tasks SET completed = :completed WHERE id = :id")
    suspend fun setTaskCompleted(id: Long, completed: Boolean)

    @Query("SELECT * FROM scheduled_tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: Long): ScheduledTaskEntity?

    @Query("UPDATE scheduled_tasks SET triggerAtMillis = :triggerAtMillis, completed = 0 WHERE id = :id")
    suspend fun updateTaskTrigger(id: Long, triggerAtMillis: Long)

    @Query("DELETE FROM scheduled_tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    // Notes
    @Query("SELECT * FROM notes ORDER BY completed ASC, updatedAt DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    suspend fun getAllNotes(): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long

    @Update
    suspend fun updateNote(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    // Action Logs
    @Query("SELECT * FROM action_logs ORDER BY timestamp DESC LIMIT 150")
    fun observeActionLogs(): Flow<List<ActionLogEntity>>

    @Query("SELECT * FROM action_logs ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentLogs(limit: Int): List<ActionLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActionLog(log: ActionLogEntity): Long

    // Screen History
    @Query("SELECT * FROM screen_history ORDER BY capturedAt DESC LIMIT 80")
    fun observeScreenHistory(): Flow<List<ScreenHistoryEntity>>

    @Query("SELECT * FROM screen_history ORDER BY capturedAt DESC LIMIT :limit")
    suspend fun getRecentScreenHistory(limit: Int): List<ScreenHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScreenHistory(entry: ScreenHistoryEntity): Long

    @Query("DELETE FROM screen_history")
    suspend fun clearScreenHistory()

    // Skills
    @Query("SELECT * FROM skills ORDER BY useCount DESC, createdAt DESC")
    fun observeSkills(): Flow<List<SkillEntity>>

    @Query("SELECT * FROM skills ORDER BY useCount DESC, createdAt DESC")
    suspend fun getAllSkills(): List<SkillEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSkill(skill: SkillEntity): Long

    @Query("UPDATE skills SET useCount = useCount + 1 WHERE id = :id")
    suspend fun incrementSkillUse(id: Long)

    @Query("DELETE FROM skills WHERE id = :id")
    suspend fun deleteSkill(id: Long)

    // Habits
    @Query("SELECT * FROM habits ORDER BY streak DESC, name ASC")
    fun observeHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY streak DESC, name ASC")
    suspend fun getAllHabits(): List<HabitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabit(habit: HabitEntity): Long

    @Update
    suspend fun updateHabit(habit: HabitEntity)

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun deleteHabit(id: Long)

    // Expenses
    @Query("SELECT * FROM expenses ORDER BY createdAt DESC LIMIT 200")
    fun observeExpenses(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getExpenses(limit: Int = 200): List<ExpenseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteExpense(id: Long)

    // Voice Memos
    @Query("SELECT * FROM voice_memos ORDER BY createdAt DESC LIMIT 100")
    fun observeVoiceMemos(): Flow<List<VoiceMemoEntity>>

    @Query("SELECT * FROM voice_memos ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getVoiceMemos(limit: Int = 100): List<VoiceMemoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVoiceMemo(memo: VoiceMemoEntity): Long

    @Update
    suspend fun updateVoiceMemo(memo: VoiceMemoEntity)

    @Query("DELETE FROM voice_memos WHERE id = :id")
    suspend fun deleteVoiceMemo(id: Long)

    // Place / Wi-Fi Triggers
    @Query("SELECT * FROM place_triggers ORDER BY createdAt DESC")
    fun observePlaceTriggers(): Flow<List<PlaceTriggerEntity>>

    @Query("SELECT * FROM place_triggers ORDER BY createdAt DESC")
    suspend fun getAllPlaceTriggers(): List<PlaceTriggerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaceTrigger(trigger: PlaceTriggerEntity): Long

    @Update
    suspend fun updatePlaceTrigger(trigger: PlaceTriggerEntity)

    @Query("DELETE FROM place_triggers WHERE id = :id")
    suspend fun deletePlaceTrigger(id: Long)
}
