package com.pla.voice.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "voice_entries")
data class VoiceEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val rawText: String,
    val finalText: String,
    val isQuestion: Boolean,
    val translated: Boolean,
    val targetLang: String?,
    val committedToPackage: String?
)

@Dao
interface VoiceDao {
    @Insert
    suspend fun insert(entry: VoiceEntry): Long

    @Query("SELECT * FROM voice_entries ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<VoiceEntry>>

    @Query("DELETE FROM voice_entries")
    suspend fun clearAll()
}

@Database(entities = [VoiceEntry::class], version = 1, exportSchema = false)
abstract class VoiceDatabase : RoomDatabase() {
    abstract fun voiceDao(): VoiceDao

    companion object {
        fun create(context: Context): VoiceDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                VoiceDatabase::class.java,
                "pla_voicekb.db"
            ).fallbackToDestructiveMigration().build()
    }
}

class VoiceRepository(private val dao: VoiceDao) {
    fun observeAll(): Flow<List<VoiceEntry>> = dao.observeAll()
    suspend fun save(entry: VoiceEntry): Long = dao.insert(entry)
    suspend fun clear() = dao.clearAll()
}