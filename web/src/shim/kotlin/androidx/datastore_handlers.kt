package androidx.datastore.core.handlers

class ReplaceFileCorruptionHandler<T>(internal val produce: (androidx.datastore.core.CorruptionException) -> T)
