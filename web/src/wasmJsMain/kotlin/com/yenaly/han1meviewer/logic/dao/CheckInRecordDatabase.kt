package com.yenaly.han1meviewer.logic.dao

import android.content.Context
import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import com.yenaly.han1meviewer.logic.entity.CheckInRecordEntity
import com.yenaly.han1meviewer.logic.entity.SideDishEntity

/** 与 app 同版本的表结构；网页端没有历史版本，不需要迁移。 */
@Database(entities = [CheckInRecordEntity::class, SideDishEntity::class], version = 4, exportSchema = false)
@ConstructedBy(CheckInRecordDatabaseCtor::class)
abstract class CheckInRecordDatabase : RoomDatabase() {
    abstract fun checkInDao(): CheckInRecordDao
    abstract fun sideDishDao(): SideDishDao

    companion object {
        private val instance by lazy { web.WebDb.open("check_in_records", CheckInRecordDatabaseCtor::initialize) }
        fun getDatabase(context: Context): CheckInRecordDatabase = instance
    }
}
