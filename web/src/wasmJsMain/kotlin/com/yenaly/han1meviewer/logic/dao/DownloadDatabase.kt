package com.yenaly.han1meviewer.logic.dao

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import com.yenaly.han1meviewer.logic.dao.download.DownloadCategoryDao
import com.yenaly.han1meviewer.logic.dao.download.HanimeDownloadDao
import com.yenaly.han1meviewer.logic.entity.download.DownloadCategoryEntity
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeCategoryCrossRef
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity

@Database(
    entities = [HanimeDownloadEntity::class, DownloadCategoryEntity::class, HanimeCategoryCrossRef::class, DownloadGroupEntity::class],
    version = 5, exportSchema = false,
)
@ConstructedBy(DownloadDatabaseCtor::class)
abstract class DownloadDatabase : RoomDatabase() {
    abstract val hanimeDownloadDao: HanimeDownloadDao
    abstract val downloadCategoryDao: DownloadCategoryDao
    abstract val downloadGroupDao: DownloadGroupDao

    companion object {
        val instance by lazy { web.WebDb.open("download.db", DownloadDatabaseCtor::initialize) }
    }
}
