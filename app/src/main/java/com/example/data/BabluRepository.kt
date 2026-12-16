package com.example.data

import android.content.Context
import androidx.room.Room
import com.example.brain.ApiKeyClassifier
import com.example.data.local.ApiKeyVault
import com.example.data.local.AssistantNameStore
import com.example.data.local.AuditLogEntity
import com.example.data.local.BabluDatabase
import com.example.data.local.ChatMessageEntity
import com.example.data.local.FamilyMemberEntity
import com.example.data.local.LocationRuleEntity
import com.example.data.local.ModelTokenSummary
import com.example.data.local.ProviderTokenSummary
import com.example.data.local.ScheduledTaskEntity
import com.example.data.local.TokenUsageEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Calendar

class BabluRepository(context: Context) {

    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: BabluDatabase = Room.databaseBuilder(
        appContext,
        BabluDatabase::class.java,
        "bablu_assistant.db"
    ).fallbackToDestructiveMigration().build()

    val nameStore = AssistantNameStore(appContext)
    val keyVault = ApiKeyVault(appContext)

    init {
        ioScope.launch {
            seedDefaultsIfEmpty()
        }
    }

    private suspend fun seedDefaultsIfEmpty() {
        database.locationRuleDao().insertAllIgnore(
            listOf(
                LocationRuleEntity(
                    id = "rule_home",
                    name = "Ghar",
                    modeKey = "home",
                    latitude = 19.0760,
                    longitude = 72.8777,
                    radiusMeters = 150,
                    timeWindow = "All day",
                    dndOn = false,
                    rejectCallsAutoReply = false,
                    silenceNotifications = false,
                    volumePercent = 80,
                    isActive = true
                ),
                LocationRuleEntity(
                    id = "rule_masjid",
                    name = "Masjid",
                    modeKey = "masjid",
                    latitude = 19.0785,
                    longitude = 72.8801,
                    radiusMeters = 80,
                    timeWindow = "Prayer times",
                    dndOn = true,
                    rejectCallsAutoReply = true,
                    silenceNotifications = true,
                    volumePercent = 0,
                    isActive = false
                ),
                LocationRuleEntity(
                    id = "rule_office",
                    name = "Office",
                    modeKey = "office",
                    latitude = 19.1136,
                    longitude = 72.8697,
                    radiusMeters = 200,
                    timeWindow = "09:30 - 18:30",
                    dndOn = false,
                    rejectCallsAutoReply = false,
                    silenceNotifications = true,
                    volumePercent = 35,
                    isActive = false
                )
            )
        )
        database.familyMemberDao().insertAllIgnore(
            listOf(
                FamilyMemberEntity(
                    id = 1,
                    name = "Boss (Owner)",
                    roleKey = "owner",
                    relation = "Primary Owner",
                    phoneHint = "Full access + Terminal"
                ),
                FamilyMemberEntity(
                    id = 2,
                    name = "Ammi",
                    roleKey = "family",
                    relation = "Mother",
                    phoneHint = "Calls, reminders & Q&A"
                ),
                FamilyMemberEntity(
                    id = 3,
                    name = "Guest",
                    roleKey = "guest",
                    relation = "Visitor",
                    phoneHint = "Chat only, no phone tools"
                )
            )
        )
        database.scheduledTaskDao().insertAllIgnore(
            listOf(
                ScheduledTaskEntity(
                    id = 1,
                    title = "Morning Briefing & Schedule",
                    commandText = "Daily summary, location mode & token status",
                    hour = 7,
                    minute = 30,
                    enabled = true
                )
            )
        )
    }

    fun observeMessages(): Flow<List<ChatMessageEntity>> = database.chatDao().observeMessages()

    suspend fun insertMessage(msg: ChatMessageEntity): Long = database.chatDao().insert(msg)

    suspend fun updateToolStatus(id: Long, status: String, content: String) =
        database.chatDao().updateToolStatus(id, status, content)

