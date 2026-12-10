package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pinned_widgets")
data class PinnedWidget(
    @PrimaryKey val appWidgetId: Int,
    val scriptId: Long,
    val widgetFamily: String = "medium",
    val parameter: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)
