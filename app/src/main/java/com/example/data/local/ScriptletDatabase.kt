package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.PinnedWidget
import com.example.data.model.WidgetScript

@Database(
    entities = [WidgetScript::class, PinnedWidget::class],
    version = 1,
    exportSchema = false
)
abstract class ScriptletDatabase : RoomDatabase() {
    abstract fun scriptDao(): ScriptDao

    companion object {
        @Volatile
        private var INSTANCE: ScriptletDatabase? = null

        fun getInstance(context: Context): ScriptletDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ScriptletDatabase::class.java,
                    "scriptlet_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