    suspend fun deleteMessage(id: Long) = database.chatDao().deleteById(id)

    suspend fun clearChat() = database.chatDao().clearAll()

    fun observeMonthlyTokens(): Flow<Long> = database.tokenUsageDao().observeTokensSince(monthStartMs())

    fun observeTodayTokens(): Flow<Long> = database.tokenUsageDao().observeTokensSince(dayStartMs())

    fun observeMonthlyCostUsd(): Flow<Double> = database.tokenUsageDao().observeCostSince(monthStartMs())

    fun observeMonthlyProviderBreakdown(): Flow<List<ProviderTokenSummary>> =
        database.tokenUsageDao().observeProviderBreakdownSince(monthStartMs())

    fun observeMonthlyModelBreakdown(): Flow<List<ModelTokenSummary>> =
        database.tokenUsageDao().observeModelBreakdownSince(monthStartMs())

    fun observeRecentTokenUsage(limit: Int = 25): Flow<List<TokenUsageEntity>> =
        database.tokenUsageDao().observeRecentUsage(limit)

    suspend fun recordTokenUsage(
        provider: String,
        model: String,
        inputTokens: Int,
        outputTokens: Int,
        costPer1kUsd: Double? = null
    ) {
        val usd = if (costPer1kUsd != null) {
            val total = (inputTokens + outputTokens).coerceAtLeast(0)
            (total / 1000.0) * costPer1kUsd
        } else {
            ApiKeyClassifier.estimateCostUsd(provider, model, inputTokens, outputTokens)
        }
        database.tokenUsageDao().insert(
            TokenUsageEntity(
                provider = provider,
                model = model,
                inputTokens = inputTokens,
                outputTokens = outputTokens,
                estimatedUsd = usd
            )
        )
    }

    fun observeAuditLogs(): Flow<List<AuditLogEntity>> = database.auditLogDao().observeRecent()

    fun observeTodayCommandsCount(): Flow<Int> = database.auditLogDao().observeSuccessCountSince(dayStartMs())

    fun observeTodayCallsCount(): Flow<Int> =
        database.auditLogDao().observeActionCountSince(dayStartMs(), "call_contact")

    fun observeTodayMessagesCount(): Flow<Int> =
        database.auditLogDao().observeActionCountSince(dayStartMs(), "send_sms")

    suspend fun recordAudit(
        action: String,
        target: String,
        details: String,
        status: String,
        speakerRole: String,
        speakerName: String
    ) {
        database.auditLogDao().insert(
            AuditLogEntity(
                action = action,
                target = target,
                details = details,
                status = status,
                speakerRole = speakerRole,
                speakerName = speakerName
            )
        )
    }

    fun observeRules(): Flow<List<LocationRuleEntity>> = database.locationRuleDao().observeRules()

    suspend fun upsertRule(rule: LocationRuleEntity) = database.locationRuleDao().upsert(rule)

    suspend fun deleteRule(id: String) = database.locationRuleDao().deleteById(id)

    fun observeFamilyMembers(): Flow<List<FamilyMemberEntity>> = database.familyMemberDao().observeMembers()

    suspend fun addFamilyMember(member: FamilyMemberEntity) = database.familyMemberDao().insert(member)

    suspend fun deleteFamilyMember(id: Long) = database.familyMemberDao().deleteById(id)

    fun observeScheduledTasks(): Flow<List<ScheduledTaskEntity>> = database.scheduledTaskDao().observeAll()

    suspend fun upsertScheduledTask(task: ScheduledTaskEntity) = database.scheduledTaskDao().upsert(task)

    suspend fun deleteScheduledTask(id: Long) = database.scheduledTaskDao().deleteById(id)

    suspend fun clearUsageAndAudit() {
        database.tokenUsageDao().clearAll()
        database.auditLogDao().clearAll()
    }

    private fun dayStartMs(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun monthStartMs(): Long = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
