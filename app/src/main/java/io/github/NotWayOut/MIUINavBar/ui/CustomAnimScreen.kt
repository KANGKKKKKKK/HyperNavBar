package io.github.NotWayOut.MIUINavBar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.NotWayOut.MIUINavBar.R
import io.github.NotWayOut.MIUINavBar.config.HomeHandleSettings
import io.github.NotWayOut.MIUINavBar.config.HomeHandleState
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_FORCE_ALPHA_AT_HOME
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_BLUR_EFFECT
import top.yukonga.miuix.kmp.basic.TabRowWithContour

/** 自定义小白条动画页：每个标签保留原来对应的配置键与范围。 */
@Composable
fun CustomAnimScreen(onBack: () -> Unit) {
    val states = HomeHandleState.entries
    val tabs = listOf(
        stringResource(R.string.normal_state_title),
        stringResource(R.string.pressed_state_title),
        stringResource(R.string.home_state_title),
    )
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val state = states[selected]
    val prefs = rememberSharedPreferences()
    val revision = PrefsState.version.intValue
    var preview by remember(prefs, revision, state) { mutableStateOf(HomeHandleSettings.from(prefs, state)) }
    val blurRequested = remember(prefs, revision, state) {
        prefs.getBoolean(KEY_HOME_HANDLE_BLUR_EFFECT, false) &&
            !(state == HomeHandleState.HOME && prefs.getBoolean(KEY_HOME_HANDLE_FORCE_ALPHA_AT_HOME, false))
    }
    val listState = rememberLazyListState()

    SettingsScaffold(
        title = stringResource(R.string.home_handle_anim_custom_title),
        onBack = onBack,
        listState = listState,
        headerContent = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    TabRowWithContour(
                        tabs = tabs,
                        selectedTabIndex = selected,
                        onTabSelected = { index ->
                            if (index != selected) {
                                selected = index
                                listState.requestScrollToItem(0)
                            }
                        },
                        minWidth = 72.dp,
                    )
                }
            }
        },
    ) {
        item(key = "preview_${state.suffix}") { GesturePreview(preview, canDrag = true, blurRequested = blurRequested) }
        item(key = "appearance_${state.suffix}") {
            SettingsGroup(stringResource(R.string.settings_appearance)) {
                SliderRow(
                    key = "home_handle_setting_transdegree_${state.suffix}",
                    onPreviewChange = { preview = preview.copy(transDegree = it) },
                    title = stringResource(R.string.home_handle_auto_trans_alphaval_title),
                    defaultValue = 30, min = 0, max = 100, unit = "%",
                )
                SettingsDivider()
                SliderRow(
                    key = "home_handle_setting_scalex_${state.suffix}",
                    onPreviewChange = { preview = preview.copy(scaleX = it / 100f) },
                    title = stringResource(R.string.home_handle_scale_x_title),
                    defaultValue = 100, min = 0, max = 200, unit = "%",
                )
                SettingsDivider()
                SliderRow(
                    key = "home_handle_setting_scaley_${state.suffix}",
                    onPreviewChange = { preview = preview.copy(scaleY = it / 100f) },
                    title = stringResource(R.string.home_handle_scale_y_title),
                    defaultValue = 100, min = 0, max = 200, unit = "%",
                )
                SettingsDivider()
                SliderRow(
                    key = "home_handle_setting_offsetx_${state.suffix}",
                    onPreviewChange = { preview = preview.copy(offsetX = it.toFloat()) },
                    title = stringResource(R.string.home_handle_offset_x_title),
                    defaultValue = 0, min = -1000, max = 1000, unit = "px",
                )
                SettingsDivider()
                SliderRow(
                    key = "home_handle_setting_offsety_${state.suffix}",
                    onPreviewChange = { preview = preview.copy(offsetY = it.toFloat()) },
                    title = stringResource(R.string.home_handle_offset_y_title),
                    defaultValue = 0, min = -15, max = 50, unit = "px",
                )
                if (state == HomeHandleState.HOME) {
                    SettingsDivider()
                    SwitchRow(
                        key = KEY_HOME_HANDLE_FORCE_ALPHA_AT_HOME,
                        title = stringResource(R.string.home_handle_force_alpha_at_home_title),
                        summary = stringResource(R.string.home_handle_force_alpha_at_home_summary),
                    )
                }
            }
        }
        item(key = "timing_${state.suffix}") {
            SettingsGroup(stringResource(R.string.settings_animation_timing)) {
                SliderRow(
                    key = "home_handle_setting_duration_alpha_${state.suffix}",
                    onPreviewChange = { preview = preview.copy(alphaAnimDuration = it.toLong()) },
                    title = stringResource(R.string.home_handle_anim_duration_alpha),
                    defaultValue = 600, min = 0, max = 3000, unit = "ms",
                )
                SettingsDivider()
                SliderRow(
                    key = "home_handle_setting_duration_scale_${state.suffix}",
                    onPreviewChange = { preview = preview.copy(scaleAnimDuration = it.toLong()) },
                    title = stringResource(R.string.home_handle_anim_duration_scale),
                    defaultValue = 600, min = 0, max = 3000, unit = "ms",
                )
                SettingsDivider()
                SliderRow(
                    key = "home_handle_setting_duration_xy_${state.suffix}",
                    onPreviewChange = { preview = preview.copy(xyAnimDuration = it.toLong()) },
                    title = stringResource(R.string.home_handle_anim_duration_xy),
                    defaultValue = 600, min = 0, max = 3000, unit = "ms",
                )
            }
        }
    }
}
