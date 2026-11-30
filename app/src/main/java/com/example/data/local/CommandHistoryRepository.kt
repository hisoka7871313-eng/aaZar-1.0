package com.example.data.local

import kotlinx.coroutines.flow.Flow

class CommandHistoryRepository(
    private val dao: CommandHistoryDao
) {
    val history: Flow<List<CommandHistoryEntity>> = dao.getAllHistory()

    suspend fun recordCommand(entry: CommandHistoryEntity) {
        dao.insert(entry)
    }

    suspend fun deleteEntry(id: Long) {
        dao.deleteById(id)
    }

    suspend fun clearAll() {
        dao.deleteAll()
    }
}
