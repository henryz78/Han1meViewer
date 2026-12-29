package androidx.hilt.lifecycle.viewmodel.compose

import androidx.compose.runtime.Composable
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlin.reflect.KClass

/** 构造表由 webport.generated.WebGraph 登记。 */
object HiltViewModels {
    private val makers = HashMap<KClass<*>, () -> ViewModel>()
    fun <VM : ViewModel> register(c: KClass<VM>, make: () -> VM) { makers[c] = make }
    private val factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
            (makers[modelClass] ?: error("未登记的 ViewModel：$modelClass"))() as T
    }
    fun <VM : ViewModel> get(c: KClass<VM>, owner: ViewModelStoreOwner, key: String?): VM {
        val p = ViewModelProvider.create(owner, factory)
        return if (key != null) p[key, c] else p[c]
    }
}

@Composable
inline fun <reified VM : ViewModel> hiltViewModel(
    viewModelStoreOwner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current) { "No ViewModelStoreOwner" }, key: String? = null,
): VM = androidx.compose.runtime.remember(viewModelStoreOwner, key) { HiltViewModels.get(VM::class, viewModelStoreOwner, key) }
