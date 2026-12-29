package androidx.navigation3.runtime.serialization

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** 原版靠反射保存 / 恢复；网页端从不保存。 */
class NavKeySerializer<T : NavKey> : KSerializer<T> {
    override val descriptor = buildClassSerialDescriptor("NavKey")
    override fun serialize(encoder: Encoder, value: T) = throw UnsupportedOperationException()
    override fun deserialize(decoder: Decoder): T = throw UnsupportedOperationException()
}
