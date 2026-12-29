package java.nio

class ByteBuffer private constructor(internal val a: ByteArray, internal var pos: Int, internal val end: Int) {
    fun hasRemaining() = pos < end
    fun remaining() = end - pos
    companion object { fun wrap(a: ByteArray, o: Int, n: Int) = ByteBuffer(a, o, o + n); fun wrap(a: ByteArray) = ByteBuffer(a, 0, a.size) }
}
