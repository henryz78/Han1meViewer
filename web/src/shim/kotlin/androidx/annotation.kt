package androidx.annotation

import kotlin.reflect.KClass

@Retention(AnnotationRetention.SOURCE) annotation class StringRes
@Retention(AnnotationRetention.SOURCE) annotation class DrawableRes
@Retention(AnnotationRetention.SOURCE) annotation class PluralsRes
@Retention(AnnotationRetention.SOURCE) annotation class ArrayRes
@Retention(AnnotationRetention.SOURCE) annotation class RawRes
@Retention(AnnotationRetention.SOURCE) annotation class WorkerThread
@Retention(AnnotationRetention.SOURCE) annotation class MainThread
@Retention(AnnotationRetention.SOURCE) annotation class Keep
@Retention(AnnotationRetention.SOURCE) annotation class RequiresApi(val value: Int = 1, val api: Int = 1)
@Retention(AnnotationRetention.SOURCE) annotation class IntRange(val from: Long = Long.MIN_VALUE, val to: Long = Long.MAX_VALUE)
@Retention(AnnotationRetention.SOURCE) annotation class FloatRange(val from: Double = 0.0, val to: Double = 0.0)
@Retention(AnnotationRetention.SOURCE) annotation class IntDef(vararg val value: Int, val flag: Boolean = false)
@Retention(AnnotationRetention.SOURCE) annotation class OptIn(vararg val markerClass: KClass<out Annotation>)
@Retention(AnnotationRetention.SOURCE) annotation class VisibleForTesting
