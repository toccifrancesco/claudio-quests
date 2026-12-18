package dev.claudio.quests.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface QuestDao {
    @Query("SELECT * FROM quests WHERE epochDay = :epochDay ORDER BY position, id")
    fun observeDay(epochDay: Long): Flow<List<Quest>>

    @Query("SELECT * FROM quests WHERE epochDay = :epochDay AND type = :type ORDER BY position, id")
    suspend fun lane(epochDay: Long, type: QuestType): List<Quest>

    @Query(
        """
        SELECT epochDay,
               SUM(CASE WHEN type = 'MAIN' THEN 1 ELSE 0 END) AS main,
               SUM(CASE WHEN type = 'MAIN' AND done = 1 THEN 1 ELSE 0 END) AS mainDone,
               SUM(CASE WHEN type = 'SIDE' THEN 1 ELSE 0 END) AS side,
               SUM(CASE WHEN type = 'SIDE' AND done = 1 THEN 1 ELSE 0 END) AS sideDone,
               SUM(CASE WHEN type = 'FACT' THEN 1 ELSE 0 END) AS facts,
               SUM(CASE WHEN type = 'FACT' AND done = 1 THEN 1 ELSE 0 END) AS factsDone
        FROM quests
        WHERE epochDay BETWEEN :fromDay AND :toDay
        GROUP BY epochDay
        """,
    )
    fun observeMarkers(fromDay: Long, toDay: Long): Flow<List<DayMarker>>

    /** [pattern] must already be a LIKE pattern, escaped with '\'. */
    @Query(
        """
        SELECT * FROM quests
        WHERE title LIKE :pattern ESCAPE '\' OR body LIKE :pattern ESCAPE '\'
        ORDER BY epochDay DESC, type, position
        LIMIT 200
        """,
    )
    fun search(pattern: String): Flow<List<Quest>>

    @Query("SELECT COALESCE(MAX(position), -1) FROM quests WHERE epochDay = :epochDay AND type = :type")
    suspend fun maxPosition(epochDay: Long, type: QuestType): Int

    @Query("SELECT * FROM quests WHERE id = :id")
    suspend fun get(id: Long): Quest?

    @Query("SELECT * FROM quests ORDER BY epochDay, type, position, id")
    suspend fun all(): List<Quest>

    @Query("SELECT COUNT(*) FROM quests")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(quest: Quest): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(quests: List<Quest>)

    @Update
    suspend fun update(quest: Quest)

    @Update
    suspend fun updateAll(quests: List<Quest>)

    @Delete
    suspend fun delete(quest: Quest)

    @Query("DELETE FROM quests")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(quests: List<Quest>) {
        deleteAll()
        insertAll(quests)
    }
}
