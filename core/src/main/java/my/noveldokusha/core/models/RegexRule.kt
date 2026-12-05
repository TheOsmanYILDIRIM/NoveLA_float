package my.noveldokusha.core.models

import kotlinx.serialization.Serializable

@Serializable
data class RegexRule(
    val pattern: String,
    val replacement: String = "",
    val isEnabled: Boolean = true,
    val description: String = "",
    val wholeWordsOnly: Boolean = false,
    val foregroundColor: String = "",
    val batchId: String = "",
    val batchName: String = ""
) {
    val isColorRule: Boolean get() = foregroundColor.isNotEmpty()
    // Preserve old installed Pinyin rules without changing their patterns or order.
    val groupId: String get() = batchId.ifBlank {
        if (description.startsWith("[TR-PINYIN v1] ")) "pinyin-tr-v1" else ""
    }
    val groupName: String get() = if (groupId == "pinyin-tr-v1") "Turkish Pinyin" else batchName
    /**
     * Pattern actually used for matching.
     *
     * Word boundaries are added with lookarounds instead of `\b` because `\b` is
     * ASCII-only on desktop JVM, while Android matches through ICU where it is
     * Unicode-aware - the same pattern must behave identically in both places.
     */
    val effectivePattern: String
        get() = if (wholeWordsOnly) "(?<![\\p{L}\\p{N}_])(?:$pattern)(?![\\p{L}\\p{N}_])" else pattern
}