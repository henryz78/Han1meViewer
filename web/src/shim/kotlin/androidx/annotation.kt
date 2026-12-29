package androidx.annotation

import kotlin.reflect.KClass

@Retention(AnnotationRetention.SOURCE) annotation class StringRes
@Retention(AnnotationRetention.SOURCE) annotation class DrawableRes
@Retention(AnnotationRetention.SOURCE) annotation class PluralsRes
@Retention(AnnotationRetention.SOURCE) annotation class ArrayRes
@Retention(AnnotationRetention.SOURCE) annotation class RawRes
@Retention(AnnotationRetention.SOURCE) annotation class Keep
@Retention(AnnotationRetention.SOURCE) annotation class OptIn(vararg val markerClass: KClass<out Annotation>)
@Retention(AnnotationRetention.SOURCE) annotation class WorkerThread
