package okhttp3.internal

fun AutoCloseable.closeQuietly() { try { close() } catch (e: RuntimeException) { throw e } catch (_: Exception) {} }
