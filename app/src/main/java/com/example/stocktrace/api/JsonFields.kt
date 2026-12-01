package com.example.stocktrace.api

import com.google.gson.JsonObject

internal fun JsonObject.optional(key: String) = get(key)?.takeUnless { it.isJsonNull }
internal fun JsonObject.text(key: String) = optional(key)?.asString
internal fun JsonObject.number(key: String) = optional(key)?.asBigDecimal
internal fun JsonObject.long(key: String) = number(key)?.longValueExact()
internal fun JsonObject.int(key: String) = number(key)?.intValueExact()
internal fun JsonObject.required(key: String) = requireNotNull(text(key)) { key }
internal fun JsonObject.rows() = getAsJsonArray("items").map { it.asJsonObject }
