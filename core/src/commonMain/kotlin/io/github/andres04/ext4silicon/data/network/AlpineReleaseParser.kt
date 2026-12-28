package io.github.andres04.ext4silicon.data.network

import io.github.andres04.ext4silicon.domain.model.AlpineRelease

object AlpineReleaseParser {

    fun parseReleaseManifest(
        yaml: String,
        baseDirectoryUrl: String,
        targetFlavor: String = AlpineRelease.TARGET_FLAVOR,
    ): Result<AlpineRelease> {
        val entries = parseEntries(yaml)
        if (entries.isEmpty()) {
            return Result.failure(
                IllegalStateException("El manifiesto latest-releases.yaml de Alpine está vacío o no es válido."),
            )
        }

        val normalizedBase = baseDirectoryUrl.trimEnd('/') + "/"
        val selectedEntry = entries.firstOrNull { it["flavor"] == targetFlavor }
            ?: return Result.failure(
                IllegalStateException("No se encontró '$targetFlavor' en el manifiesto oficial de Alpine Linux."),
            )

        val flavor = selectedEntry["flavor"].orEmpty()
        val arch = selectedEntry["arch"].orEmpty()
        val branch = selectedEntry["branch"].orEmpty()
        val version = selectedEntry["version"].orEmpty()
        val fileName = selectedEntry["file"] ?: selectedEntry["iso"].orEmpty()
        val sizeBytes = selectedEntry["size"]?.toLongOrNull() ?: 0L
        val sha256 = selectedEntry["sha256"].orEmpty()
        val releaseDate = selectedEntry["date"].orEmpty()

        if (fileName.isBlank() || sha256.isBlank() || sizeBytes <= 0L) {
            return Result.failure(
                IllegalStateException("La entrada '$flavor' en latest-releases.yaml no contiene archivo, tamaño o SHA-256 válidos."),
            )
        }

        return Result.success(
            AlpineRelease(
                flavor = flavor,
                arch = arch.ifBlank { AlpineRelease.TARGET_ARCH },
                branch = branch.ifBlank { "latest-stable" },
                version = version.ifBlank { "desconocida" },
                fileName = fileName,
                downloadUrl = normalizedBase + fileName,
                sizeBytes = sizeBytes,
                sha256 = sha256.lowercase(),
                releaseDate = releaseDate,
            ),
        )
    }

    internal fun parseEntries(yaml: String): List<Map<String, String>> {
        val entries = mutableListOf<Map<String, String>>()
        var current = mutableMapOf<String, String>()
        var blockScalarIndent: Int? = null

        fun flushCurrent() {
            if (current.isNotEmpty()) {
                entries.add(current)
                current = mutableMapOf()
            }
        }

        for (rawLine in yaml.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue
            }
            if (trimmed == "---" || trimmed == "...") {
                blockScalarIndent = null
                if (trimmed == "...") flushCurrent()
                continue
            }

            val leadingSpaces = rawLine.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)

            // Alpine's real YAML places "-" on its own line
            if (leadingSpaces == 0 && trimmed == "-") {
                blockScalarIndent = null
                flushCurrent()
                continue
            }

            if (leadingSpaces == 0 && rawLine.startsWith("- ")) {
                blockScalarIndent = null
                flushCurrent()
                parseKeyValue(rawLine.removePrefix("- ").trim())?.let { (k, v) ->
                    if (v == "|") {
                        blockScalarIndent = 2
                    } else {
                        current[k] = v
                    }
                }
                continue
            }

            val activeBlockIndent = blockScalarIndent
            if (activeBlockIndent != null) {
                if (leadingSpaces > activeBlockIndent) {
                    continue
                }
                blockScalarIndent = null
            }

            if (leadingSpaces > 0) {
                parseKeyValue(trimmed)?.let { (k, v) ->
                    if (v == "|") {
                        blockScalarIndent = leadingSpaces
                    } else {
                        current[k] = v
                    }
                }
            }
        }

        flushCurrent()
        return entries
    }

    private fun parseKeyValue(line: String): Pair<String, String>? {
        val colonIndex = line.indexOf(':')
        if (colonIndex <= 0) return null
        val key = line.substring(0, colonIndex).trim()
        val rawValue = line.substring(colonIndex + 1).trim()
        val unquoted = rawValue.removeSurrounding("\"").removeSurrounding("'")
        return key to unquoted
    }
}
