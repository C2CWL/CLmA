package com.clma.common.http

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** This element as a [JsonObject], or null when it is some other JSON kind. */
val JsonElement.jsonObjectOrNull: JsonObject?
    get() = if (this is JsonObject) this else null

/** This element as a [JsonArray], or null when it is some other JSON kind. */
val JsonElement.jsonArrayOrNull: JsonArray?
    get() = if (this is JsonArray) this else null

/** This element as a [JsonPrimitive], or null when it is an object or array. */
val JsonElement.jsonPrimitiveOrNull: JsonPrimitive?
    get() = if (this is JsonPrimitive) this else null

/** Evaluates [key] as a JSON expression (path or arithmetic) against this object and returns the result text. */
fun JsonObject.getByKey(key: String): String = evaluateJsonExpr(key, this)
