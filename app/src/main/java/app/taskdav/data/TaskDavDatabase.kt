package app.taskdav.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CollectionEntity::class,
        TaskEntity::class,
        EventEntity::class,
        NoteEntity::class,
        SyncMetaEntity::class,
    ],
    version = 12,
    exportSchema = false,
)
abstract class TaskDavDatabase : RoomDatabase() {
    abstract fun collections(): CollectionDao
    abstract fun tasks(): TaskDao
    abstract fun events(): EventDao
    abstract fun notes(): NoteDao
    abstract fun syncMeta(): SyncMetaDao

    companion object {
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN colorArgb INTEGER")
                db.execSQL("ALTER TABLE events ADD COLUMN colorArgb INTEGER")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN exdates TEXT")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN reminderMillis INTEGER")
                db.execSQL("ALTER TABLE events ADD COLUMN reminderMillis INTEGER")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN repeatTotal INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN repeatDone INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN reminderOffsets TEXT")
                db.execSQL("ALTER TABLE events ADD COLUMN reminderOffsets TEXT")
            }
        }
        @Volatile
        private var instance: TaskDavDatabase? = null

        fun get(context: Context): TaskDavDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TaskDavDatabase::class.java,
                    "taskdav.db",
                ).addMigrations(
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                )
                    .fallbackToDestructiveMigration().build().also { instance = it }
            }
        }
    }
}
