package com.pla.voice.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VoiceDao {
    @Insert
    suspend fun insert(entry: VoiceEntry): Long

    @Query("SELECT * FROM voice_entries ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<VoiceEntry>>

    @Query("DELETE FROM voice_entries")
    suspend fun clearAll()
}