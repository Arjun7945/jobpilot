package com.jobpilot

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** [fingerprint] is unique so the same opening found on two sites is stored once. */
@Entity(tableName = "jobs", indices = [Index("fingerprint", unique = true)])
data class JobEntity(
    @PrimaryKey val id: String,
    val source: Source,
    val title: String,
    val company: String,
    val location: String,
    val url: String,
    val applyType: ApplyType,
    val postedAt: Long,
    val salary: String,
    val snippet: String,
    val expMin: Int?,
    val expMax: Int?,
    val fingerprint: String,
    val foundAt: Long,
    val status: JobStatus = JobStatus.NEW,
    val statusAt: Long? = null,
    /** The text of the job's own page. Empty until it was read. */
    @ColumnInfo(defaultValue = "") val description: String = "",
    /** When the job's page was opened to read it, even if that did not work, so it is not tried again and again. */
    val readAt: Long? = null,
) {
    fun toJob() = ParsedJob(
        source, id, title, company, location, url, applyType, postedAt, salary, snippet,
        expMin?.let { Experience(it, expMax) }, description,
    )

    companion object {
        fun of(job: ParsedJob, now: Long) = JobEntity(
            id = "${job.source}:${job.key}", source = job.source, title = job.title, company = job.company,
            location = job.location, url = job.url, applyType = job.applyType, postedAt = job.postedAt,
            salary = job.salary, snippet = job.snippet, expMin = job.experience?.min, expMax = job.experience?.max,
            fingerprint = listOf(job.title, job.company, job.location.substringBefore(","))
                .joinToString("|") { TextMatch.words(it).joinToString(" ") },
            foundAt = now,
        )
    }
}

@Entity(tableName = "seen_emails")
data class SeenEmail(@PrimaryKey val messageId: String, val seenAt: Long)

enum class ApplyMode {
    /** JobPilot applied by itself, up to version 2.2. */
    AUTO,

    /** The user applied. */
    MANUAL,
}

/** What happened to a job. A round gives only [APPLIED] and [SKIPPED]; the others are in the history of older versions. */
enum class Outcome { APPLIED, CHECK, NEEDS_ANSWER, FAILED, SKIPPED, WEBSITE_ONLY, ALREADY, GONE, PRACTISED, NOT_A_FIT, UNCLEAR, READ }

/** An answer that an older version put into a form. */
@Serializable
data class CustomAnswer(val question: String, val answer: String)

/** What happened to one job. Kept even after the job itself is cleaned up. */
@Entity(tableName = "applications")
data class JobApplication(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: String,
    val source: Source,
    val title: String,
    val company: String,
    val url: String,
    val at: Long,
    val outcome: Outcome,
    val mode: ApplyMode,
    /** What an older version put into the form. */
    val answers: List<CustomAnswer> = emptyList(),
)

class Converters {
    @TypeConverter
    fun toText(answers: List<CustomAnswer>): String = Json.encodeToString(answers)

    @TypeConverter
    fun toAnswers(text: String): List<CustomAnswer> = Json.decodeFromString(text)
}

