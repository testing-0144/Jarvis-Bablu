package com.example.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user", "assistant", "system"
    val content: String,
    val attachmentUri: String? = null,
    val attachmentName: String? = null,
    val toolName: String? = null,
    val toolArgsJson: String? = null,
    val toolPromptText: String? = null,
    val toolStatus: String? = null, // "pending", "confirmed", "cancelled", "executed", "failed"
    val providerUsed: String? = null,
    val modelUsed: String? = null,
    val tokensUsed: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "token_usage")
data class TokenUsageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val provider: String,
    val model: String,
    val inputTokens: Int,
    val outputTokens: Int,
    val estimatedUsd: Double,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val action: String,
    val target: String,
    val details: String,
    val status: String, // "success", "denied", "cancelled", "failed"
    val speakerRole: String,
    val speakerName: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "location_rules")
data class LocationRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val modeKey: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int,
    val timeWindow: String,
    val dndOn: Boolean,
    val rejectCallsAutoReply: Boolean,
    val silenceNotifications: Boolean,
    val volumePercent: Int,
    val isActive: Boolean
)

@Entity(tableName = "family_members")
data class FamilyMemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val roleKey: String, // "owner", "family", "guest"
    val relation: String,
    val phoneHint: String = ""
)

@Entity(tableName = "scheduled_tasks")
data class ScheduledTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val commandText: String,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC, id ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET toolStatus = :status, content = :updatedContent WHERE id = :id")
    suspend fun updateToolStatus(id: Long, status: String, updatedContent: String)

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

data class ProviderTokenSummary(
    val provider: String,
    val totalTokens: Long,
    val totalUsd: Double
)

data class ModelTokenSummary(
    val provider: String,
    val model: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val totalUsd: Double,
    val callCount: Int
)

@Dao
interface TokenUsageDao {
    @Insert
    suspend fun insert(usage: TokenUsageEntity)

    @Query("SELECT COALESCE(SUM(inputTokens + outputTokens), 0) FROM token_usage WHERE timestamp >= :sinceMs")
    fun observeTokensSince(sinceMs: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(estimatedUsd), 0.0) FROM token_usage WHERE timestamp >= :sinceMs")
    fun observeCostSince(sinceMs: Long): Flow<Double>

    @Query("SELECT provider, COALESCE(SUM(inputTokens + outputTokens), 0) AS totalTokens, COALESCE(SUM(estimatedUsd), 0.0) AS totalUsd FROM token_usage WHERE timestamp >= :sinceMs GROUP BY provider ORDER BY totalTokens DESC")
    fun observeProviderBreakdownSince(sinceMs: Long): Flow<List<ProviderTokenSummary>>

    @Query("SELECT provider, model, COALESCE(SUM(inputTokens), 0) AS inputTokens, COALESCE(SUM(outputTokens), 0) AS outputTokens, COALESCE(SUM(inputTokens + outputTokens), 0) AS totalTokens, COALESCE(SUM(estimatedUsd), 0.0) AS totalUsd, COUNT(*) AS callCount FROM token_usage WHERE timestamp >= :sinceMs GROUP BY provider, model ORDER BY totalTokens DESC")
    fun observeModelBreakdownSince(sinceMs: Long): Flow<List<ModelTokenSummary>>

    @Query("SELECT * FROM token_usage ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecentUsage(limit: Int = 25): Flow<List<TokenUsageEntity>>

    @Query("DELETE FROM token_usage")
    suspend fun clearAll()
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Query("SELECT COUNT(*) FROM audit_logs WHERE timestamp >= :sinceMs AND status = 'success'")
    fun observeSuccessCountSince(sinceMs: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM audit_logs WHERE timestamp >= :sinceMs AND action = :action AND status = 'success'")
    fun observeActionCountSince(sinceMs: Long, action: String): Flow<Int>

    @Insert
    suspend fun insert(log: AuditLogEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()
}

@Dao
interface LocationRuleDao {
    @Query("SELECT * FROM location_rules ORDER BY id ASC")
    fun observeRules(): Flow<List<LocationRuleEntity>>

    @Query("SELECT * FROM location_rules WHERE isActive = 1")
    suspend fun getActiveRules(): List<LocationRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: LocationRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(rules: List<LocationRuleEntity>)

    @Update
    suspend fun update(rule: LocationRuleEntity)

    @Query("DELETE FROM location_rules WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface FamilyMemberDao {
    @Query("SELECT * FROM family_members ORDER BY id ASC")
    fun observeMembers(): Flow<List<FamilyMemberEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(member: FamilyMemberEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(members: List<FamilyMemberEntity>)

    @Query("DELETE FROM family_members WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ScheduledTaskDao {
    @Query("SELECT * FROM scheduled_tasks ORDER BY hour ASC, minute ASC")
    fun observeAll(): Flow<List<ScheduledTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: ScheduledTaskEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(tasks: List<ScheduledTaskEntity>)

    @Query("DELETE FROM scheduled_tasks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(
    entities = [
        ChatMessageEntity::class,
        TokenUsageEntity::class,
        AuditLogEntity::class,
        LocationRuleEntity::class,
        FamilyMemberEntity::class,
        ScheduledTaskEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class BabluDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun tokenUsageDao(): TokenUsageDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun locationRuleDao(): LocationRuleDao
    abstract fun familyMemberDao(): FamilyMemberDao
    abstract fun scheduledTaskDao(): ScheduledTaskDao
}
