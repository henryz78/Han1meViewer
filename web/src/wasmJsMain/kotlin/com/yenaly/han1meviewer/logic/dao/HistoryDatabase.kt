package com.yenaly.han1meviewer.logic.dao

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import com.yenaly.han1meviewer.logic.entity.HanimeAdvancedSearchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.SearchHistoryEntity
import com.yenaly.han1meviewer.logic.entity.WatchHistoryEntity

@Database(
    entities = [SearchHistoryEntity::class, WatchHistoryEntity::class, HanimeAdvancedSearchHistoryEntity::class],
    version = 6, exportSchema = false,
)
@ConstructedBy(HistoryDatabaseCtor::class)
abstract class HistoryDatabase : RoomDatabase() {
    abstract val searchHistory: SearchHistoryDao
    abstract val watchHistory: WatchHistoryDao
    abstract val hanimeAdvancedSearchHistory: HanimeAdvancedSearchHistoryDao

    companion object {
        val instance by lazy { web.WebDb.open("history.db", HistoryDatabaseCtor::initialize) }
    }
}
