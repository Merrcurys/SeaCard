package ru.merrcurys.seacard.data.repository

import android.app.Application
import android.content.Context
import ru.merrcurys.seacard.SeaCardApplication
import ru.merrcurys.seacard.core.db.DatabaseProvider

internal val Context.repositories: Repositories
    get() = (applicationContext as SeaCardApplication).repositories

internal class Repositories(private val app: Application) {
    private val db by lazy { DatabaseProvider.get(app) }
    val settings by lazy { SettingsRepository(app) }
    val cards by lazy { CardRepository(app, db, settings) }
    val folders by lazy { FolderRepository(db) }
    val backups by lazy { BackupRepository(app, db) }
}
