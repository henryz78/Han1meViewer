package kotlinx.serialization.json

import java.io.InputStream
import java.io.OutputStream

inline fun <reified T> Json.decodeFromStream(s: InputStream): T = decodeFromString(s.readBytes().decodeToString())
inline fun <reified T> Json.encodeToStream(v: T, s: OutputStream) = s.write(encodeToString(v).encodeToByteArray())
