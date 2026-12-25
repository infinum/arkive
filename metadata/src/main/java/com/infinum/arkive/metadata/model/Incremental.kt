package com.infinum.arkive.metadata.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
public data class SourceFiles(
    @SerialName("attributableFiles") val attributableFiles: Map<String, String>,
)

@Serializable
public data class IncrementalState(
    @SerialName("config") val config: String,
    @SerialName("fingerprint") val fingerprint: Map<String, String>,
    @SerialName("componentFiles") val componentFiles: Map<String, List<String>>,
    @SerialName("attributableFiles") val attributableFiles: Map<String, String> = emptyMap(),
    @SerialName("testRun") val testRun: String? = null,
)
