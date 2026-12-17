package com.infinum.arkive.plugin.incremental

import com.infinum.arkive.plugin.consumers.ConsumerAdapter
import java.io.File
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult

internal data class ProjectTree(
    val path: String,
    val dir: File,
    val excludedDirs: List<File>,
)

internal object ProjectTrees {

    fun ancestorPaths(path: String): List<String> =
        generateSequence(path) { current -> current.substringBeforeLast(':').takeIf(String::isNotEmpty) }
            .drop(1)
            .toList()

    fun nestedProjectDirs(dir: File, projectDirs: Collection<File>): List<File> {
        val root = dir.absoluteFile.normalize()
        return projectDirs.filter { other ->
            val normalized = other.absoluteFile.normalize()
            normalized != root && normalized.startsWith(root)
        }.distinct()
    }

    fun dependencies(
        paths: Collection<String>,
        self: String,
        projectDirs: Map<String, File>,
        buildDirs: Collection<File>,
    ): List<ProjectTree> =
        paths.filter { it != self }.distinct().sorted().mapNotNull { path ->
            projectDirs[path]?.let { dir ->
                val goldenDirs = ConsumerAdapter.SNAPSHOTS_PATHS.map(dir::resolve)
                ProjectTree(path, dir, buildDirs.toList() + goldenDirs + nestedProjectDirs(dir, projectDirs.values))
            }
        }

    fun declaredProjectPaths(project: Project): Set<String> =
        project.configurations.flatMapTo(sortedSetOf()) { configuration ->
            configuration.dependencies.withType(ProjectDependency::class.java).map { it.path }
        }

    fun trackedPaths(self: String, runtime: Set<String>, declared: Map<String, Collection<String>>): Set<String> {
        val tracked = runtime.toSortedSet()
        val pending = ArrayDeque(declared[self].orEmpty().filter { it !in runtime })
        while (pending.isNotEmpty()) {
            val path = pending.removeFirst()
            if (tracked.add(path)) {
                pending.addAll(declared[path].orEmpty())
            }
        }
        return tracked - self
    }

    fun projectPaths(root: ResolvedComponentResult): Set<String> {
        val buildPath = (root.id as? ProjectComponentIdentifier)?.build?.buildPath
        val seen = HashSet<ComponentIdentifier>()
        val pending = ArrayDeque(listOf(root))
        val paths = sortedSetOf<String>()
        while (pending.isNotEmpty()) {
            val component = pending.removeLast()
            val id = component.id
            if (seen.add(id)) {
                if (id is ProjectComponentIdentifier && id.build.buildPath == buildPath && component != root) {
                    paths += id.projectPath
                }
                component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { pending.addLast(it.selected) }
            }
        }
        return paths
    }
}
