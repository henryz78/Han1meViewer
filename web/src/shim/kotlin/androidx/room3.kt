package androidx.room3

/** Room 2 的 `db.withTransaction {}`。 */
suspend fun <T : RoomDatabase, R> T.withTransaction(block: suspend () -> R): R = useWriterConnection { it.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) { block() } }
