package com.pla.voice.data

import androidx.room.Entity
import androidx.room.PrimaryKey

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