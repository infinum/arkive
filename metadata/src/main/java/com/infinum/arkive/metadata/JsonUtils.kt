package com.infinum.arkive.metadata

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@PublishedApi
internal val json: Json = Json { encodeDefaults = true }

private val lenientJson: Json = Json { ignoreUnknownKeys = true }

public inline fun <reified T> toJson(model: T): String = json.encodeToString(model)

public inline fun <reified T> fromJson(data: String): T = json.decodeFromString(data)

public fun uiTreeFiles(treeJson: String): List<String>? =
    lenientJson.parseToJsonElement(treeJson).jsonObject["files"]?.jsonArray?.map { it.jsonPrimitive.content }
