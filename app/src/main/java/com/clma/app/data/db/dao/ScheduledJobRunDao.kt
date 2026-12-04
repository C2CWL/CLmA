package com.clma.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.clma.app.data.db.entity.ScheduledJobRunEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduledJobRunDao {
    @Query("SELECT * FROM scheduled_job_runs WHERE id = :id")
    suspend fun getById(id: String): ScheduledJobRunEntity?

    @Query("SELECT * FROM scheduled_job_runs WHERE jobId = :jobId ORDER BY startedAtMs DESC LIMIT :limit")
    suspend fun getRecent(jobId: String, limit: Int): List<ScheduledJobRunEntity>

    @Query(
        "SELECT r.* FROM scheduled_job_runs r JOIN scheduled_jobs j ON j.id = r.jobId " +
            "WHERE j.assistantId IN (:owners) AND r.startedAtMs >= :fromMs AND r.startedAtMs < :untilMs " +
            "ORDER BY r.startedAtMs DESC, r.id DESC LIMIT :limit"
    )
    fun observeBotRuns(owners: List<String>, fromMs: Long, untilMs: Long, limit: Int): Flow<List<ScheduledJobRunEntity>>

    @Query(
        "SELECT * FROM scheduled_job_runs WHERE jobId = :jobId AND finishedAtMs >= :since AND finishedAtMs < :until " +
            "AND outcome NOT IN ('awaiting_approval', 'waiting_quota') " +
            "ORDER BY finishedAtMs DESC, startedAtMs DESC LIMIT 1"
    )
    suspend fun lastFinished(jobId: String, since: Long, until: Long): ScheduledJobRunEntity?

    @Query("SELECT * FROM scheduled_job_runs WHERE jobId = :jobId ORDER BY startedAtMs DESC LIMIT :limit")
    fun observeRecent(jobId: String, limit: Int): Flow<List<ScheduledJobRunEntity>>

    @Query("SELECT * FROM scheduled_job_runs WHERE finishedAtMs IS NULL AND startedAtMs < :stalenessMs")
    suspend fun getStranded(stalenessMs: Long): List<ScheduledJobRunEntity>

    @Query(
        "UPDATE scheduled_job_runs SET finishedAtMs = :finishedAtMs, outcome = 'process_killed_replay', " +
            "errorMessage = 'worker terminated mid-execute' WHERE id = :id AND finishedAtMs IS NULL AND startedAtMs < :cutoff"
    )
    suspend fun finishStrandedRecovery(id: String, cutoff: Long, finishedAtMs: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: ScheduledJobRunEntity)

    @Update
    suspend fun update(row: ScheduledJobRunEntity)

    /**
     * Trim history for a single job, retaining the [keep] most-recent successful rows and the
     * [keep] most-recent rows of every other outcome (both by startedAtMs). Runs at the end of
     * every fire so growth stays bounded, at no more than 2 * [keep] rows per job.
     *
     * The success bucket is separate because [countSuccessful] is what max_runs is enforced
     * against. A single newest-N window shared with failures meant a job that failed often
     * pushed its own successes out of history, so countSuccessful undercounted and a job with
     * max_runs set could never reach it and fired forever.
     */
    @Query(
        "DELETE FROM scheduled_job_runs WHERE jobId = :jobId " +
            "AND id NOT IN (SELECT id FROM scheduled_job_runs WHERE jobId = :jobId " +
            "AND outcome = 'success' ORDER BY startedAtMs DESC LIMIT :keep) " +
            "AND id NOT IN (SELECT id FROM scheduled_job_runs WHERE jobId = :jobId " +
            "AND outcome <> 'success' ORDER BY startedAtMs DESC LIMIT :keep) " +
            // A Bot routine run parked on an approval is still open; its row is rewritten
            // with the real outcome when it settles, so it must survive trimming until then.
            "AND outcome NOT IN ('awaiting_approval', 'waiting_quota')"
    )
    suspend fun trim(jobId: String, keep: Int)

    @Query("DELETE FROM scheduled_job_runs WHERE jobId = :jobId")
    suspend fun deleteAllForJob(jobId: String)

    /** Find an attempted fire of this slot, even when newer manual/skip rows exist. */
    @Query(
        "SELECT * FROM scheduled_job_runs WHERE jobId = :jobId AND scheduledAtMs = :slotMs " +
            "AND outcome NOT IN ('concurrent_skip', 'skipped_catchup') " +
            "ORDER BY startedAtMs DESC LIMIT 1"
    )
    suspend fun getForSlot(jobId: String, slotMs: Long): ScheduledJobRunEntity?

    /**
     * Only terminal successes consume max_runs. A worker initially inserts outcome='success'
     * with no finish time; counting that row would exhaust the job before it actually ran.
     */
    @Query("SELECT COUNT(*) FROM scheduled_job_runs WHERE jobId = :jobId AND outcome = 'success' AND finishedAtMs IS NOT NULL")
    suspend fun countSuccessful(jobId: String): Int
}
