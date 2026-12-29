package web

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.web.WebWorkerSQLiteDriver
import kotlinx.coroutines.Dispatchers
import org.w3c.dom.Worker

/** 所有数据库共用一个 SQLite Worker（内存库 + IndexedDB 快照，见 resources/sqlite-worker.js）。 */
object WebDb {
    private val driver by lazy { WebWorkerSQLiteDriver(newWorker()) }
    inline fun <reified T : RoomDatabase> open(name: String, noinline make: () -> T): T = build(Room.databaseBuilder<T>(name = name, factory = make))
    fun <T : RoomDatabase> build(b: RoomDatabase.Builder<T>): T = b.setDriver(driver).setQueryCoroutineContext(Dispatchers.Default).build()
}
private fun newWorker(): Worker = js("globalThis.hwebDb = new Worker(new URL('sqlite-worker.js', document.baseURI), { type: 'module' })")