@Dao
abstract class JobDao {
    @Query("SELECT * FROM jobs ORDER BY postedAt DESC, foundAt DESC")
    abstract fun all(): Flow<List<JobEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertJobs(jobs: List<JobEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertSeen(email: SeenEmail)

    @Query("SELECT messageId FROM seen_emails")
    abstract suspend fun seenIds(): List<String>

    @Query("UPDATE jobs SET status = :status, statusAt = :at WHERE id = :id")
    abstract suspend fun setStatus(id: String, status: JobStatus, at: Long)

    @Insert
    protected abstract suspend fun addApplication(application: JobApplication)

    @Query("SELECT * FROM applications ORDER BY at DESC, id DESC LIMIT 500")
    abstract fun applications(): Flow<List<JobApplication>>

    @Query("UPDATE applications SET outcome = :outcome WHERE id = :id")
    abstract suspend fun setOutcome(id: Long, outcome: Outcome)

    @Query("SELECT * FROM applications WHERE jobId = :jobId ORDER BY at DESC, id DESC LIMIT 1")
    protected abstract suspend fun lastApplication(jobId: String): JobApplication?

    /** The user's answer for a job they went through in a round. */
    @Transaction
    open suspend fun answered(job: PickedJob, answer: Answer, at: Long) {
        setStatus(job.id, statusFor(answer), at)
        addApplication(entry(job, answer, at))
    }

    /** The user changes an answer, or says on the Jobs page whether they applied. The latest entry is corrected, or one is added. */
    @Transaction
    open suspend fun corrected(job: PickedJob, answer: Answer, at: Long) {
        setStatus(job.id, statusFor(answer), at)
        val last = lastApplication(job.id)
        if (last != null) setOutcome(last.id, outcomeFor(answer)) else addApplication(entry(job, answer, at))
    }

    /** The user did not apply after all: the job is open again, and the history no longer says it was sent. */
    @Transaction
    open suspend fun reopened(jobId: String, at: Long) {
        setStatus(jobId, JobStatus.NEW, at)
        lastApplication(jobId)?.takeIf { it.outcome == Outcome.APPLIED }?.let { setOutcome(it.id, Outcome.SKIPPED) }
    }

    /** Takes back a skip. A job that was applied to or hidden since stays as it is. */
    @Query("UPDATE jobs SET status = 'NEW', statusAt = :at WHERE id = :jobId AND status = 'SKIPPED'")
    abstract suspend fun putBack(jobId: String, at: Long): Int

    private fun statusFor(answer: Answer) = if (answer == Answer.APPLIED) JobStatus.APPLIED else JobStatus.SKIPPED

    private fun outcomeFor(answer: Answer) = if (answer == Answer.APPLIED) Outcome.APPLIED else Outcome.SKIPPED

    private fun entry(job: PickedJob, answer: Answer, at: Long) = JobApplication(
        jobId = job.id, source = job.source, title = job.title, company = job.company, url = job.url, at = at, outcome = outcomeFor(answer), mode = ApplyMode.MANUAL,
    )

    @Query("DELETE FROM jobs WHERE status NOT IN ('APPLIED', 'CHECK', 'SKIPPED') AND foundAt < :before")
    abstract suspend fun deleteOldJobs(before: Long)

    /** Jobs the user applied to, has to check, skipped or hid stay: they must not come up again. */
    @Query("DELETE FROM jobs WHERE status = 'NEW'")
    protected abstract suspend fun deleteFoundJobs()

    @Query("DELETE FROM seen_emails")
    protected abstract suspend fun deleteSeen()

    @Query("DELETE FROM jobs")
    protected abstract suspend fun deleteAllJobs()

    @Query("DELETE FROM applications")
    protected abstract suspend fun deleteHistory()

    /** Forgets the jobs found so far and which emails were read, so the next hunt starts over. With [everything], the jobs applied to and the history go too. */
    @Transaction
    open suspend fun startFresh(everything: Boolean) {
        if (everything) {
            deleteAllJobs()
            deleteHistory()
        } else {
            deleteFoundJobs()
        }
        deleteSeen()
    }

    @Query("UPDATE jobs SET description = :text, readAt = :at WHERE id = :id")
    abstract suspend fun setDescription(id: String, text: String, at: Long)

    @Query("UPDATE jobs SET readAt = :at WHERE id = :id")
    abstract suspend fun setTried(id: String, at: Long)

    @Query("DELETE FROM seen_emails WHERE seenAt < :before")
    abstract suspend fun deleteOldSeen(before: Long)

    /** Saves an email's jobs and marks it read together, so a crash never loses jobs. Returns the new ones. */
    @Transaction
    open suspend fun saveEmail(email: SeenEmail, jobs: List<JobEntity>): List<JobEntity> {
        val rows = insertJobs(jobs)
        insertSeen(email)
        return jobs.filterIndexed { i, _ -> rows[i] != -1L }
    }
}

@Database(entities = [JobEntity::class, SeenEmail::class, JobApplication::class], version = 4, exportSchema = false)
@TypeConverters(Converters::class)
abstract class JobDb : RoomDatabase() {
    abstract fun jobs(): JobDao

    companion object {
        /** Jobs that an older version turned down by itself are open again: from now on the user decides. */
        val REOPEN_UNFIT = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("UPDATE jobs SET status = 'NEW', statusAt = NULL WHERE status = 'UNFIT'")
        }

        /** Adds the place for a job's full text and leaves everything else as it is. */
        val ADD_DESCRIPTIONS = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `jobs` ADD COLUMN `description` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `jobs` ADD COLUMN `readAt` INTEGER")
            }
        }

        /** Adds the history table and leaves everything else as it is. */
        val ADD_APPLICATIONS = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
                "CREATE TABLE IF NOT EXISTS `applications` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` TEXT NOT NULL, " +
                    "`source` TEXT NOT NULL, `title` TEXT NOT NULL, `company` TEXT NOT NULL, `url` TEXT NOT NULL, `at` INTEGER NOT NULL, " +
                    "`outcome` TEXT NOT NULL, `mode` TEXT NOT NULL, `answers` TEXT NOT NULL)",
            )
        }
    }
}
