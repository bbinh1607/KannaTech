package loli.kanna.jobtracker.presentation.habit.home

import com.example.shared.domain.model.HabitItem
import com.example.shared.domain.model.HabitType

internal enum class HabitStatusFilter { ALL, ACTIVE, COMPLETED }
internal enum class HabitSort { DEFAULT, NAME, REMINDER, INCOMPLETE_FIRST }

internal data class HabitListOptions(
    val status: HabitStatusFilter = HabitStatusFilter.ALL,
    val sort: HabitSort = HabitSort.DEFAULT,
    val group: String = "",
    val type: HabitType? = null,
    val pinnedOnly: Boolean = false,
) {
    val isDefault: Boolean get() = this == HabitListOptions()

    fun applyTo(items: List<HabitItem>, query: String): List<HabitItem> {
        val term = query.trim().searchKey()
        val order = when (sort) {
            HabitSort.DEFAULT -> compareBy<HabitItem> { it.habit.plan.group }.thenByDescending { it.habit.createdAt }
            HabitSort.NAME -> compareBy { it.habit.name.lowercase() }
            HabitSort.REMINDER -> compareBy<HabitItem> { it.habit.reminderTime == null }.thenBy { it.habit.reminderTime }
            HabitSort.INCOMPLETE_FIRST -> compareBy { it.isCompleted }
        }
        return items.filter { item ->
            val habit = item.habit
            (group.isEmpty() || habit.plan.group == group) &&
                (type == null || habit.habitType == type) &&
                (!pinnedOnly || habit.plan.pinned) &&
                (habit.name.searchKey().contains(term) || habit.plan.group.searchKey().contains(term)) &&
                when (status) {
                    HabitStatusFilter.ALL -> true
                    HabitStatusFilter.ACTIVE -> !item.isCompleted
                    HabitStatusFilter.COMPLETED -> item.isCompleted
                }
        }.sortedWith(compareByDescending<HabitItem> { it.habit.plan.pinned }.then(order))
    }
}

private val vietnameseLetters = mapOf(
    'a' to "àáạảãâầấậẩẫăằắặẳẵ",
    'e' to "èéẹẻẽêềếệểễ",
    'i' to "ìíịỉĩ",
    'o' to "òóọỏõôồốộổỗơờớợởỡ",
    'u' to "ùúụủũưừứựửữ",
    'y' to "ỳýỵỷỹ",
    'd' to "đ",
).flatMap { (plain, accented) -> accented.map { it to plain } }.toMap()

private fun String.searchKey(): String = buildString(length) {
    this@searchKey.lowercase().forEach { char ->
        if (char !in '\u0300'..'\u036f') append(vietnameseLetters[char] ?: char)
    }
}
