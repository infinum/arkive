package com.infinum.arkive.metadata.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
public data class SourceFiles(
    @SerialName("attributableFileNames") val attributableFileNames: List<String>,
)

@Serializable
public data class IncrementalState(
    @SerialName("config") val config: String,
    @SerialName("fingerprint") val fingerprint: Map<String, String>,
    @SerialName("componentFiles") val componentFiles: Map<String, List<String>>,
    @SerialName("attributableFileNames") val attributableFileNames: List<String> = emptyList(),
)
