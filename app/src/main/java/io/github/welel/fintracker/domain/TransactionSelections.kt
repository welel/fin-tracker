package io.github.welel.fintracker.domain

internal enum class TagMatch {
    OR,
    AND,
}

internal data class TransactionSelections(
    val categoryIds: Set<String> = emptySet(),
    val tagIds: Set<String> = emptySet(),
    val tagMatch: TagMatch = TagMatch.OR,
) {
    fun matches(categoryId: String, hasTag: (String) -> Boolean): Boolean =
        (categoryIds.isEmpty() || categoryId in categoryIds) &&
            when {
                tagIds.isEmpty() -> true
                tagMatch == TagMatch.AND -> tagIds.all(hasTag)
                else -> tagIds.any(hasTag)
            }

    fun retain(
        availableCategories: Set<String>,
        availableTags: Set<String>,
    ): TransactionSelections =
        copy(categoryIds = categoryIds intersect availableCategories)
            .withTags(tagIds intersect availableTags)

    fun withTags(ids: Set<String>): TransactionSelections =
        copy(tagIds = ids, tagMatch = if (ids.size < 2) TagMatch.OR else tagMatch)
}
