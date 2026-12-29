package com.google.firebase.analytics

import android.os.Bundle
import com.google.firebase.Firebase

class ParametersBuilder { fun param(k: String, v: String) {}; fun param(k: String, v: Long) {}; fun param(k: String, v: Double) {} }
class FirebaseAnalytics internal constructor() {
    fun logEvent(n: String, b: Bundle?) {}
    fun setAnalyticsCollectionEnabled(b: Boolean) {}
    fun setUserProperty(k: String, v: String?) {}
    object Event { const val SCREEN_VIEW = "screen_view"; const val SELECT_CONTENT = "select_content"; const val LOGIN = "login"; const val SEARCH = "search"; const val SHARE = "share"; const val VIEW_ITEM = "view_item"; const val VIEW_SEARCH_RESULTS = "view_search_results"; const val ADD_TO_WISHLIST = "add_to_wishlist" }
    object Param { const val SCREEN_NAME = "screen_name"; const val SCREEN_CLASS = "screen_class"; const val ITEM_ID = "item_id"; const val ITEM_NAME = "item_name"; const val CONTENT_TYPE = "content_type"; const val METHOD = "method"; const val SEARCH_TERM = "search_term" }
}
private val instance = FirebaseAnalytics()
val Firebase.analytics get() = instance
inline fun FirebaseAnalytics.logEvent(n: String, block: ParametersBuilder.() -> Unit) { ParametersBuilder().block() }
