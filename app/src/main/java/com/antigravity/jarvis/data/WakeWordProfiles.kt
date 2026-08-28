package com.antigravity.jarvis.data

/** Keeps built-in assistant names isolated so selecting one profile cannot activate another. */
object WakeWordProfiles {
    private val families = listOf(
        listOf("джарвис", "жарвис", "jarvis"),
        listOf("дипсик", "дипсиг", "deepseek"),
        listOf("алиса", "алисса", "alisa"),
        listOf("пятница", "friday")
    )

    private val allBuiltInAliases = families.flatten().toSet()

    fun aliasesFor(assistantName: String): List<String> {
        val normalizedName = normalize(assistantName).ifBlank { "джарвис" }
        return families.firstOrNull { normalizedName in it } ?: listOf(normalizedName)
    }

    fun resolve(assistantName: String, customWords: String): List<String> {
        val selectedAliases = aliasesFor(assistantName)
        val userAliases = customWords.split(',', ';', '\n')
            .map(::normalize)
            .filter { it.isNotBlank() && it !in allBuiltInAliases }

        return (selectedAliases + userAliases).distinct()
    }

    fun editorValue(assistantName: String, customWords: String): String =
        resolve(assistantName, customWords).joinToString(", ")

    private fun normalize(value: String): String =
        value.trim().lowercase().replace('ё', 'е')
}
