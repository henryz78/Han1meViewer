package retrofit2.http

@Retention(AnnotationRetention.SOURCE) annotation class GET(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class POST(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class HTTP(val method: String, val path: String = "", val hasBody: Boolean = false)
@Retention(AnnotationRetention.SOURCE) annotation class Query(val value: String, val encoded: Boolean = false)
@Retention(AnnotationRetention.SOURCE) annotation class Path(val value: String, val encoded: Boolean = false)
@Retention(AnnotationRetention.SOURCE) annotation class Field(val value: String, val encoded: Boolean = false)
@Retention(AnnotationRetention.SOURCE) annotation class Part(val value: String = "")
@Retention(AnnotationRetention.SOURCE) annotation class Header(val value: String)
@Retention(AnnotationRetention.SOURCE) annotation class Headers(vararg val value: String)
@Retention(AnnotationRetention.SOURCE) annotation class Url
@Retention(AnnotationRetention.SOURCE) annotation class Body
@Retention(AnnotationRetention.SOURCE) annotation class Streaming
@Retention(AnnotationRetention.SOURCE) annotation class FormUrlEncoded
@Retention(AnnotationRetention.SOURCE) annotation class Multipart
