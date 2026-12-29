package dagger

import kotlin.reflect.KClass

@Retention(AnnotationRetention.SOURCE) annotation class Module(val includes: Array<KClass<*>> = [])
@Retention(AnnotationRetention.SOURCE) annotation class Provides
