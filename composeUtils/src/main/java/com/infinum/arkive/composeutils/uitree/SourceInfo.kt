package com.infinum.arkive.composeutils.uitree

internal data class SourceDefinition(
    val sourceFile: String,
    val packageHash: Int,
)

internal object SourceInfo {

    private const val PACKAGE_HASH_RADIX = 36
    private val FILE_SUFFIX = Regex(":([^:#,()@]+)#(-?[0-9a-z]+)$")

    fun definition(sourceInfo: String): SourceDefinition? {
        val match = FILE_SUFFIX.find(sourceInfo) ?: return null
        val (file, hash) = match.destructured
        return hash.toIntOrNull(PACKAGE_HASH_RADIX)?.let { SourceDefinition(file, it) }
    }
}
