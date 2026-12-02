package com.opendelete.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ReviewedMediaEntity::class, UndoEntity::class],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun reviewDao(): ReviewDao
    abstract fun undoDao(): UndoDao
}
