package it.officina.arch

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.ext.list.withNameStartingWith
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.jupiter.api.Test

/**
 * Hexagonal Architecture Guardrails enforced automatically during `./gradlew check` (ADR-0001).
 */
class HexagonalArchitectureTest {

    @Test
    fun `hexagonal core modules must have zero framework or infrastructure imports`() {
        val forbiddenPrefixes = listOf(
            "app.cash.sqldelight",
            "androidx.compose",
            "io.ktor",
            "org.koin",
            "java.sql",
            "java.io.File",
        )

        Konsist.scopeFromProduction()
            .files
            .filter { file ->
                file.path.contains("/kernel-api/") ||
                    file.path.contains("/kernel-domain/") ||
                    file.path.contains("/modules-lego/")
            }
            .assertFalse(additionalMessage = "Il Centro Esagonale non può importare framework o infrastruttura") { file ->
                file.imports.any { imp -> forbiddenPrefixes.any { prefix -> imp.name.startsWith(prefix) } }
            }
    }

    @Test
    fun `desktop-ui and ui-grid must never import SQLite, adapters, Koin, or java_io_File`() {
        val forbiddenPrefixes = listOf(
            "app.cash.sqldelight",
            "java.sql",
            "java.io.File",
            "it.officina.adapter",
            "org.koin",
        )

        Konsist.scopeFromProduction()
            .files
            .filter { file ->
                file.path.contains("/desktop-ui/") || file.path.contains("/ui-grid/")
            }
            .assertFalse(additionalMessage = "desktop-ui e ui-grid devono dipendere solo dai Porti (kernel-api)") { file ->
                file.imports.any { imp -> forbiddenPrefixes.any { prefix -> imp.name.startsWith(prefix) } }
            }
    }

    @Test
    fun `ui-grid must never use Java reflection`() {
        Konsist.scopeFromProduction()
            .files
            .filter { it.path.contains("/ui-grid/") }
            .assertFalse(additionalMessage = "Vietato usare java.lang.reflect in :ui-grid") { file ->
                file.imports.any { it.name.startsWith("java.lang.reflect") }
            }
    }

    @Test
    fun `repository port list queries must return PagedResult`() {
        Konsist.scopeFromProduction()
            .interfaces()
            .filter { it.name.endsWith("RepositoryPort") }
            .flatMap { it.functions() }
            .withNameStartingWith("list")
            .filterNot { it.name == "listPhotos" || it.name == "listAssignmentsForSetup" }
            .assertTrue(additionalMessage = "Le query di lista principali devono usare PagedResult (cursor pagination)") { fn ->
                fn.returnType?.name?.startsWith("PagedResult") == true
            }
    }
}
