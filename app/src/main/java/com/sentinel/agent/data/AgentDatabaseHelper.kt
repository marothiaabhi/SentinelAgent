package com.sentinel.agent.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.sentinel.agent.core.CommandHistoryRecord
import com.sentinel.agent.core.ExecutionLogEntry
import com.sentinel.agent.core.LogLevel
import com.sentinel.agent.core.SavedWorkflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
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
        seedDefaultWorkflows(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive migrations go here for future schema versions.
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

    companion object {
        private const val DB_NAME = "sentinel_agent.db"
        private const val DB_VERSION = 1
        private const val MAX_IN_MEMORY_LOGS = 250
        private const val MAX_DB_LOGS = 2000
    }
}
