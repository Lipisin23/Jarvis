package com.antigravity.jarvis.tools

data class AppMatchCandidate(
    val name: String,
    val packageName: String,
    val aliases: List<String> = emptyList()
)

data class RankedAppMatch(
    val candidate: AppMatchCandidate,
    val confidence: Double
)

/** Fuzzy matching for ASR errors, slang aliases and Cyrillic renderings of Latin names. */
object AppNameMatcher {
    fun rank(query: String, candidates: List<AppMatchCandidate>): List<RankedAppMatch> {
        val queryVariants = variants(query)
        if (queryVariants.isEmpty()) return emptyList()

        return candidates.map { candidate ->
            val names = buildList {
                add(candidate.name)
                addAll(candidate.aliases)
                add(candidate.packageName.substringAfterLast('.'))
            }.flatMap(::variants).distinct()

            val score = queryVariants.maxOf { left ->
                names.maxOfOrNull { right -> similarity(left, right) } ?: 0.0
            }
            RankedAppMatch(candidate, score)
        }.sortedByDescending { it.confidence }
    }

    fun isConfident(ranked: List<RankedAppMatch>): Boolean {
        val best = ranked.firstOrNull() ?: return false
        if (best.confidence < 0.76) return false
        val second = ranked.getOrNull(1)?.confidence ?: 0.0
        val exactAndUnique = best.confidence >= 0.97 && second < 0.90
        return exactAndUnique || best.confidence - second >= 0.08
    }

    private fun variants(value: String): List<String> {
        val normalized = value.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
        if (normalized.isBlank()) return emptyList()
        val transliterated = transliterateRussian(normalized)
        return listOf(
            normalized,
            normalized.replace(" ", ""),
            transliterated,
            transliterated.replace(" ", "")
        ).filter(String::isNotBlank).distinct()
    }

    private fun similarity(left: String, right: String): Double {
        if (left == right) return 1.0
        if (left.length >= 3 && right.length >= 3 &&
            (left.contains(right) || right.contains(left))
        ) {
            val lengthPenalty = kotlin.math.abs(left.length - right.length)
                .toDouble() / maxOf(left.length, right.length)
            return 0.92 - lengthPenalty.coerceAtMost(0.12)
        }

        val maxLength = maxOf(left.length, right.length)
        if (maxLength == 0) return 1.0
        return 1.0 - levenshtein(left, right).toDouble() / maxLength
    }

    private fun levenshtein(left: String, right: String): Int {
        var previous = IntArray(right.length + 1) { it }
        for (i in left.indices) {
            val current = IntArray(right.length + 1)
            current[0] = i + 1
            for (j in right.indices) {
                val replaceCost = if (left[i] == right[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + replaceCost
                )
            }
            previous = current
        }
        return previous[right.length]
    }

    private fun transliterateRussian(value: String): String = buildString {
        value.forEach { char ->
            append(
                when (char) {
                    'а' -> "a"; 'б' -> "b"; 'в' -> "v"; 'г' -> "g"; 'д' -> "d"
                    'е' -> "e"; 'ж' -> "zh"; 'з' -> "z"; 'и' -> "i"; 'й' -> "i"
                    'к' -> "k"; 'л' -> "l"; 'м' -> "m"; 'н' -> "n"; 'о' -> "o"
                    'п' -> "p"; 'р' -> "r"; 'с' -> "s"; 'т' -> "t"; 'у' -> "u"
                    'ф' -> "f"; 'х' -> "h"; 'ц' -> "c"; 'ч' -> "ch"; 'ш' -> "sh"
                    'щ' -> "sh"; 'ы' -> "y"; 'э' -> "e"; 'ю' -> "yu"; 'я' -> "ya"
                    'ъ', 'ь' -> ""
                    else -> char.toString()
                }
            )
        }
    }
}
