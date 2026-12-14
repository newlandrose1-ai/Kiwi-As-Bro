package nz.kiwivoicepad.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TranscriptHistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class KiwiVoiceDatabase : RoomDatabase() {

    abstract fun transcriptHistoryDao(): TranscriptHistoryDao

    companion object {
        private const val DATABASE_NAME = "kiwi_voice_pad.db"

        @Volatile
        private var instance: KiwiVoiceDatabase? = null

        fun getInstance(context: Context): KiwiVoiceDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    KiwiVoiceDatabase::class.java,
                    DATABASE_NAME,
                ).build().also { db ->
                    instance = db
                }
            }
        }
    }
}
