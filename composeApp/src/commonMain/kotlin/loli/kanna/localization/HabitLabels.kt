package loli.kanna.localization

import androidx.compose.runtime.Composable
import loli.kanna.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource as composeStringResource

/** Reads the language preference explicitly, so iOS strings refresh without resetting navigation. */
@Composable
fun appStringResource(resource: StringResource, vararg args: Any): String {
    LocalAppLanguageTag.current
    return composeStringResource(resource, *args)
}

@Composable
fun frequencyLabel(storedValue: String): String = when (storedValue) {
    "Hàng ngày" -> appStringResource(Res.string.habit_daily)
    "Tùy chỉnh" -> appStringResource(Res.string.habit_custom)
    "Ngày cụ thể" -> appStringResource(Res.string.habit_specific)
    else -> storedValue
}

@Composable
fun weekdayLabel(isoDay: Int): String = appStringResource(when (isoDay) {
    1 -> Res.string.habit_day_1
    2 -> Res.string.habit_day_2
    3 -> Res.string.habit_day_3
    4 -> Res.string.habit_day_4
    5 -> Res.string.habit_day_5
    6 -> Res.string.habit_day_6
    else -> Res.string.habit_day_7
})

/** Legacy ScreenModels expose strings. Map them here without putting resources in business logic. */
@Composable
fun localizedHabitError(message: String): String = appStringResource(when (message) {
    "Nhập tên thói quen" -> Res.string.habit_name_error
    "Mục tiêu phải là số nguyên lớn hơn 0" -> Res.string.habit_goal_error
    "Chọn ít nhất một thứ" -> Res.string.habit_weekday_error
    "Chọn ít nhất một ngày" -> Res.string.habit_date_error
    "Không tải được thói quen. Hãy quay lại và thử lại." -> Res.string.habit_load_error
    "Chưa lưu được. Vui lòng thử lại." -> Res.string.habit_save_error
    "Chưa xóa được thói quen. Vui lòng thử lại." -> Res.string.habit_delete_error
    "Không cập nhật được tiến độ. Vui lòng thử lại." -> Res.string.habit_progress_error
    else -> Res.string.habit_generic_error
})
