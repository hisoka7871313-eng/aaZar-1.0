package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "command_history")
data class CommandHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val commandText: String,
    val recognizedIntent: String,
    val assistantResponse: String,
    val executionStatus: String,
    val wasSensitive: Boolean,
    val wasPlaceholderAi: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)
