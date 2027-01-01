package com.sentinel.agent.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.sentinel.agent.core.AgentStep
import com.sentinel.agent.core.ChatMessage
import com.sentinel.agent.core.ChatRole
import com.sentinel.agent.core.ChatThread
import com.sentinel.agent.core.CommandHistoryRecord
import com.sentinel.agent.core.ExecutionLogEntry
import com.sentinel.agent.core.LogLevel
import com.sentinel.agent.core.SavedWorkflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Production SQLite persistence layer for command history, audit logs, and saved workflows.
 * Keeps APK lightweight with zero annotation-processor overhead.
 */
class AgentDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val _history = MutableStateFlow<List<CommandHistoryRecord>>(emptyList())
    val history: StateFlow<List<CommandHistoryRecord>> = _history.asStateFlow()

    private val _logs = MutableStateFlow<List<ExecutionLogEntry>>(emptyList())
    val logs: StateFlow<List<ExecutionLogEntry>> = _logs.asStateFlow()

    private val _workflows = MutableStateFlow<List<SavedWorkflow>>(emptyList())
    val workflows: StateFlow<List<SavedWorkflow>> = _workflows.asStateFlow()

    private val _chatThreads = MutableStateFlow<List<ChatThread>>(emptyList())
    val chatThreads: StateFlow<List<ChatThread>> = _chatThreads.asStateFlow()

    private val jsonCodec = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE command_history (
                id TEXT PRIMARY KEY,
                goal TEXT NOT NULL,
                planner_used TEXT NOT NULL,
                status TEXT NOT NULL,
                step_count INTEGER NOT NULL,
                succeeded_count INTEGER NOT NULL,
                duration_ms INTEGER NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                summary TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE execution_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp_ms INTEGER NOT NULL,
                run_id TEXT NOT NULL,
                level TEXT NOT NULL,
                tag TEXT NOT NULL,
                message TEXT NOT NULL,
                package_name TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_logs_ts ON execution_logs(timestamp_ms DESC)")
        db.execSQL("CREATE INDEX idx_logs_run ON execution_logs(run_id)")

        db.execSQL(
            """
            CREATE TABLE saved_workflows (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                description TEXT NOT NULL,
                command_chain TEXT NOT NULL,
                category TEXT NOT NULL,
                run_count INTEGER NOT NULL,
                created_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        createChatTables(db)
        seedDefaultWorkflows(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createChatTables(db)
        }
    }

    private fun createChatTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chat_threads (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL,
                message_count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chat_messages (
                id TEXT PRIMARY KEY,
                thread_id TEXT NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                model_tag TEXT NOT NULL DEFAULT '',
                run_id TEXT NOT NULL DEFAULT '',
                steps_json TEXT NOT NULL DEFAULT '[]',
                attached_package TEXT NOT NULL DEFAULT '',
                is_error INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_chat_msg_thread ON chat_messages(thread_id, timestamp_ms ASC)")
    }

    private fun seedDefaultWorkflows(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        val defaults = listOf(
            SavedWorkflow(
                id = "wf-focus",
                name = "Focus Mode",
                description = "Silence ringer, lower brightness to 25%, and return home",
                commandChain = "set ringer to silent, then set brightness to 25%, then go home",
                category = "System",
                createdAtMs = now
            ),
            SavedWorkflow(
                id = "wf-battery",
                name = "Battery Saver Chain",
                description = "Dim screen, turn off flashlight, and open Battery Saver settings",
                commandChain = "set brightness to 20%, then turn off flashlight, then open battery saver settings",
                category = "Power",
                createdAtMs = now - 1
            ),
            SavedWorkflow(
                id = "wf-connectivity",
                name = "Quick Connectivity Check",
                description = "Open the Wi-Fi panel and check available networks",
                commandChain = "open wifi settings, then wait 2 seconds",
                category = "Network",
                createdAtMs = now - 2
            ),
            SavedWorkflow(
                id = "wf-settings-search",
                name = "Settings Deep Dive",
                description = "Launch Settings, scroll down, and inspect Display options",
                commandChain = "open Settings, then wait 1 second, then scroll down, then tap Display",
                category = "Cross-App",
                createdAtMs = now - 3
            ),
            SavedWorkflow(
                id = "wf-morning",
                name = "Morning Boost",
                description = "Set media volume to 60%, brightness to 70%, and open Chrome",
                commandChain = "set media volume to 60%, then set brightness to 70%, then open Chrome",
                category = "Routine",
                createdAtMs = now - 4
            )
        )
        defaults.forEach { wf ->
            val values = ContentValues().apply {
                put("id", wf.id)
                put("name", wf.name)
                put("description", wf.description)
                put("command_chain", wf.commandChain)
                put("category", wf.category)
                put("run_count", wf.runCount)
                put("created_at_ms", wf.createdAtMs)
            }
            db.insertWithOnConflict("saved_workflows", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    suspend fun refreshAll() = withContext(Dispatchers.IO) {
        _history.value = queryHistory()
        _logs.value = queryLogs(MAX_IN_MEMORY_LOGS)
        _workflows.value = queryWorkflows()
        _chatThreads.value = queryChatThreads()
    }

    suspend fun insertHistory(record: CommandHistoryRecord) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("id", record.id)
            put("goal", record.goal)
            put("planner_used", record.plannerUsed)
            put("status", record.status)
            put("step_count", record.stepCount)
            put("succeeded_count", record.succeededCount)
            put("duration_ms", record.durationMs)
            put("timestamp_ms", record.timestampMs)
            put("summary", record.summary)
        }
        writableDatabase.insertWithOnConflict("command_history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        _history.value = queryHistory()
    }

    suspend fun deleteHistory(id: String) = withContext(Dispatchers.IO) {
        writableDatabase.delete("command_history", "id = ?", arrayOf(id))
        _history.value = queryHistory()
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        writableDatabase.delete("command_history", null, null)
        _history.value = emptyList()
    }

    suspend fun appendLog(entry: ExecutionLogEntry) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("timestamp_ms", entry.timestampMs)
            put("run_id", entry.runId)
            put("level", entry.level.name)
            put("tag", entry.tag)
            put("message", entry.message)
            put("package_name", entry.packageName)
        }
        val rowId = writableDatabase.insert("execution_logs", null, cv)
        // Trim table periodically so storage stays bounded.
        if (rowId % 200L == 0L) {
            writableDatabase.execSQL(
                "DELETE FROM execution_logs WHERE id NOT IN (SELECT id FROM execution_logs ORDER BY id DESC LIMIT $MAX_DB_LOGS)"
            )
        }
        val persisted = entry.copy(id = rowId)
        _logs.value = (listOf(persisted) + _logs.value).take(MAX_IN_MEMORY_LOGS)
    }

    suspend fun clearLogs() = withContext(Dispatchers.IO) {
        writableDatabase.delete("execution_logs", null, null)
        _logs.value = emptyList()
    }

    suspend fun saveWorkflow(workflow: SavedWorkflow) = withContext(Dispatchers.IO) {
        val wf = if (workflow.id.isBlank()) workflow.copy(id = "wf-${UUID.randomUUID()}") else workflow
        val cv = ContentValues().apply {
            put("id", wf.id)
            put("name", wf.name.trim())
            put("description", wf.description.trim())
            put("command_chain", wf.commandChain.trim())
            put("category", wf.category.trim().ifBlank { "General" })
            put("run_count", wf.runCount)
            put("created_at_ms", wf.createdAtMs)
        }
        writableDatabase.insertWithOnConflict("saved_workflows", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        _workflows.value = queryWorkflows()
    }

    suspend fun incrementWorkflowRunCount(id: String) = withContext(Dispatchers.IO) {
        writableDatabase.execSQL(
            "UPDATE saved_workflows SET run_count = run_count + 1 WHERE id = ?",
            arrayOf(id)
        )
        _workflows.value = queryWorkflows()
    }

    suspend fun deleteWorkflow(id: String) = withContext(Dispatchers.IO) {
        writableDatabase.delete("saved_workflows", "id = ?", arrayOf(id))
        _workflows.value = queryWorkflows()
    }

    private fun queryHistory(): List<CommandHistoryRecord> {
        val out = mutableListOf<CommandHistoryRecord>()
        readableDatabase.rawQuery(
            "SELECT id, goal, planner_used, status, step_count, succeeded_count, duration_ms, timestamp_ms, summary " +
                "FROM command_history ORDER BY timestamp_ms DESC LIMIT 100",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    CommandHistoryRecord(
                        id = c.getString(0),
                        goal = c.getString(1),
                        plannerUsed = c.getString(2),
                        status = c.getString(3),
                        stepCount = c.getInt(4),
                        succeededCount = c.getInt(5),
                        durationMs = c.getLong(6),
                        timestampMs = c.getLong(7),
                        summary = c.getString(8)
                    )
                )
            }
        }
        return out
    }

    private fun queryLogs(limit: Int): List<ExecutionLogEntry> {
        val out = mutableListOf<ExecutionLogEntry>()
        readableDatabase.rawQuery(
            "SELECT id, timestamp_ms, run_id, level, tag, message, package_name " +
                "FROM execution_logs ORDER BY id DESC LIMIT $limit",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val level = runCatching { LogLevel.valueOf(c.getString(3)) }.getOrDefault(LogLevel.INFO)
                out.add(
                    ExecutionLogEntry(
                        id = c.getLong(0),
                        timestampMs = c.getLong(1),
                        runId = c.getString(2),
                        level = level,
                        tag = c.getString(4),
                        message = c.getString(5),
                        packageName = c.getString(6)
                    )
                )
            }
        }
        return out
    }

    private fun queryWorkflows(): List<SavedWorkflow> {
        val out = mutableListOf<SavedWorkflow>()
        readableDatabase.rawQuery(
            "SELECT id, name, description, command_chain, category, run_count, created_at_ms " +
                "FROM saved_workflows ORDER BY run_count DESC, created_at_ms DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    SavedWorkflow(
                        id = c.getString(0),
                        name = c.getString(1),
                        description = c.getString(2),
                        commandChain = c.getString(3),
                        category = c.getString(4),
                        runCount = c.getInt(5),
                        createdAtMs = c.getLong(6)
                    )
                )
            }
        }
        return out
    }

    suspend fun createChatThread(title: String): ChatThread = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val thread = ChatThread(
            id = "chat-${UUID.randomUUID().toString().take(8)}",
            title = title.trim().take(52).ifBlank { "New Chat" },
            createdAtMs = now,
            updatedAtMs = now,
            messageCount = 0
        )
        val cv = ContentValues().apply {
            put("id", thread.id)
            put("title", thread.title)
            put("created_at_ms", thread.createdAtMs)
            put("updated_at_ms", thread.updatedAtMs)
            put("message_count", 0)
        }
        writableDatabase.insertWithOnConflict("chat_threads", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        _chatThreads.value = queryChatThreads()
        thread
    }

    suspend fun upsertChatMessage(message: ChatMessage) = withContext(Dispatchers.IO) {
        val stepsJson = runCatching { jsonCodec.encodeToString(message.steps) }.getOrDefault("[]")
        val cv = ContentValues().apply {
            put("id", message.id)
            put("thread_id", message.threadId)
            put("role", message.role.name)
            put("content", message.content)
            put("timestamp_ms", message.timestampMs)
            put("model_tag", message.modelTag)
            put("run_id", message.runId)
            put("steps_json", stepsJson)
            put("attached_package", message.attachedPackage)
            put("is_error", if (message.isError) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("chat_messages", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        writableDatabase.execSQL(
            """
            UPDATE chat_threads
            SET updated_at_ms = ?,
                message_count = (SELECT COUNT(*) FROM chat_messages WHERE thread_id = ?)
            WHERE id = ?
            """.trimIndent(),
            arrayOf(message.timestampMs, message.threadId, message.threadId)
        )
        _chatThreads.value = queryChatThreads()
    }

    suspend fun loadChatMessages(threadId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        val out = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, thread_id, role, content, timestamp_ms, model_tag, run_id, steps_json, attached_package, is_error " +
                "FROM chat_messages WHERE thread_id = ? ORDER BY timestamp_ms ASC",
            arrayOf(threadId)
        ).use { c ->
            while (c.moveToNext()) {
                val role = runCatching { ChatRole.valueOf(c.getString(2)) }.getOrDefault(ChatRole.ASSISTANT)
                val steps = runCatching { jsonCodec.decodeFromString<List<AgentStep>>(c.getString(7)) }
                    .getOrDefault(emptyList())
                out.add(
                    ChatMessage(
                        id = c.getString(0),
                        threadId = c.getString(1),
                        role = role,
                        content = c.getString(3),
                        timestampMs = c.getLong(4),
                        modelTag = c.getString(5),
                        runId = c.getString(6),
                        steps = steps,
                        attachedPackage = c.getString(8),
                        isError = c.getInt(9) == 1
                    )
                )
            }
        }
        out
    }

    suspend fun deleteChatThread(threadId: String) = withContext(Dispatchers.IO) {
        writableDatabase.delete("chat_messages", "thread_id = ?", arrayOf(threadId))
        writableDatabase.delete("chat_threads", "id = ?", arrayOf(threadId))
        _chatThreads.value = queryChatThreads()
    }

    private fun queryChatThreads(): List<ChatThread> {
        val out = mutableListOf<ChatThread>()
        readableDatabase.rawQuery(
            "SELECT id, title, created_at_ms, updated_at_ms, message_count " +
                "FROM chat_threads ORDER BY updated_at_ms DESC LIMIT 60",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ChatThread(
                        id = c.getString(0),
                        title = c.getString(1),
                        createdAtMs = c.getLong(2),
                        updatedAtMs = c.getLong(3),
                        messageCount = c.getInt(4)
                    )
                )
            }
        }
        return out
    }

    companion object {
        private const val DB_NAME = "sentinel_agent.db"
        private const val DB_VERSION = 2
        private const val MAX_IN_MEMORY_LOGS = 250
        private const val MAX_DB_LOGS = 2000
    }
}
