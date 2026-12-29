package coil3.request

fun ImageRequest.Builder.allowHardware(enable: Boolean) = this

/** coil 在 wasm 上的 PlatformContext 是单例，不能由 android.content.Context 充当；同步源码时把这几处构造改到这里。 */
fun imageRequestBuilder(c: android.content.Context) = ImageRequest.Builder(coil3.PlatformContext.INSTANCE)
fun imageRequestBuilder(r: ImageRequest) = ImageRequest.Builder(r)
fun imageLoaderBuilder(c: android.content.Context) = coil3.ImageLoader.Builder(coil3.PlatformContext.INSTANCE)
fun imageLoaderOf(c: android.content.Context) = coil3.SingletonImageLoader.get(coil3.PlatformContext.INSTANCE)
