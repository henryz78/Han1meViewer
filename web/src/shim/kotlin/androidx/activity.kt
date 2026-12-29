package androidx.activity

import android.app.Activity
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.ActivityResultRegistry
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.*
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner

open class ComponentActivity : Activity(), LifecycleOwner, ViewModelStoreOwner, NavigationEventDispatcherOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    override var viewModelStore = ViewModelStore(); internal set
    override val navigationEventDispatcher = NavigationEventDispatcher { finish() }
    private val backInput = DirectNavigationEventInput().also { navigationEventDispatcher.addInput(it) }
    val onBackPressedDispatcher = OnBackPressedDispatcher { backInput.backCompleted() }
    val activityResultRegistry = ActivityResultRegistry(this)
    internal var content by mutableStateOf<(@Composable () -> Unit)?>(null)
    internal var configuration by mutableStateOf(Configuration())
    private var seq = 0

    fun <I, O> registerForActivityResult(c: androidx.activity.result.contract.ActivityResultContract<I, O>, cb: (O) -> Unit) =
        activityResultRegistry.register("activity#${seq++}", c, cb)

    internal fun event(e: Lifecycle.Event) = registry.handleLifecycleEvent(e)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState) }
}

class OnBackPressedDispatcher internal constructor(private val back: () -> Unit) { fun onBackPressed() = back() }

fun ComponentActivity.enableEdgeToEdge() {}

inline fun <reified VM : ViewModel> ComponentActivity.viewModels(): Lazy<VM> = lazy {
    androidx.hilt.lifecycle.viewmodel.compose.HiltViewModels.get(VM::class, this, null)
}
