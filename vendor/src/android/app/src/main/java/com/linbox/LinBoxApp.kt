package com.linbox;

import android.content.Context;
import android.content.ContextWrapper;
import androidx.room.Room;
import com.linbox.core.theme.ThemeManager;
import com.linbox.data.db.AppDatabase;
import com.linbox.data.prefs.SettingsStore;

/** Browser service bundle initialized by the Ansui host Activity. */
class LinBoxApp private constructor(context: Context) : ContextWrapper(context.applicationContext) {
    val database: AppDatabase = Room.databaseBuilder(applicationContext, AppDatabase::class.java, AppDatabase.NAME)
        .addMigrations(AppDatabase.MIGRATION_1_2).fallbackToDestructiveMigration().build()
    val settingsStore = SettingsStore(applicationContext)
    val themeManager = ThemeManager(applicationContext)

    companion object {
        @Volatile private var instance: LinBoxApp? = null
        @JvmStatic fun initialize(context: Context) { if (instance == null) synchronized(this) { if (instance == null) instance = LinBoxApp(context) } }
        @JvmStatic fun get(): LinBoxApp = instance ?: throw IllegalStateException("Browser services not initialized")
    }
}
