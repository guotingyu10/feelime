package com.feelime.ime.engine

import android.content.Context
import java.io.File
import java.util.regex.Pattern

/**
 * 关闭调频（从根源禁止 librime 的一切用户词库记录与学习升位）。
 *
 * 2026-12-22 真机取证：此前只写 `<user>/<schema>.custom.yaml`。但 librime
 * 在预编译 table/prism 齐备时 `rime_initialize` 直接 0ms 返回、不跑
 * deployer，`custom.yaml` 补丁从未被应用——`luna_pinyin.userdb` 仍随
 * 每次选词写入新的 `.ldb`，词频照常变化。
 *
 * 正确路径是把 `enable_user_dict: false` 注入运行时 staging-first 优先
 * 解析的 `<user>/build/<schema>.schema.yaml`（与 BaseDictInstaller /
 * DeclarativeKeyboard 同一落点），无需部署、重载即生效。覆盖所有可能
 * 持有 user_dict 的配置段：translator、custom_phrase、reverse_lookup；
 * librime 构造 translator 时 `user_dict_` 直接为 NULL，因此既不会读历史
 * 词频参与排序，也不会在选词时写 userdb / 抬高 user_freq。
 * 除了用户长按「上移/下移/置顶」写入的 candidate_positions 外，任何词的
 * 权重与候选顺序都不会因输入行为改变。
 *
 * 同时保留带 [MARKER] 的 `<user>/<schema>.custom.yaml` 作为将来执行
 * deploy / maintenance 时的补丁兜底。只操作带标记的文件，原始 staging
 * schema 先备份到 [BACKUP_DIR] 以便开关关闭时逐字节恢复。
 */
object RimeFreqTuning {
    private const val MARKER = "# feelime:close_freq"
    private const val PATCH = "$MARKER\npatch:\n" +
        "  \"translator/enable_user_dict\": false\n" +
        "  \"custom_phrase/enable_user_dict\": false\n" +
        "  \"reverse_lookup/enable_user_dict\": false\n"
    private const val BACKUP_DIR = ".freq-tuning-backup"
    private const val USER_DICT_LINE = "  enable_user_dict: false"
    private val SECTION_ORDER = listOf("translator", "custom_phrase", "reverse_lookup")
    private val TOP_SECTION = Pattern.compile("^([A-Za-z_][A-Za-z0-9_@]*):\\s*(#.*)?$")
    private val USER_DICT_KEY = Pattern.compile("^\\s+enable_user_dict\\s*:")

    /** 依据开关同步所有已部署 schema 的运行时配置与补丁。 */
    fun apply(context: Context, closeFreq: Boolean) {
        val user = File(context.filesDir, "rime-user").apply { mkdirs() }
        val staging = File(user, "build").apply { mkdirs() }
        val backup = File(user, BACKUP_DIR)

        // 1) 先按备份回滚上次注入（保证关开关时原始 staging schema 逐字节复原），
        // 再删除我们创建的带标记 staging schema（原本 staging 没有该文件时无备份）。
        if (backup.isDirectory) {
            backup.listFiles()?.forEach { saved ->
                if (saved.isFile) {
                    File(staging, saved.name).writeText(saved.readText())
                    saved.delete()
                }
            }
            backup.delete()
        }
        staging.listFiles { f ->
            f.isFile && f.name.endsWith(".schema.yaml") && f.readText().startsWith(MARKER)
        }?.forEach { it.delete() }
        // 清理此前遗留的 user 根补丁（开/关都清，后面按新开关重写）。
        user.listFiles { f ->
            f.isFile && f.name.endsWith(".custom.yaml") && f.readText().startsWith(MARKER)
        }?.forEach { it.delete() }

        if (!closeFreq) return

        val shared = EngineDataStore.readyRoot(context)
        val schemaIds = mutableSetOf<String>()
        listOf(user, staging).forEach { dir ->
            dir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") }
                ?.forEach { schemaIds += it.name.removeSuffix(".schema.yaml") }
        }
        shared?.let { root ->
            File(root, "rime").listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") }
                ?.forEach { schemaIds += it.name.removeSuffix(".schema.yaml") }
        }
        context.assets.list("engine-data/rime")?.forEach { name ->
            if (name.endsWith(".schema.yaml")) schemaIds += name.removeSuffix(".schema.yaml")
        }

        schemaIds.forEach { id ->
            val fileName = "$id.schema.yaml"
            val stageFile = File(staging, fileName)
            val stageBefore = stageFile.readTextOrNull()
            val source = when {
                stageBefore != null && !stageBefore.startsWith(MARKER) -> stageFile
                else -> File(user, fileName).takeIf { it.isFile }
                    ?: shared?.let { File(it, "rime/$fileName") }?.takeIf { it.isFile }
            } ?: return@forEach
            if (stageBefore != null && !stageBefore.startsWith(MARKER)) {
                backup.mkdirs()
                File(backup, fileName).writeText(stageBefore)
            }
            val patched = injectDisableUserDict(source.readText())
            if (stageBefore != patched) stageFile.writeText(patched)
            val custom = File(user, "$id.custom.yaml")
            if (custom.readTextOrNull() != PATCH) custom.writeText(PATCH)
        }
    }

    /** 把目标段内的 enable_user_dict 全部强制为 false，缺段则补段。 */
    private fun injectDisableUserDict(yaml: String): String {
        if (yaml.startsWith(MARKER)) return yaml
        val lines = yaml.split("\n").toMutableList()
        val starts = mutableListOf<Pair<Int, String>>()
        lines.forEachIndexed { i, line ->
            TOP_SECTION.matcher(line).takeIf { it.matches() }
                ?.let { starts += i to it.group(1) }
        }
        val seen = mutableSetOf<String>()
        // 从后往前改，前面的行号不受插入/删除影响。
        for ((index, name) in starts.asReversed()) {
            if (name !in SECTION_ORDER) continue
            seen += name
            val end = starts.firstOrNull { it.first > index }?.first ?: lines.size
            val firstKey = (index + 1 until end).firstOrNull { USER_DICT_KEY.matcher(lines[it]).matches() }
            if (firstKey != null) {
                val indent = lines[firstKey].takeWhile { it == ' ' }.ifEmpty { "  " }
                lines[firstKey] = "${indent}enable_user_dict: false"
                for (k in end - 1 downTo firstKey + 1) {
                    if (USER_DICT_KEY.matcher(lines[k]).matches()) lines.removeAt(k)
                }
            } else {
                lines.add(index + 1, USER_DICT_LINE)
            }
        }
        for (name in SECTION_ORDER) {
            if (name in seen) continue
            while (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.lastIndex)
            if (lines.isNotEmpty() && lines.last().isNotEmpty()) lines.add("")
            lines.add("$name:")
            lines.add(USER_DICT_LINE)
        }
        return MARKER + "\n" + lines.joinToString("\n").trimEnd('\n') + "\n"
    }

    private fun File.readTextOrNull(): String? = runCatching { readText() }.getOrNull()
}
