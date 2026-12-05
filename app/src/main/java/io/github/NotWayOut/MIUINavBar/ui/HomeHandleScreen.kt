package io.github.NotWayOut.MIUINavBar.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.NotWayOut.MIUINavBar.R
import io.github.NotWayOut.MIUINavBar.config.KEY_HIDE_LAUNCHER_ICON
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_ANIM
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_BLUR_EFFECT
import io.github.NotWayOut.MIUINavBar.config.KEY_HOME_HANDLE_NO_SPACE
import io.github.NotWayOut.MIUINavBar.utils.BackupUtils

/** 小白条与手势栏主设置页。 */
@Composable
fun HomeHandleScreen(
    onNavigateToCustomAnim: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onHideIconChange: (Boolean) -> Unit,
    onRestartSystemUi: () -> Unit,
    onCreateBackupDocument: (String) -> Unit,
    onPickDocument: () -> Unit,
) {
    val prefs = rememberSharedPreferences()
    val version = PrefsState.version.intValue
    var masterEnabled by remember(prefs, version) {
        mutableStateOf(prefs.getBoolean(KEY_HOME_HANDLE_ANIM, false))
    }
    var showRestartDialog by remember { mutableStateOf(false) }

    SettingsScaffold(title = stringResource(R.string.app_name)) {
        item(key = "framework") { FrameworkStatusCard() }
        item(key = "home_handle") {
            SettingsGroup(stringResource(R.string.home_handle_header)) {
                SwitchRow(
                    key = KEY_HOME_HANDLE_ANIM,
                    title = stringResource(R.string.chen_home_handle_anim_title),
                    onCheckedChange = { masterEnabled = it },
                )
                SettingsDivider()
                SwitchRow(
                    key = KEY_HOME_HANDLE_NO_SPACE,
                    title = stringResource(R.string.chen_home_handle_no_space_title),
                    summary = stringResource(R.string.chen_home_handle_no_space_summary),
                    enabled = masterEnabled,
                )
                SettingsDivider()
                ArrowRow(
                    title = stringResource(R.string.home_handle_anim_custom_title),
                    enabled = masterEnabled,
                    onClick = onNavigateToCustomAnim,
                )
                SettingsDivider()
                SwitchRow(
                    key = KEY_HOME_HANDLE_BLUR_EFFECT,
                    title = stringResource(R.string.chen_home_handle_blur_effect_title),
                    summary = stringResource(R.string.chen_home_handle_blur_effect_summary),
                    enabled = masterEnabled,
                )
            }
        }
        item(key = "tools") {
            SettingsGroup(stringResource(R.string.settings_module_tools)) {
                SwitchRow(
                    key = KEY_HIDE_LAUNCHER_ICON,
                    title = stringResource(R.string.hide_launcher_icon),
                    onCheckedChange = onHideIconChange,
                )
                SettingsDivider()
                ArrowRow(
                    title = stringResource(R.string.restart_systemui),
                    summary = stringResource(R.string.need_restart_systemui),
                    onClick = { showRestartDialog = true },
                )
                SettingsDivider()
                ArrowRow(
                    title = stringResource(R.string.backup),
                    onClick = { onCreateBackupDocument(BackupUtils.backupFileName()) },
                )
                SettingsDivider()
                ArrowRow(title = stringResource(R.string.restore), onClick = onPickDocument)
                SettingsDivider()
                ArrowRow(title = stringResource(R.string.about_title), onClick = onNavigateToAbout)
            }
        }
    }
    ConfirmDialog(
        show = showRestartDialog,
        title = stringResource(R.string.restart_systemui),
        summary = stringResource(R.string.restart_systemui_confirm),
        onDismiss = { showRestartDialog = false },
        onConfirm = {
            showRestartDialog = false
            onRestartSystemUi()
        },
    )
}
