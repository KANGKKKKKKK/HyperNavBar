package io.github.NotWayOut.MIUINavBar.config

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Versioned full snapshot; legacy MIUI Extra arrays deliberately merge only supplied keys. */
object BackupCodec {
    const val MAX_BYTES = 256 * 1024
    private const val FORMAT = "HyperNavBar.snapshot"

    fun encode(values: Map<String, *>): String = JSONObject()
        .put("format", FORMAT).put("version", 1)
        .put("name", PREFS_GROUP).put("content", JSONObject(ConfigSchema.normalize(values).filterKeys { it in ConfigSchema.backupKeys }))
        .toString()

    fun decode(text: String): Map<String, Any> {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "备份超过 256 KiB 上限" }
        val tokener = JSONTokener(text)
        val root = tokener.nextValue()
        require(tokener.nextClean() == '\u0000') { "JSON 末尾存在多余内容" }
        return when (root) {
            is JSONObject -> {
                require(root.opt("format") == FORMAT && root.opt("version") == 1) { "不支持的备份格式或版本" }
                require(root.opt("name") == PREFS_GROUP) { "配置组不匹配" }
                ConfigSchema.validateImport(toMap(root.getJSONObject("content")), complete = true)
            }
            is JSONArray -> {
                val merged = linkedMapOf<String, Any>()
                for (i in 0 until root.length()) {
                    val group = root.getJSONObject(i)
                    if (group.opt("name") != PREFS_GROUP) continue
                    val values = toMap(group.getJSONObject("content"))
                    // Validate every recognized field before any write, including earlier duplicate groups.
                    if (values.keys.any { it in ConfigSchema.backupKeys }) {
                        val valid = ConfigSchema.validateImport(values, complete = false)
                        require(valid.keys.none { it in merged }) { "备份含重复配置字段" }
                        merged.putAll(valid)
                    }
                }
                require(merged.isNotEmpty()) { "未找到可识别的配置字段" }
                merged
            }
            else -> throw IllegalArgumentException("备份必须是 JSON 对象或旧版数组")
        }
    }

    private fun toMap(json: JSONObject): Map<String, Any> = buildMap {
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            put(key, json.get(key))
        }
    }

    /** Bound actual streamed bytes, not untrusted provider metadata or decoded character count. */
    fun readBounded(input: InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer, 0, minOf(buffer.size, MAX_BYTES + 1 - total))
            if (count < 0) break
            if (count == 0) continue
            total += count
            require(total <= MAX_BYTES) { "备份超过 256 KiB 上限" }
            output.write(buffer, 0, count)
        }
        return Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(output.toByteArray())).toString()
    }
}
