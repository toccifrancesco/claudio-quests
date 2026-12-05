package dev.claudio.quests.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [Quest::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class QuestDatabase : RoomDatabase() {
    abstract fun questDao(): QuestDao

    companion object {
        fun create(context: Context): QuestDatabase =
            Room.databaseBuilder(context, QuestDatabase::class.java, "quests.db").build()
    }
}
