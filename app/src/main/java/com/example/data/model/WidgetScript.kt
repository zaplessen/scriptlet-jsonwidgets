package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "widget_scripts")
data class WidgetScript(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val code: String,
    val defaultSize: String = "medium",
    val accentHex: String = "#38BDF8",
    val category: String = "Custom",
    val lastRunStatus: String = "ready", // "ready", "success", "error"
    val lastRunError: String? = null,
    val lastRunDurationMs: Long = 0L,
    val isStarter: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
