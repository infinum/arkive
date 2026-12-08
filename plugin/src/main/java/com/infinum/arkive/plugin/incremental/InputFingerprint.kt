package com.infinum.arkive.plugin.incremental

import java.io.File
import java.security.MessageDigest

internal object InputFingerprint {

    const val EXTRA_PREFIX = "extra:"
    const val CLASSPATH_KEY = "classpath:content"
    private const val BUFFER_SIZE = 8192
    private const val ALGORITHM = "SHA-256"

    @Suppress("FunctionMinLength")
    fun of(
        moduleDir: File,
        excludedDirs: List<File>,
        extraFiles: List<File>,
    ): Map<String, String> {
        val excluded = excludedDirs.map { it.absoluteFile.normalize() }
        val result = sortedMapOf<String, String>()
        moduleDir.walkTopDown()
            .onEnter { dir -> dir == moduleDir || !isSkipped(dir, moduleDir, excluded) }
            .filter { it.isFile && !isSkipped(it, moduleDir, excluded) }
            .forEach { result[relative(it, moduleDir)] = hash(it) }
        val extraBase = moduleDir.absoluteFile.parentFile
        extraFiles.filter { it.isFile }.forEach { file ->
            result[EXTRA_PREFIX + relative(file, extraBase)] = hash(file)
        }
        return result
    }

    fun classpath(entries: List<File>): Map<String, String> {
        val digest = MessageDigest.getInstance(ALGORITHM)
        entries.filter { it.exists() }.map(::hashEntry).sorted().forEach { hash ->
            digest.update(hash.toByteArray())
            digest.update(0)
        }
        return mapOf(CLASSPATH_KEY to digest.digest().toHex())
    }

    private fun relative(file: File, base: File): String =
        file.absoluteFile.relativeTo(base.absoluteFile).invariantSeparatorsPath

    private fun isSkipped(file: File, moduleDir: File, excluded: List<File>): Boolean {
        val absolute = file.absoluteFile.normalize()
        val hidden = absolute.relativeTo(moduleDir.absoluteFile.normalize()).invariantSeparatorsPath
            .split('/')
            .any { it.startsWith(".") && it != "." && it != ".." }
        return hidden || excluded.any { absolute.startsWith(it) }
    }

    private fun hashEntry(entry: File): String {
        if (entry.isFile) {
            return hash(entry)
        }
        val digest = MessageDigest.getInstance(ALGORITHM)
        entry.walkTopDown().filter { it.isFile }
            .sortedBy { relative(it, entry) }
            .forEach { file ->
                digest.update(relative(file, entry).toByteArray())
                digest.update(0)
                digest.update(hash(file).toByteArray())
                digest.update(0)
            }
        return digest.digest().toHex()
    }

    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance(ALGORITHM)
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            var read = input.read(buffer)
            while (read >= 0) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
