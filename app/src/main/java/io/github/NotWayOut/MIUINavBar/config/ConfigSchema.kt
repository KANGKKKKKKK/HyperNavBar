package io.github.NotWayOut.MIUINavBar.config

/** 模块与 SystemUI 进程共享的配置组名 */
const val PREFS_GROUP = "chen_main_settings"

/** 小白条动画总开关 */
const val KEY_HOME_HANDLE_ANIM = "chen_home_handle_anim"

/** 沿用 MIUI Extra 的负向选项，默认启用横向跟手。 */
const val KEY_HOME_HANDLE_DISABLE_MOVE_EVENT = "home_handle_disable_move_event"

/** 沉浸式手势栏（手势栏不再占位） */
const val KEY_HOME_HANDLE_NO_SPACE = "chen_home_handle_no_space"

/** 在小白条上应用模糊材质 */
const val KEY_HOME_HANDLE_BLUR_EFFECT = "chen_home_handle_blur_effect"

/** 在桌面时强制使用透明度调整 */
const val KEY_HOME_HANDLE_FORCE_ALPHA_AT_HOME = "home_handle_force_alpha_at_home"

/** 隐藏桌面图标 */
const val KEY_HIDE_LAUNCHER_ICON = "hide_launcher_icon"

/** 小白条动画状态 */
enum class HomeHandleState(val suffix: String) {
    NORMAL("normal"),
    PRESSED("pressed"),
    HOME("home"),
}

/** Pure schema shared by readers, backup validation and UI bounds. No Android dependency. */
object ConfigSchema {
    data class IntegerSpec(val default: Int, val range: IntRange)

    val booleanDefaults: Map<String, Boolean> = linkedMapOf(
        KEY_HOME_HANDLE_ANIM to false,
        KEY_HOME_HANDLE_DISABLE_MOVE_EVENT to false,
        KEY_HOME_HANDLE_NO_SPACE to false,
        KEY_HOME_HANDLE_BLUR_EFFECT to false,
        KEY_HOME_HANDLE_FORCE_ALPHA_AT_HOME to false,
        KEY_HIDE_LAUNCHER_ICON to false,
    )
    val integers: Map<String, IntegerSpec> = buildMap {
        for (state in HomeHandleState.entries) {
            val fields = linkedMapOf(
                "transdegree" to IntegerSpec(30, 0..100),
                "scalex" to IntegerSpec(100, 0..200),
                "scaley" to IntegerSpec(100, 0..200),
                "offsetx" to IntegerSpec(0, -1000..1000),
                "offsety" to IntegerSpec(0, -15..50),
                "duration_alpha" to IntegerSpec(600, 0..3000),
                "duration_scale" to IntegerSpec(600, 0..3000),
                "duration_xy" to IntegerSpec(600, 0..3000),
            )
            for ((field, spec) in fields) put("home_handle_setting_${field}_${state.suffix}", spec)
        }
    }
    val keys: Set<String> = booleanDefaults.keys + integers.keys

    val backupKeys: Set<String> = keys - KEY_HIDE_LAUNCHER_ICON

    fun booleanValue(key: String, value: Any?): Boolean =
        value as? Boolean ?: booleanDefaults.getValue(key)

    // Read-side recovery: wrong storage type -> default; valid Int out of bounds -> clamp.
    fun intValue(key: String, value: Any?): Int = integers.getValue(key).let {
        (value as? Int ?: it.default).coerceIn(it.range)
    }

    fun normalize(values: Map<String, *>): Map<String, Any> = buildMap {
        for (key in booleanDefaults.keys) put(key, booleanValue(key, values[key]))
        for (key in integers.keys) put(key, intValue(key, values[key]))
    }

    /** Import-side validation is strict, unlike recovery of persisted preferences. */
    fun validateImport(values: Map<String, *>, complete: Boolean): Map<String, Any> {
        if (complete) require(values.keys.containsAll(backupKeys)) { "完整快照缺少配置字段" }
        val result = linkedMapOf<String, Any>()
        for ((key, value) in values) {
            if (key !in backupKeys) continue
            when (key) {
                in booleanDefaults -> {
                    require(value is Boolean) { "$key 必须是布尔值" }
                    result[key] = value
                }
                in integers -> {
                    require(value is Int && value in integers.getValue(key).range) {
                        "$key 必须是 ${integers.getValue(key).range} 范围内的整数"
                    }
                    result[key] = value
                }
            }
        }
        require(result.isNotEmpty()) { "未找到可识别的配置字段" }
        return result
    }
}
