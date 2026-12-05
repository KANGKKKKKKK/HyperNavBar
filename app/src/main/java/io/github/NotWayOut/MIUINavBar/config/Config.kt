package io.github.NotWayOut.MIUINavBar.config

import android.content.Context
import android.content.SharedPreferences
import io.github.NotWayOut.MIUINavBar.App
import io.github.NotWayOut.MIUINavBar.BuildConfig

/** 配置变更广播：设置页写入配置后通知 SystemUI 立即重新读取 */
const val ACTION_CONFIG_CHANGED = BuildConfig.APPLICATION_ID + ".action.CONFIG_CHANGED"

/** 小白条一组动画参数 */
data class HomeHandleSettings(
    val transDegree: Int,
    val scaleX: Float,
    val scaleY: Float,
    val offsetX: Float,
    val offsetY: Float,
    val alphaAnimDuration: Long,
    val scaleAnimDuration: Long,
    val xyAnimDuration: Long,
) {
    companion object {
        fun from(prefs: SharedPreferences, state: HomeHandleState): HomeHandleSettings {
            val s = state.suffix
            val values = ConfigSchema.normalize(prefs.all)
            fun value(part: String) = values["home_handle_setting_${part}_$s"] as Int
            return HomeHandleSettings(
                transDegree = value("transdegree"),
                scaleX = value("scalex") / 100f,
                scaleY = value("scaley") / 100f,
                offsetX = value("offsetx").toFloat(),
                offsetY = value("offsety").toFloat(),
                alphaAnimDuration = value("duration_alpha").toLong(),
                scaleAnimDuration = value("duration_scale").toLong(),
                xyAnimDuration = value("duration_xy").toLong(),
            )
        }
    }
}

/**
 * 模块自身进程中的可写配置。
 *
 * 必须通过 XposedService 的远程首选项写入：libxposed 的远程配置存储于框架数据库中，
 * 被 Hook 进程经 getRemotePreferences 读取的正是该存储；直接写模块私有 shared_prefs
 * 文件不会被 Hook 侧看到。框架未绑定时只读本地旧值，不迁移、不允许写入。
 */
fun localConfig(context: Context, requireConnected: Boolean = false): SharedPreferences {
    val service = App.mService
    check(!requireConnected || service != null) { context.getString(io.github.NotWayOut.MIUINavBar.R.string.settings_connection_required) }
    return SafeConfigPreferences(
        service?.getRemotePreferences(PREFS_GROUP)
            ?: context.getSharedPreferences(PREFS_GROUP, Context.MODE_PRIVATE),
        canWrite = { service != null && App.mService === service },
    )
}

/** Typed reads never cast malformed persisted values. Writes/listeners still use the real store. */
class SafeConfigPreferences(
    private val delegate: SharedPreferences,
    private val canWrite: () -> Boolean = { true },
) : SharedPreferences by delegate {
    override fun edit(): SharedPreferences.Editor {
        check(canWrite()) { "框架未连接，设置未保存；请连接框架后重试" }
        val editor = delegate.edit()
        return object : SharedPreferences.Editor by editor {
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply { editor.putBoolean(key, value) }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply { editor.putInt(key, value) }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply { editor.putLong(key, value) }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply { editor.putFloat(key, value) }
            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply { editor.putString(key, value) }
            override fun putStringSet(key: String?, value: MutableSet<String>?): SharedPreferences.Editor = apply { editor.putStringSet(key, value) }
            override fun remove(key: String?): SharedPreferences.Editor = apply { editor.remove(key) }
            override fun clear(): SharedPreferences.Editor = apply { editor.clear() }
            override fun commit(): Boolean {
                check(canWrite()) { "框架连接已变化，设置未保存；请重试" }
                return editor.commit()
            }
            override fun apply() {
                check(canWrite()) { "框架连接已变化，设置未保存；请重试" }
                editor.apply()
            }
        }
    }
    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        if (key in ConfigSchema.booleanDefaults) ConfigSchema.booleanValue(key!!, delegate.all[key])
        else delegate.all[key] as? Boolean ?: defValue

    override fun getInt(key: String?, defValue: Int): Int =
        if (key in ConfigSchema.integers) ConfigSchema.intValue(key!!, delegate.all[key])
        else delegate.all[key] as? Int ?: defValue
}

fun readConfigBoolean(prefs: SharedPreferences, key: String): Boolean =
    ConfigSchema.booleanValue(key, prefs.all[key])
