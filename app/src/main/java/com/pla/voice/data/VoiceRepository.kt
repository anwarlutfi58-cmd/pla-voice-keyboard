package com.pla.voice.data

import kotlinx.coroutines.flow.Flow

class VoiceRepository(private val dao: VoiceDao) {
    fun observeAll(): Flow<List<VoiceEntry>> = dao.observeAll()
    suspend fun save(entry: VoiceEntry): Long = dao.insert(entry)
    suspend fun clear() = dao.clearAll()
}