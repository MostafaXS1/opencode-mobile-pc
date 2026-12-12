package io.github.beppe2880.opencodemobile.core.data.cache

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.beppe2880.opencodemobile.core.data.DesktopPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import java.io.File

/** Lives in the cache folder: it is disposable, history is fetched from the server again. */
internal fun cacheDatabase(): CacheDatabaseHolder {
    val path = File(DesktopPaths.cacheDir, CacheDatabase.FILE_NAME).absolutePath
    return CacheDatabaseHolder(path) {
        Room.databaseBuilder<CacheDatabase>(name = path)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
    }
}

internal actual fun cacheMigrations(): Array<Migration> = arrayOf(
    object : Migration(3, 4) {
        override fun migrate(connection: SQLiteConnection) = connection.execSQL(CREATE_MEDIA_FILE_TABLE)
    },
    object : Migration(4, 5) {
        override fun migrate(connection: SQLiteConnection) = connection.execSQL(ADD_SESSION_SYNC_UPDATED_AT)
    },
)
