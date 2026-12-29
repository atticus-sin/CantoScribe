package com.cantoscribe.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TranscriptDao {

    @Query("SELECT * FROM transcripts ORDER BY isPinned DESC, createdAtMs DESC")
    fun observeAll(): Flow<List<TranscriptEntity>>

    @Query(
        """
        SELECT * FROM transcripts
        WHERE transcriptText LIKE '%' || :query || '%'
           OR displayName LIKE '%' || :query || '%'
           OR sourceApp LIKE '%' || :query || '%'
        ORDER BY isPinned DESC, createdAtMs DESC
        """
    )
    fun search(query: String): Flow<List<TranscriptEntity>>

    @Query("SELECT * FROM transcripts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TranscriptEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TranscriptEntity): Long

    @Query("UPDATE transcripts SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query(
        """
        UPDATE transcripts
        SET transcriptText = :text,
            rawText = :rawText,
            segmentsJson = :segmentsJson,
            modelId = :modelId,
            detectedLanguage = :detectedLanguage,
            processingTimeMs = :processingTimeMs
        WHERE id = :id
        """
    )
    suspend fun updateTranscription(
        id: Long,
        text: String,
        rawText: String,
        segmentsJson: String,
        modelId: String,
        detectedLanguage: String,
        processingTimeMs: Long,
    )

    @Query("DELETE FROM transcripts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transcripts")
    suspend fun deleteAll()
}
