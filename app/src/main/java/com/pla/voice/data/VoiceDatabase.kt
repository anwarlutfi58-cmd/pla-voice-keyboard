package com.pla.voice.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [VoiceEntry::class], version = 1, exportSchema = false)
abstract class VoiceDatabase : RoomDatabase() {
    abstract fun voiceDao(): VoiceDao

    companion object {
        fun create(context: Context): VoiceDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                VoiceDatabase::class.java,
                "pla_voice.db"
            ).fallbackToDestructiveMigration().build()
    }
}