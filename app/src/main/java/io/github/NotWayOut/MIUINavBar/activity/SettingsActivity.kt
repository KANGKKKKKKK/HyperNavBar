package io.github.NotWayOut.MIUINavBar.activity

import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import io.github.NotWayOut.MIUINavBar.App
import io.github.NotWayOut.MIUINavBar.R
import io.github.NotWayOut.MIUINavBar.config.KEY_HIDE_LAUNCHER_ICON
import io.github.NotWayOut.MIUINavBar.config.localConfig
import io.github.NotWayOut.MIUINavBar.ui.PrefsState
import io.github.NotWayOut.MIUINavBar.ui.notifySystemUiConfigChanged
import io.github.NotWayOut.MIUINavBar.ui.SettingsActions
import io.github.NotWayOut.MIUINavBar.ui.SettingsApp
import io.github.NotWayOut.MIUINavBar.utils.BackupUtils
import io.github.NotWayOut.MIUINavBar.utils.userFacingError
import java.io.IOException
import java.util.concurrent.Executors

class SettingsActivity : ComponentActivity() {

    private val documentIo = Executors.newSingleThreadExecutor()

    private val launcherComponent get() = ComponentName(this, "$packageName.launcher")

    private val createDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let { handleDocument(it, importing = false) }
    }

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { handleDocument(it, importing = true) }
    }

    private fun handleDocument(uri: Uri, importing: Boolean) {
        documentIo.execute {
            val result = runCatching {
                check(App.mService != null) { getString(R.string.settings_connection_required) }
                val prefs = localConfig(this, requireConnected = true)
                if (importing) BackupUtils.handleReadDocument(this, prefs, uri)
                else BackupUtils.handleCreateDocument(this, prefs, uri)
            }
            runOnUiThread {
                // A committed restore must refresh consumers even after this Activity exits.
                // Keep Compose state updates on main; only the presentation is lifecycle-bound.
                if (result.isSuccess && importing) {
                    PrefsState.notifyChanged()
                    notifySystemUiConfigChanged(applicationContext)
                }
                if (isDestroyed || isFinishing) return@runOnUiThread
                val message = if (result.isSuccess) {
                    getString(if (importing) R.string.restore_success else R.string.backup_success)
                } else {
                    val prefix = getString(if (importing) R.string.restore_failed else R.string.backup_failed)
                    getString(R.string.error_with_detail, prefix, userFacingError(result.exceptionOrNull()))
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroy() {
        // Finish any in-flight transaction, but never report into a destroyed Activity.
        documentIo.shutdown()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SettingsApp(
                actions = SettingsActions(
                    onCreateBackupDocument = { fileName ->
                        createDocumentLauncher.launch(fileName)
                    },
                    onPickDocument = {
                        // 仅显示 JSON 配置文件；具体后缀由 BackupUtils 校验
                        openDocumentLauncher.launch(arrayOf("application/json"))
                    },
                    onHideIconChange = { hidden -> setLauncherIconHidden(hidden) },
                    onRestartSystemUi = { restartSystemUi() },
                )
            )
        }
    }

    override fun onResume() {
        super.onResume()
        syncLauncherIcon()
    }

    private fun syncLauncherIcon() {
        if (App.mService == null) return
        // 恢复界面时同步隐藏图标开关状态（其它入口也可能修改过）
        val hidden = runCatching {
            localConfig(this, requireConnected = true).getBoolean(KEY_HIDE_LAUNCHER_ICON, false)
        }.getOrNull() ?: return
        val enabled = packageManager.getComponentEnabledSetting(launcherComponent)
        val isEnabled = enabled == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        if ((enabled == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && hidden) ||
            (enabled != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && isEnabled == hidden)
        ) {
            setLauncherIconHidden(hidden)
        }
    }

    private fun setLauncherIconHidden(hidden: Boolean) {
        val newState = if (hidden) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        packageManager.setComponentEnabledSetting(
            launcherComponent,
            newState,
            PackageManager.DONT_KILL_APP
        )
    }

    private fun restartSystemUi() {
        Thread {
            runCatching {
                val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "killall com.android.systemui"))
                process.waitFor()
                if (process.exitValue() != 0) throw IOException("exit code ${process.exitValue()}")
            }.onFailure {
                runOnUiThread {
                    Toast.makeText(this, R.string.restart_failed, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}
