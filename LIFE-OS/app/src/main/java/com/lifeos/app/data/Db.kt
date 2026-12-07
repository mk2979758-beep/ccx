package com.lifeos.app.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val targetAt: Long,
    val priority: Int = 2,
    /** One milestone per line. A leading "[x] " marks it as done. */
    val milestones: String = "",
    val progress: Int = 0,
    val reminderMin: Int = 0,
    /** ACTIVE, PAUSED or DONE */
    val status: String = "ACTIVE",
    val completedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity
data class TaskItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val title: String,
    val skillId: Long? = null,
    val startMin: Int,
    val durationMin: Int,
    val priority: Int = 2,
    /** TODO, DONE or MISSED */
    val status: String = "TODO",
    val isBreak: Boolean = false
)

@Entity
data class FocusSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val plannedMin: Int,
    val actualMin: Int,
    val label: String,
    val skillId: Long? = null,
    val completed: Boolean
)

@Entity
data class Skill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val dailyMin: Int = 30,
    val targetHours: Int = 0,
    val builtIn: Boolean = false
)

@Entity
data class Practice(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val skillId: Long,
    val taskId: Long? = null,
    val date: String,
    val minutes: Int,
    val note: String = "",
    val at: Long = System.currentTimeMillis()
)

@Entity
data class Habit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val slot: String = "Anytime",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(indices = [Index(value = ["habitId", "date"], unique = true)])
data class HabitLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val habitId: Long,
    val date: String
)

@Entity
data class Flashcard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val front: String,
    val back: String,
    val skillId: Long? = null
)

@Entity
data class DailySnap(
    @PrimaryKey val date: String,
    val totalMs: Long,
    val productiveMs: Long,
    val distractionMs: Long
)

data class SkillTotal(val skillId: Long, val minutes: Int)

@Dao
interface AppDao {
    // Goals
    @Query("SELECT * FROM Goal ORDER BY targetAt") fun goals(): Flow<List<Goal>>
    @Insert suspend fun insertGoal(g: Goal): Long
    @Update suspend fun updateGoal(g: Goal)
    @Delete suspend fun deleteGoal(g: Goal)

    // Timetable
    @Query("SELECT * FROM TaskItem WHERE date = :d ORDER BY startMin") fun tasks(d: String): Flow<List<TaskItem>>
    @Query("SELECT * FROM TaskItem WHERE date = :d ORDER BY startMin") suspend fun tasksOnce(d: String): List<TaskItem>
    @Query("SELECT * FROM TaskItem WHERE date BETWEEN :a AND :b") fun tasksBetween(a: String, b: String): Flow<List<TaskItem>>
    @Query("SELECT * FROM TaskItem WHERE date >= :a AND isBreak = 0 AND status IN ('DONE','MISSED')") suspend fun history(a: String): List<TaskItem>
    @Insert suspend fun insertTask(t: TaskItem): Long
    @Insert suspend fun insertTasks(t: List<TaskItem>)
    @Update suspend fun updateTask(t: TaskItem)
    @Update suspend fun updateTasks(t: List<TaskItem>)
    @Delete suspend fun deleteTask(t: TaskItem)
    @Query("DELETE FROM TaskItem WHERE date = :d AND status = 'TODO'") suspend fun clearTodo(d: String)

    // Focus sessions
    @Insert suspend fun insertSession(s: FocusSession)
    @Query("SELECT * FROM FocusSession ORDER BY startedAt DESC LIMIT 100") fun sessions(): Flow<List<FocusSession>>
    @Query("SELECT * FROM FocusSession WHERE startedAt BETWEEN :a AND :b") fun sessionsBetween(a: Long, b: Long): Flow<List<FocusSession>>

    // Skills & practice
    @Query("SELECT * FROM Skill ORDER BY builtIn DESC, id") fun skills(): Flow<List<Skill>>
    @Query("SELECT * FROM Skill ORDER BY builtIn DESC, id") suspend fun skillsOnce(): List<Skill>
    @Insert suspend fun insertSkill(s: Skill): Long
    @Update suspend fun updateSkill(s: Skill)
    @Delete suspend fun deleteSkill(s: Skill)
    @Insert suspend fun insertPractice(p: Practice): Long
    @Query("SELECT skillId, SUM(minutes) AS minutes FROM Practice GROUP BY skillId") fun totals(): Flow<List<SkillTotal>>
    @Query("SELECT * FROM Practice WHERE date >= :d ORDER BY at DESC") fun practiceSince(d: String): Flow<List<Practice>>
    @Query("SELECT * FROM Practice WHERE date BETWEEN :a AND :b") fun practiceBetween(a: String, b: String): Flow<List<Practice>>
    @Query("SELECT * FROM Practice WHERE date >= :d") suspend fun practiceOnce(d: String): List<Practice>
    @Query("DELETE FROM Practice WHERE taskId = :t") suspend fun deletePracticeForTask(t: Long)
    @Query("DELETE FROM Practice WHERE skillId = :s") suspend fun deletePracticeForSkill(s: Long)

    // Habits
    @Query("SELECT * FROM Habit ORDER BY id") fun habits(): Flow<List<Habit>>
    @Insert suspend fun insertHabit(h: Habit): Long
    @Delete suspend fun deleteHabit(h: Habit)
    @Query("SELECT * FROM HabitLog WHERE date >= :d") fun logsSince(d: String): Flow<List<HabitLog>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertLog(l: HabitLog)
    @Query("DELETE FROM HabitLog WHERE habitId = :h AND date = :d") suspend fun deleteLog(h: Long, d: String)
    @Query("DELETE FROM HabitLog WHERE habitId = :h") suspend fun deleteLogsFor(h: Long)

    // Flashcards
    @Query("SELECT * FROM Flashcard ORDER BY id DESC") fun cards(): Flow<List<Flashcard>>
    @Query("SELECT * FROM Flashcard") suspend fun cardsOnce(): List<Flashcard>
    @Insert suspend fun insertCards(c: List<Flashcard>)
    @Delete suspend fun deleteCard(c: Flashcard)

    // Usage snapshots (so history survives Android's short usage-stats retention)
    @Query("SELECT * FROM DailySnap") suspend fun snapsOnce(): List<DailySnap>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertSnap(s: DailySnap)
}

@Database(
    entities = [Goal::class, TaskItem::class, FocusSession::class, Skill::class, Practice::class,
        Habit::class, HabitLog::class, Flashcard::class, DailySnap::class],
    version = 1, exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        const val NAME = "lifeos.db"
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, NAME).build().also { inst = it }
        }
        fun close() { synchronized(this) { inst?.close(); inst = null } }
    }
}

// ---- helpers -------------------------------------------------------------

fun Goal.items(): List<Pair<Boolean, String>> = milestones.lines().filter { it.isNotBlank() }.map {
    if (it.startsWith("[x] ")) true to it.removePrefix("[x] ") else false to it
}

fun Goal.percent(): Int {
    val m = items()
    return if (m.isEmpty()) progress.coerceIn(0, 100) else (m.count { it.first } * 100f / m.size).toInt()
}

fun Goal.withToggled(index: Int): Goal {
    val m = items().toMutableList()
    if (index !in m.indices) return this
    m[index] = !m[index].first to m[index].second
    return copy(milestones = m.joinToString("\n") { (d, t) -> if (d) "[x] $t" else t })
}
