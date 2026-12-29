@file:Suppress("NO_ACTUAL_FOR_EXPECT", "EXPECT_AND_ACTUAL_IN_THE_SAME_MODULE")

package com.yenaly.han1meviewer.logic.dao

import androidx.room3.RoomDatabaseConstructor

// 只给 Room 的 KSP 看，不参与编译（见 build.gradle.kts）。
expect object CheckInRecordDatabaseCtor : RoomDatabaseConstructor<CheckInRecordDatabase> { override fun initialize(): CheckInRecordDatabase }
expect object DownloadDatabaseCtor : RoomDatabaseConstructor<DownloadDatabase> { override fun initialize(): DownloadDatabase }
expect object HistoryDatabaseCtor : RoomDatabaseConstructor<HistoryDatabase> { override fun initialize(): HistoryDatabase }
expect object MiscellanyDatabaseCtor : RoomDatabaseConstructor<MiscellanyDatabase> { override fun initialize(): MiscellanyDatabase }
