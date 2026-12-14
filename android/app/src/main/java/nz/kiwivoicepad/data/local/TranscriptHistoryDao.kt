package nz.kiwivoicepad.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TranscriptHistoryDao {

    @Query("SELECT * FROM transcript_history ORDER BY createdAtEpochMs DESC, id DESC LIMIT 50")
    fun observeRecentTranscripts(): Flow<List<TranscriptHistoryEntity>>

    @Insert
    suspend fun insert(entry: TranscriptHistoryEntity): Long

    @Query(
        "DELETE FROM transcript_history WHERE id NOT IN " +
            "(SELECT id FROM transcript_history ORDER BY createdAtEpochMs DESC, id DESC LIMIT :keepLimit)"
    )
    suspend fun pruneOlderThan(keepLimit: Int = 50)

    @Transaction
    suspend fun insertAndPrune(entry: TranscriptHistoryEntity, keepLimit: Int = 50): Long {
        val insertedId = insert(entry)
        pruneOlderThan(keepLimit)
        return insertedId
    }

    @Query("DELETE FROM transcript_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transcript_history")
    suspend fun deleteAll()
}
