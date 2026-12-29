package androidx.startup

interface Initializer<T> { fun create(context: android.content.Context): T; fun dependencies(): MutableList<jvmshim.Class<out Initializer<*>>> }
