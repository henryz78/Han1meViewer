package android.annotation

@Target(AnnotationTarget.EXPRESSION, AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.FIELD, AnnotationTarget.LOCAL_VARIABLE, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.CONSTRUCTOR, AnnotationTarget.FILE)
@Retention(AnnotationRetention.SOURCE) annotation class SuppressLint(vararg val value: String)
@Retention(AnnotationRetention.SOURCE) annotation class TargetApi(val value: Int)
