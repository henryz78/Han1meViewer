package com.google.firebase.database

import com.yenaly.han1meviewer.logic.model.Announcement
import com.yenaly.han1meviewer.util.ext.applicationContext
import jvmshim.Class
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request

/** Realtime Database 的 REST 接口：GET <库地址>/<节点>.json。 */
class FirebaseDatabase private constructor(private val url: String) {
    fun getReference(p: String) = DatabaseReference(url.trimEnd('/') + "/$p.json")
    companion object { fun getInstance(url: String) = FirebaseDatabase(url) }
}
class DatabaseReference internal constructor(private val url: String) { fun get() = Task(url) }
class DataSnapshot internal constructor(private val v: JsonElement) {
    fun exists() = v !is JsonNull
    val children: Iterable<DataSnapshot> get() = when (v) { is JsonArray -> v.map(::DataSnapshot); is JsonObject -> v.values.map(::DataSnapshot); else -> emptyList() }.filter { it.exists() }
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getValue(c: Class<T>): T? {
        check(c.kotlin == Announcement::class)
        val o = v as? JsonObject ?: return null
        fun p(k: String) = (o[k] as? JsonPrimitive)?.takeUnless { it is JsonNull }
        return Announcement(
            p("title")?.content.orEmpty(), p("content")?.content.orEmpty(), p("positiveText")?.content, p("negativeText")?.content,
            p("timestamp")?.longOrNull ?: 0, p("priority")?.intOrNull ?: 1, p("imageUrl")?.content, p("isActive")?.booleanOrNull ?: p("active")?.booleanOrNull ?: false,
        ) as T
    }
}
class Task internal constructor(private val url: String) {
    private var ok: ((DataSnapshot) -> Unit)? = null; private var bad: ((Exception) -> Unit)? = null
    init {
        @OptIn(DelicateCoroutinesApi::class) GlobalScope.launch {
            try {
                val r = OkHttpClient().newCall(Request.Builder().url(url).build()).execute()
                if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
                ok?.invoke(DataSnapshot(Json.parseToJsonElement(r.body.string())))
            } catch (e: Exception) { bad?.invoke(e) }
        }
    }
    fun addOnSuccessListener(f: (DataSnapshot) -> Unit) = apply { ok = f }
    fun addOnFailureListener(f: (Exception) -> Unit) = apply { bad = f }
}
