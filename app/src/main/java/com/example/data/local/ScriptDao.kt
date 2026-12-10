package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.PinnedWidget
import com.example.data.model.WidgetScript
import kotlinx.coroutines.flow.Flow

@Dao
interface ScriptDao {
    @Query("SELECT * FROM widget_scripts ORDER BY updatedAt DESC")
    fun observeAllScripts(): Flow<List<WidgetScript>>

    @Query("SELECT * FROM widget_scripts WHERE id = :id")
    fun observeScriptById(id: Long): Flow<WidgetScript?>

    @Query("SELECT * FROM widget_scripts WHERE id = :id")
    suspend fun getScriptById(id: Long): WidgetScript?

    @Query("SELECT * FROM widget_scripts ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestScript(): WidgetScript?

    @Query("SELECT * FROM widget_scripts ORDER BY updatedAt DESC")
    suspend fun getAllScriptsOnce(): List<WidgetScript>

    @Query("SELECT COUNT(*) FROM widget_scripts")
    suspend fun getScriptCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScript(script: WidgetScript): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllScripts(scripts: List<WidgetScript>)

    @Update
    suspend fun updateScript(script: WidgetScript)

    @Query("DELETE FROM widget_scripts WHERE id = :id")
    suspend fun deleteScriptById(id: Long)

    @Query("SELECT * FROM pinned_widgets")
    fun observeAllPinnedWidgets(): Flow<List<PinnedWidget>>

    @Query("SELECT * FROM pinned_widgets WHERE appWidgetId = :appWidgetId")
    suspend fun getPinnedWidget(appWidgetId: Int): PinnedWidget?

    @Query("SELECT * FROM pinned_widgets WHERE scriptId = :scriptId")
    suspend fun getPinnedWidgetsForScript(scriptId: Long): List<PinnedWidget>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPinnedWidget(pinnedWidget: PinnedWidget)

    @Query("DELETE FROM pinned_widgets WHERE appWidgetId = :appWidgetId")
    suspend fun deletePinnedWidget(appWidgetId: Int)
}
