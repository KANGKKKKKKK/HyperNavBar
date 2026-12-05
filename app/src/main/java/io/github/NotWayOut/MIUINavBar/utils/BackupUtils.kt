package io.github.NotWayOut.MIUINavBar.utils

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import io.github.NotWayOut.MIUINavBar.config.BackupCodec

/** Blocking document operations. Call on an IO worker; UI reporting belongs to the Activity. */
object BackupUtils {
    fun backupFileName(): String = "HyperNavBar_configs_${System.currentTimeMillis()}.json"

    fun handleCreateDocument(context: Context, prefs: SharedPreferences, uri: Uri) {
        val bytes = BackupCodec.encode(prefs.all).toByteArray(Charsets.UTF_8)
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "无法打开备份文档写入" }
            .use { it.write(bytes) }
    }

    fun handleReadDocument(context: Context, prefs: SharedPreferences, uri: Uri) {
        val displayName = context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
        }
        require(displayName == null || displayName.endsWith(".json", ignoreCase = true)) {
            "请选择 .json 配置文件"
        }
        val text = checkNotNull(context.contentResolver.openInputStream(uri)) { "无法打开备份文档读取" }
            .use(BackupCodec::readBounded)
        val validated = BackupCodec.decode(text)
        // No editor is created until the entire document has passed validation. One transaction,
        // no clear(): old sparse backups merge and unrelated preferences remain untouched.
        val editor = prefs.edit()
        for ((key, value) in validated) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
            }
        }
        check(editor.commit()) { "配置存储未确认写入成功，请重试" }
    }
}
