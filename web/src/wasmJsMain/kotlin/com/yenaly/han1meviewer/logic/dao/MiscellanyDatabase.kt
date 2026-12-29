package com.yenaly.han1meviewer.logic.dao

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import com.yenaly.han1meviewer.logic.entity.HKeyframeEntity

@Database(entities = [HKeyframeEntity::class], version = 1, exportSchema = false)
@ConstructedBy(MiscellanyDatabaseCtor::class)
abstract class MiscellanyDatabase : RoomDatabase() {
    abstract val hKeyframeDao: HKeyframeDao

    companion object {
        val instance by lazy { web.WebDb.open("miscellany.db", MiscellanyDatabaseCtor::initialize) }
    }
}
