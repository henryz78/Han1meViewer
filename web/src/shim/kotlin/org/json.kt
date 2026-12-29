package org.json

import kotlinx.serialization.json.*

class JSONException(m: String?) : Exception(m)
private inline fun <reified T> parse(s: String): T = (runCatching { Json { isLenient = true; allowTrailingComma = true }.parseToJsonElement(s) }.getOrNull() as? T) ?: throw JSONException("Value $s cannot be converted")
private fun wrap(v: JsonElement?): Any = when (v) { null, JsonNull -> JSONObject.NULL; is JsonObject -> JSONObject(v); is JsonArray -> JSONArray(v); is JsonPrimitive -> if (v.isString) v.content else v.booleanOrNull ?: v.intOrNull ?: v.longOrNull ?: v.doubleOrNull ?: v.content }
private fun str(v: JsonElement?, d: String) = when (v) { null -> d; is JsonPrimitive -> v.content; else -> v.toString() }

class JSONObject internal constructor(o: JsonObject) {
    constructor() : this(JsonObject(emptyMap()))
    constructor(s: String) : this(parse<JsonObject>(s))
    private val m = o.toMutableMap()
    fun put(k: String, v: Any?) = apply { m[k] = when (v) { null -> JsonNull; is Number -> JsonPrimitive(v); is Boolean -> JsonPrimitive(v); is JSONObject -> v.el; is JSONArray -> v.el; else -> JsonPrimitive(v.toString()) } }
    fun has(k: String) = k in m
    fun keys(): Iterator<String> = m.keys.toList().iterator()
    fun length() = m.size
    fun get(k: String): Any = if (k in m) wrap(m[k]) else throw JSONException("No value for $k")
    fun getString(k: String) = if (k in m) str(m[k], "") else throw JSONException("No value for $k")
    fun optString(k: String, d: String = "") = str(m[k], d)
    fun optInt(k: String, d: Int = 0) = (m[k] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() } ?: d
    fun optBoolean(k: String, d: Boolean = false) = (m[k] as? JsonPrimitive)?.booleanOrNull ?: d
    fun optJSONObject(k: String) = (m[k] as? JsonObject)?.let(::JSONObject)
    fun optJSONArray(k: String) = (m[k] as? JsonArray)?.let { JSONArray(it) }
    internal val el get() = JsonObject(m)
    override fun toString() = el.toString()
    companion object { val NULL = object { override fun toString() = "null" } }
}
class JSONArray internal constructor(internal val el: JsonArray) {
    constructor(s: String) : this(parse<JsonArray>(s))
    fun length() = el.size
    fun optJSONObject(i: Int) = (el.getOrNull(i) as? JsonObject)?.let(::JSONObject)
    fun optString(i: Int, d: String = "") = str(el.getOrNull(i), d)
    override fun toString() = el.toString()
}
