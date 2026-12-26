package com.example.automation.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.automation.model.AutomationTask
import com.example.automation.model.ExecutionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

@Entity(tableName = "automation_tasks")
data class AutomationTaskEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isActive: Boolean,
    val taskJson: String,
    val updatedAt: Long,
)

@Entity(tableName = "execution_logs")
data class ExecutionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: String,
    val taskName: String,
    val timestamp: Long,
    val status: ExecutionStatus,
    val durationMillis: Long,
    val output: String,
)

class DatabaseConverters {
    private val json = Json { encodeDefaults = true; classDiscriminator = "type" }

    @TypeConverter
    fun encodeStatus(value: ExecutionStatus): String = value.name

    @TypeConverter
    fun decodeStatus(value: String): ExecutionStatus = ExecutionStatus.valueOf(value)

    @TypeConverter
    fun encodeTask(value: AutomationTask): String = json.encodeToString(AutomationTask.serializer(), value)

    @TypeConverter
    fun decodeTask(value: String): AutomationTask = json.decodeFromString(AutomationTask.serializer(), value)
}

@Dao
interface AutomationDao {
    @Query("SELECT * FROM automation_tasks ORDER BY updatedAt DESC")
    fun observeTasks(): Flow<List<AutomationTaskEntity>>

    @Query("SELECT * FROM automation_tasks WHERE id = :id LIMIT 1")
    suspend fun findTask(id: String): AutomationTaskEntity?

    @Query("SELECT * FROM automation_tasks WHERE isActive = 1")
    suspend fun activeTasks(): List<AutomationTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveTask(task: AutomationTaskEntity)

    @Query("DELETE FROM automation_tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    @Insert
    suspend fun addLog(log: ExecutionLogEntity)

    @Query("SELECT * FROM execution_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeLogs(): Flow<List<ExecutionLogEntity>>

    @Query("SELECT * FROM execution_logs WHERE taskId = :taskId ORDER BY timestamp DESC LIMIT 20")
    fun observeLogsForTask(taskId: String): Flow<List<ExecutionLogEntity>>
}

@Database(
    entities = [AutomationTaskEntity::class, ExecutionLogEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(DatabaseConverters::class)
abstract class AutomationDatabase : RoomDatabase() {
    abstract fun automationDao(): AutomationDao

    companion object {
        @Volatile private var instance: AutomationDatabase? = null

        fun get(context: Context): AutomationDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AutomationDatabase::class.java,
                "flowpilot.db",
            ).build().also { instance = it }
        }
    }
}

fun AutomationTaskEntity.toTask(): AutomationTask =
    DatabaseConverters().decodeTask(taskJson)
