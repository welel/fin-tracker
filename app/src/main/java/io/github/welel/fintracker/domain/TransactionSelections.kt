package io.github.welel.fintracker.domain

internal enum class TagMatch {
    OR,
    AND,
}

internal data class TransactionSelections(
    val categoryIds: Set<String> = emptySet(),
    val tagIds: Set<String> = emptySet(),
    val tagMatch: TagMatch = TagMatch.OR,
    val includeUntagged: Boolean = false,
) {
    val hasTagFilter: Boolean
        get() = includeUntagged || tagIds.isNotEmpty()

    fun matches(categoryId: String, untagged: Boolean, hasTag: (String) -> Boolean): Boolean =
        (categoryIds.isEmpty() || categoryId in categoryIds) &&
            when {
                !hasTagFilter -> true
                untagged -> includeUntagged
                tagIds.isEmpty() -> false
                tagMatch == TagMatch.AND -> tagIds.all(hasTag)
                else -> tagIds.any(hasTag)
            }

    fun retain(
        availableCategories: Set<String>,
        availableTags: Set<String>,
        hasUntagged: Boolean = true,
    ): TransactionSelections =
        copy(
                categoryIds = categoryIds intersect availableCategories,
                includeUntagged = includeUntagged && hasUntagged,
            )
            .withTags(tagIds intersect availableTags)

    fun withTags(ids: Set<String>): TransactionSelections =
        copy(tagIds = ids, tagMatch = if (ids.size < 2) TagMatch.OR else tagMatch)
}
