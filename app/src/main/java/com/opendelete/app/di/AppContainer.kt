package com.opendelete.app.di

import android.app.Application
import androidx.room.Room
import com.opendelete.app.data.ReviewRepository
import com.opendelete.app.data.RoomReviewStore
import com.opendelete.app.data.db.AppDatabase
import com.opendelete.app.data.media.MediaStoreSource
import com.opendelete.app.data.media.TrashRequester
import com.opendelete.app.data.prefs.SettingsStore

/** Injeção manual de dependências (sem Hilt). */
class AppContainer(val app: Application) {
    private val database: AppDatabase =
        Room.databaseBuilder(app, AppDatabase::class.java, "opendelete.db").build()

    val settingsStore = SettingsStore(app)
    val repository = ReviewRepository(MediaStoreSource(app.contentResolver), RoomReviewStore(database))
    val trashRequester = TrashRequester(app.contentResolver)
}
