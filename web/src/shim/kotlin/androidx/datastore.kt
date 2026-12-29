package androidx.datastore.core

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CorruptionException(m: String, c: Throwable? = null) : java.io.IOException(m, c)
interface Serializer<T> { val defaultValue: T; suspend fun readFrom(input: InputStream): T; suspend fun writeTo(t: T, output: OutputStream) }
interface DataMigration<T> { suspend fun shouldMigrate(currentData: T): Boolean; suspend fun migrate(currentData: T): T; suspend fun cleanUp() }
interface DataStore<T> { val data: Flow<T>; suspend fun updateData(transform: suspend (t: T) -> T): T }

object DataStoreFactory {
    fun <T : Any> create(
        serializer: Serializer<T>, corruptionHandler: androidx.datastore.core.handlers.ReplaceFileCorruptionHandler<T>? = null,
        migrations: List<DataMigration<T>> = emptyList(), produceFile: () -> File,
    ): DataStore<T> = FileDataStore(serializer, corruptionHandler, migrations, produceFile)
}

private class FileDataStore<T : Any>(
    private val s: Serializer<T>, private val onCorrupt: androidx.datastore.core.handlers.ReplaceFileCorruptionHandler<T>?,
    private val migrations: List<DataMigration<T>>, produceFile: () -> File,
) : DataStore<T> {
    private val file by lazy(produceFile)
    private val lock = Mutex()
    private val state = MutableStateFlow<T?>(null)

    private suspend fun load(): T = state.value ?: run {
        var v = if (!file.exists() || file.length() == 0L) s.defaultValue else try {
            file.inputStream().use { s.readFrom(it) }
        } catch (e: CorruptionException) { (onCorrupt ?: throw e).produce(e).also { save(it) } }
        val todo = migrations.filter { it.shouldMigrate(v) }
        todo.forEach { v = it.migrate(v) }
        if (todo.isNotEmpty()) { save(v); todo.forEach { it.cleanUp() } }
        state.value = v
        v
    }
    private suspend fun save(v: T) { file.parentFile?.mkdirs(); file.outputStream().use { s.writeTo(v, it) } }

    override val data: Flow<T> = state.onStart { lock.withLock { load() } }.filterNotNull()
    override suspend fun updateData(transform: suspend (t: T) -> T): T = lock.withLock {
        val old = load(); val new = transform(old)
        if (new != old) { save(new); state.value = new }
        new
    }
}
