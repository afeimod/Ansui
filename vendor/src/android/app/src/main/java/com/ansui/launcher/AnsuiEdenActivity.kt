// SPDX-License-Identifier: GPL-3.0-or-later
package com.ansui.launcher

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import org.yuzu.yuzu_emu.R
import org.yuzu.yuzu_emu.NativeLibrary
import org.yuzu.yuzu_emu.model.Game
import org.yuzu.yuzu_emu.utils.DirectoryInitialization
import org.yuzu.yuzu_emu.utils.GameHelper
import org.yuzu.yuzu_emu.utils.GameMetadata
import org.yuzu.yuzu_emu.utils.NativeConfig
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/** Runs inside Eden's Application; no external emulator or broadcast input injection. */
class AnsuiEdenActivity : org.yuzu.yuzu_emu.activities.EmulationActivity() {
    companion object {
        const val EXTRA_INTERNAL_PICKER = "ansuiInternalPicker"
        const val EXTRA_PICKER_DIRECTORY = "ansuiPickerDirectory"
        const val EXTRA_PICKER_MULTIPLE = "ansuiPickerMultiple"
        const val EXTRA_PICKER_MIME = "ansuiPickerMime"
        const val EXTRA_PICKER_INITIAL_URI = "ansuiPickerInitialUri"
        private val IO = Executors.newSingleThreadExecutor()
        private val CONTAINER_EXTENSIONS = setOf("xci", "nsp", "nsz", "xcz")
    }

    private var busy = false
    private var refreshPending = false
    private var leavingForEmulation = false
    private var keysOk = false
    private var firmwareOk = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!internalPickerMode) {
            EdenPreferences.sync(this)
            keysOk = NativeLibrary.areKeysPresent()
            firmwareOk = NativeLibrary.isFirmwareAvailable()
        }
    }

    fun onEmulationReturned() {
        leavingForEmulation = false
        console.go("home")
    }

    override fun onResume() {
        super.onResume()
        if (internalPickerMode) {
            console.mediaBrowser.refresh()
            return
        }
        leavingForEmulation = false
        if (!busy && !NativeLibrary.isRunning() && console?.page == "files") {
            console.mediaBrowser.refresh()
        }
    }

    override fun edenReady() = keysOk && firmwareOk
    override fun edenKeysStatus() = if (keysOk) "已安装" else "未安装"
    override fun edenFirmwareStatus() = if (firmwareOk) "已安装" else "未安装"
    override fun edenDirectoryStatus(): String {
        val folders = prefs.getStringSet("edenFolders", emptySet()).orEmpty().size
        val files = prefs.getStringSet("edenFiles", emptySet()).orEmpty().size
        return "$folders 个目录 · $files 个独立文件"
    }

    override fun openEdenLibrary() {
        console.go("eden")
    }

    override fun configureEden() {
        // Opening the guide is not a claim that keys, firmware or a games directory are installed.
        prefs.edit().putBoolean("edenSetupSeen", true).apply()
        console.go("edensetup")
    }

    override fun importEdenKeys() { console.mediaBrowser.openFiles("eden-keys", false) }
    override fun importEdenFirmware() { console.mediaBrowser.openFiles("eden-firmware", false) }

    override fun addEdenGameFile() {
        if (!prefs.getBoolean("edenSetupSeen", false)) { configureEden(); return }
        console.mediaBrowser.openFiles("eden-games", false, null, true, arrayOf("*/*"), null)
    }

    override fun onInternalFilesChosen(purpose: String, uris: List<Uri>, directory: Boolean) {
        if (internalPickerMode || (purpose != "eden-driver" && purpose != "eden-games")) {
            super.onInternalFilesChosen(purpose, uris, directory)
            return
        }
        if (purpose == "eden-games") {
            if (busy || NativeLibrary.isRunning()) { console.toast("请等待当前操作完成"); return }
            work("添加游戏文件", {
                require(!directory && uris.isNotEmpty()) { "请选择游戏文件" }
                addGameFiles(uris.map { File(requireNotNull(it.path)) })
            }) { console.message("添加游戏文件", it); refreshEdenGames() }
            return
        }
        if (uris.isEmpty()) return
        if (busy || NativeLibrary.isRunning()) { console.toast("请先退出游戏"); return }
        work("安装 GPU 驱动", {
            require(uris.size == 1 && !directory) { "请选择一个驱动 ZIP 文件" }
            val uri = uris.first()
            check(org.yuzu.yuzu_emu.utils.GpuDriverHelper.copyDriverToInternalStorage(uri)) { "驱动 ZIP 无效或与此 Android 版本不兼容" }
            val file = File(org.yuzu.yuzu_emu.utils.GpuDriverHelper.driverStoragePath, displayName(uri))
            val metadata = org.yuzu.yuzu_emu.utils.GpuDriverHelper.getMetadataFromZip(file)
            check(!metadata.name.isNullOrBlank()) { "驱动 ZIP 缺少有效元数据" }
            val installed = org.yuzu.yuzu_emu.utils.GpuDriverHelper.getDrivers().firstOrNull { it.second == metadata }
            requireNotNull(installed) { "驱动安装失败" }.first
        }) { path ->
            org.yuzu.yuzu_emu.features.settings.model.StringSetting.DRIVER_PATH.setString(path)
            NativeConfig.saveGlobalConfig()
            org.yuzu.yuzu_emu.utils.GpuDriverHelper.installCustomDriver(File(path))
            console.message("GPU 驱动", "${edenDriverStatus()} 已选择，重新启动游戏后应用。")
        }
    }

    private fun installEdenDriver(uri: Uri) {
        work("安装 GPU 驱动", {
            check(org.yuzu.yuzu_emu.utils.GpuDriverHelper.copyDriverToInternalStorage(uri)) { "驱动 ZIP 无效或与此 Android 版本不兼容" }
            val file = File(org.yuzu.yuzu_emu.utils.GpuDriverHelper.driverStoragePath, displayName(uri))
            val metadata = org.yuzu.yuzu_emu.utils.GpuDriverHelper.getMetadataFromZip(file)
            check(!metadata.name.isNullOrBlank()) { "驱动 ZIP 缺少有效元数据" }
            val installed = org.yuzu.yuzu_emu.utils.GpuDriverHelper.getDrivers().firstOrNull { it.second == metadata }
            requireNotNull(installed) { "驱动安装失败" }.first
        }) { path ->
            org.yuzu.yuzu_emu.features.settings.model.StringSetting.DRIVER_PATH.setString(path)
            NativeConfig.saveGlobalConfig()
            org.yuzu.yuzu_emu.utils.GpuDriverHelper.installCustomDriver(File(path))
            console.message("GPU 驱动", "${edenDriverStatus()} 已选择，重新启动游戏后应用。")
        }
    }

    override fun addEdenGameFolder() {
        if (!prefs.getBoolean("edenSetupSeen", false)) { configureEden(); return }
        console.mediaBrowser.openFiles("eden-folder", true)
    }

    override fun exportEdenDiagnostics() {
        if (internalPickerMode) return
        console.mediaBrowser.openFiles("eden-diagnostics", false, null, false,
            arrayOf("application/zip"), "Ansui-diagnostics.zip")
    }

    override fun onInternalFileChosen(purpose: String, uri: Uri, directory: Boolean) {
        if (internalPickerMode || !purpose.startsWith("eden-")) {
            super.onInternalFileChosen(purpose, uri, directory)
            return
        }
        if (busy || NativeLibrary.isRunning()) { console.toast("请等待当前操作完成"); return }
        when (purpose) {
            "eden-driver" -> { installEdenDriver(uri); return }
            "eden-diagnostics" -> work("导出诊断信息", {
                AnsuiDiagnostics.export(this, uri)
                "诊断 ZIP 已保存。此文件可能包含设备信息、进程退出记录和有限的近期模拟器日志；分享前请自行检查。"
            }) { console.message("导出诊断信息", it) }
            "eden-keys" -> work("安装密钥", { installKeys(uri) }) {
                console.message("安装密钥", it); refreshEdenGames()
            }
            "eden-firmware" -> work("安装固件", {
                check(NativeLibrary.areKeysPresent()) { "请先导入有效的 prod.keys，再安装固件。" }
                installFirmware(uri); "固件已由 Eden 识别。"
            }) { console.message("安装固件", it); refreshEdenGames() }
            "eden-games" -> work("添加游戏文件", {
                require(!directory) { "请选择游戏文件" }
                addGameFiles(listOf(File(requireNotNull(uri.path))))
            }) { console.message("添加游戏文件", it); refreshEdenGames() }
            "eden-folder" -> work("添加游戏文件夹", {
                require(directory) { "请选择游戏文件夹" }
                val root = File(requireNotNull(uri.path)).canonicalFile
                require(root.isDirectory && root.canRead()) { "所选文件夹无法读取" }
                val folders = prefs.getStringSet("edenFolders", emptySet()).orEmpty().toMutableSet()
                folders.add(root.path)
                prefs.edit().putStringSet("edenFolders", folders).apply()
                val files = mutableListOf<File>()
                collectGames(root, files)
                "已添加目录，刷新时自动扫描 ${files.size} 个游戏文件。"
            }) { console.message("添加游戏文件夹", it); refreshEdenGames() }
            else -> super.onInternalFileChosen(purpose, uri, directory)
        }
    }

    private fun collectGames(root: File, result: MutableList<File>) {
        val pending = java.util.ArrayDeque<File>()
        pending.add(root)
        var visited = 0
        val seen = mutableSetOf<String>()
        val boundary = root.canonicalPath + File.separator
        while (pending.isNotEmpty()) {
            val dir = pending.removeFirst().canonicalFile
            if (!seen.add(dir.path) || (dir != root.canonicalFile && !dir.path.startsWith(boundary))) continue
            val children = dir.listFiles() ?: continue
            for (child in children) {
                require(++visited <= 100_000) { "文件夹条目过多；请改选较小的游戏目录。" }
                if (child.isDirectory) {
                    if (!child.isHidden) pending.addLast(child)
                } else if (child.isFile && extension(child.name) in Game.extensions) {
                    result.add(child.canonicalFile)
                    require(result.size <= 10_000) { "游戏文件过多，请改选较小的目录。" }
                }
            }
        }
    }

    private fun addGameFiles(files: List<File>): String {
        val saved = prefs.getStringSet("edenFiles", emptySet()).orEmpty().toMutableSet()
        var added = 0
        files.forEach { file ->
            require(file.isFile && file.canRead()) { "无法读取文件：${file.name}" }
            require(extension(file.name) in Game.extensions) { "不支持的游戏格式：${file.name}" }
            if (saved.add(Uri.fromFile(file).toString())) added++
        }
        prefs.edit().putStringSet("edenFiles", saved).apply()
        return "新增 $added 个游戏文件。"
    }

    private fun checkReadable(uri: Uri) {
        if (uri.scheme == "file") {
            val file = File(requireNotNull(uri.path))
            require(file.isFile && file.canRead() && file.length() > 0) { "无法读取所选文件" }
        } else {
            contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                require(descriptor.statSize != 0L) { "所选文件为空" }
            } ?: error("无法读取所选文件")
        }
    }

    /** Serialize core filesystem/metadata work even if Android recreates the Activity. */
    private fun <T> work(label: String, action: () -> T, onSuccess: (T) -> Unit) {
        if (busy) { console.toast("正在处理，请稍候"); return }
        if (isFinishing || isDestroyed) return
        busy = true
        console.toast("$label…")
        IO.execute {
            val outcome = runCatching {
                check(!NativeLibrary.isRunning()) { "请先退出正在运行的游戏" }
                action()
            }
            val status = runCatching { NativeLibrary.areKeysPresent() to NativeLibrary.isFirmwareAvailable() }
            runOnUiThread {
                busy = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                status.getOrNull()?.let { (keys, firmware) -> keysOk = keys; firmwareOk = firmware }
                outcome.fold(onSuccess) {
                    if (it is SetupRequired) configureEden()
                    val recovery = if (it.suppressed.isEmpty()) "" else "\n恢复旧数据也失败，请保留应用数据并检查存储空间。"
                    console.message("$label 失败", (it.message ?: "未知错误") + recovery)
                }
                console.invalidate()
                if (refreshPending && !busy && !leavingForEmulation) {
                    refreshPending = false
                    refreshEdenGames()
                }
            }
        }
    }

    override fun refreshEdenGames() {
        if (leavingForEmulation || NativeLibrary.isRunning()) return
        if (busy) { refreshPending = true; return }
        refreshPending = false
        val files = prefs.getStringSet("edenFiles", emptySet()).orEmpty().toMutableSet()
        val folders = prefs.getStringSet("edenFolders", emptySet()).orEmpty().toSet()
        work("刷新 Eden 游戏库", {
            val indexed = linkedMapOf<String, Game>()
            var invalid = 0
            var iconErrors = 0
            folders.forEach { folder ->
                runCatching {
                    val found = mutableListOf<File>()
                    val root = File(folder).canonicalFile
                    require(root.isDirectory && root.canRead())
                    collectGames(root, found)
                    found.forEach { files.add(Uri.fromFile(it).toString()) }
                }.onFailure { invalid++ }
            }
            // Eden reloads keys, metadata and filesystem providers here; use its directory scanner.
            GameHelper.getGames().forEach { indexed[it.path] = it }
            NativeConfig.saveGlobalConfig() // getGames may remove directories whose grants expired.
            // Mount *all* explicitly selected containers first, so base/update ordering cannot
            // hide metadata or use stale versions when only individual files were selected.
            val readable = files.mapNotNull { path ->
                runCatching {
                    val uri = Uri.parse(path)
                    require(extension(displayName(uri)) in Game.extensions)
                    checkReadable(uri)
                    if (extension(displayName(uri)) in CONTAINER_EXTENSIONS)
                        NativeLibrary.addFileToFilesystemProvider(path)
                    uri
                }.getOrElse { invalid++; null }
            }
            GameMetadata.resetMetadata()
            readable.forEach { uri ->
                val path = uri.toString()
                if (!indexed.containsKey(path)) {
                    runCatching {
                        requireNotNull(GameHelper.getGame(uri, false, false)) { "Eden 无法识别游戏" }
                    }.onSuccess { indexed[path] = it }.onFailure { invalid++ }
                }
            }
            // Resolve metadata again after mounting standalone containers, including folder games.
            val entries = ArrayList<SwitchView.EdenEntry>()
            indexed.values.forEach { previous ->
                val game = runCatching { GameHelper.getGame(Uri.parse(previous.path), false, false) }
                    .getOrNull() ?: previous
                val icon = runCatching {
                    val bytes = GameMetadata.getIcon(game.path)
                    if (bytes.isEmpty()) null else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrElse { iconErrors++; null }
                entries.add(SwitchView.EdenEntry(game.path, game.title.ifBlank { displayName(Uri.parse(game.path)) }, icon))
            }
            Triple(entries.sortedBy { it.title.lowercase(Locale.ROOT) }, invalid, iconErrors)
        }) { (entries, invalid, iconErrors) ->
            // Eden card integration is unavailable in the current reduced shell.
            console.toast("已识别 ${entries.size} 个游戏" +
                (if (invalid > 0) "，$invalid 个文件不可读、非基础游戏或无法解密" else "") +
                (if (iconErrors > 0) "，$iconErrors 个封面不可用" else ""))
        }
    }

    override fun syncEdenPreferences() { EdenPreferences.sync(this) }

    override fun openEdenSettings(uri: String) {
        if (busy || NativeLibrary.isRunning()) { console.toast("请先退出游戏并等待当前操作完成"); return }
        openEdenSettingsInShell(uri)
    }

    override fun edenDriverOptions(): Array<String> {
        val selectedPath = org.yuzu.yuzu_emu.features.settings.model.StringSetting.DRIVER_PATH.getString()
        return buildList {
            add(if (selectedPath.isBlank()) "✓ 系统默认" else "系统默认")
            org.yuzu.yuzu_emu.utils.GpuDriverHelper.getDrivers().forEach { (path, metadata) ->
                val selected = path == selectedPath
                add((if (selected) "✓ " else "") + (metadata.name ?: File(path).name) + " " + (metadata.version ?: ""))
            }
        }.toTypedArray()
    }

    override fun selectEdenDriver(index: Int) {
        val drivers = org.yuzu.yuzu_emu.utils.GpuDriverHelper.getDrivers()
        if (index <= 0) { useSystemEdenDriver(); return }
        val selected = drivers.getOrNull(index - 1) ?: return
        org.yuzu.yuzu_emu.features.settings.model.StringSetting.DRIVER_PATH.setString(selected.first)
        NativeConfig.saveGlobalConfig()
        work("应用 GPU 驱动", {
            check(org.yuzu.yuzu_emu.utils.GpuDriverHelper.installCustomDriver(File(selected.first))) { "驱动安装失败" }
            selected.second.name ?: "自定义驱动"
        }) { name -> console.message("GPU 驱动", "$name 已选择，重新启动游戏后应用。"); console.invalidate() }
    }

    private fun openEdenSettingsInShell(uri: String) {
        console.go("edensettings")
        getSharedPreferences("launcher", 0).edit().putString("edenSettingsGameUri", uri).apply()
    }

    override fun addEdenDriver() {
        if (busy || NativeLibrary.isRunning()) { console.toast("请先退出游戏并等待当前操作完成"); return }
        console.mediaBrowser.openFiles("eden-driver", false, null, false, arrayOf("application/zip"), null)
    }

    override fun edenGraphicsValue(key: String): String {
        val setting = when(key) {
            "resolution" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_RESOLUTION
            "vsync" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_VSYNC
            "filter" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_SCALING_FILTER
            "aa" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_ANTI_ALIASING
            "accuracy" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_ACCURACY
            else -> null
        }
        if (setting != null) {
            val (namesId, valuesId) = when(key) {
                "resolution" -> R.array.rendererResolutionNames to R.array.rendererResolutionValues
                "vsync" -> R.array.rendererVSyncNames to R.array.rendererVSyncValues
                "filter" -> R.array.rendererScalingFilterNames to R.array.rendererScalingFilterValues
                "aa" -> R.array.rendererAntiAliasingNames to R.array.rendererAntiAliasingValues
                else -> R.array.rendererAccuracyNames to R.array.rendererAccuracyValues
            }
            val values = resources.getIntArray(valuesId)
            val names = resources.getStringArray(namesId)
            val current = setting.getInt(true)
            val index = values.indexOf(current).coerceAtLeast(0)
            return names.getOrElse(index) { current.toString() }
        }
        return when(key) {
            "async" -> if (org.yuzu.yuzu_emu.features.settings.model.BooleanSetting.RENDERER_ASYNCHRONOUS_SHADERS.getBoolean(true)) "开启" else "关闭"
            "disk" -> if (org.yuzu.yuzu_emu.features.settings.model.BooleanSetting.RENDERER_USE_DISK_SHADER_CACHE.getBoolean(true)) "开启" else "关闭"
            else -> "默认"
        }
    }

    override fun cycleEdenGraphicsValue(key: String) {
        val setting = when(key) {
            "resolution" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_RESOLUTION
            "vsync" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_VSYNC
            "filter" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_SCALING_FILTER
            "aa" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_ANTI_ALIASING
            "accuracy" -> org.yuzu.yuzu_emu.features.settings.model.IntSetting.RENDERER_ACCURACY
            else -> null
        }
        if (setting != null) {
            val valuesId = when(key) {
                "resolution" -> R.array.rendererResolutionValues
                "vsync" -> R.array.rendererVSyncValues
                "filter" -> R.array.rendererScalingFilterValues
                "aa" -> R.array.rendererAntiAliasingValues
                else -> R.array.rendererAccuracyValues
            }
            val values = resources.getIntArray(valuesId)
            val current = setting.getInt(true)
            val index = values.indexOf(current).let { if(it < 0) 0 else (it+1)%values.size }
            setting.global = true
            setting.setInt(values[index])
        } else when(key) {
            "async" -> org.yuzu.yuzu_emu.features.settings.model.BooleanSetting.RENDERER_ASYNCHRONOUS_SHADERS.setBoolean(!org.yuzu.yuzu_emu.features.settings.model.BooleanSetting.RENDERER_ASYNCHRONOUS_SHADERS.getBoolean(true))
            "disk" -> org.yuzu.yuzu_emu.features.settings.model.BooleanSetting.RENDERER_USE_DISK_SHADER_CACHE.setBoolean(!org.yuzu.yuzu_emu.features.settings.model.BooleanSetting.RENDERER_USE_DISK_SHADER_CACHE.getBoolean(true))
        }
        NativeConfig.saveGlobalConfig()
    }

    override fun edenDockedMode() = org.yuzu.yuzu_emu.features.settings.model.BooleanSetting.USE_DOCKED_MODE.getBoolean(true)

    override fun toggleEdenDockedMode() {
        val docked = !edenDockedMode()
        org.yuzu.yuzu_emu.features.settings.model.BooleanSetting.USE_DOCKED_MODE.setBoolean(docked)
        NativeConfig.saveGlobalConfig()
        org.yuzu.yuzu_emu.features.input.NativeInput.setStyleIndex(0, if(docked) org.yuzu.yuzu_emu.features.input.model.NpadStyleIndex.Fullkey else org.yuzu.yuzu_emu.features.input.model.NpadStyleIndex.Handheld)
    }

    override fun edenDriverStatus(): String {
        val selected = org.yuzu.yuzu_emu.features.settings.model.StringSetting.DRIVER_PATH.getString()
        if (selected.isBlank()) return "系统默认 · 已应用"
        val meta = org.yuzu.yuzu_emu.utils.GpuDriverHelper.customDriverSettingData
        return if (meta.name.isNullOrBlank()) "自定义驱动（未识别）" else "${meta.name} ${meta.version ?: ""}".trim()
    }

    override fun useSystemEdenDriver() {
        org.yuzu.yuzu_emu.features.settings.model.StringSetting.DRIVER_PATH.setString("")
        NativeConfig.saveGlobalConfig()
        org.yuzu.yuzu_emu.utils.GpuDriverHelper.installDefaultDriver()
        console.message("GPU 驱动", "已选择系统默认驱动。下次启动游戏时应用。")
        console.invalidate()
    }

    override fun showEdenDetails(uri: String) {
        work("读取游戏详情", {
            val game = requireNotNull(GameHelper.getGame(Uri.parse(uri), false, false)) { "无法读取游戏信息" }
            "名称：${game.title}\n程序 ID：${game.programId}\n文件：${displayName(Uri.parse(uri))}\n路径：$uri"
        }) { console.message("游戏详情", it) }
    }

    override fun launchEdenGame(uri: String) {
        if (busy) { console.toast("请等待导入或刷新完成"); return }
        work("检查游戏", {
            EdenPreferences.sync(this)
            val source = Uri.parse(uri)
            val suffix = extension(displayName(source))
            require(suffix in Game.extensions) { "不支持的游戏格式，请重新添加游戏文件" }
            checkReadable(source)
            NativeLibrary.reloadKeys()
            if (!NativeLibrary.areKeysPresent() && suffix != "nro") {
                throw SetupRequired("请先导入有效的 prod.keys。")
            }
            GameMetadata.resetMetadata()
            val game = requireNotNull(GameHelper.getGame(source, false)) { "Eden 无法识别游戏。请检查密钥、文件完整性，并选择基础游戏而非更新或 DLC。" }
            if (!game.isHomebrew && !NativeLibrary.areKeysPresent())
                throw SetupRequired("请先导入有效的 prod.keys。")
            if (NativeLibrary.gameRequiresFirmware(game.programId) && !NativeLibrary.isFirmwareAvailable())
                throw SetupRequired("此游戏需要固件，请先导入固件。")
            game
        }) { game ->
            prefs.edit().putBoolean("layoutEdit", false).apply()
            console.pad.editMode = false
            console.pad.reset()
            // Keep Eden's official ACTION_VIEW route: it restores content and per-game settings.
            val launch = game.launchIntent.apply {
                putExtra("ansuiController", true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                leavingForEmulation = true
                launchAnsuiGameInPlace(launch)
            } catch (error: Exception) {
                leavingForEmulation = false
                console.message("启动失败", error.message ?: "Eden 运行界面不可用")
            }
        }
    }

    private class SetupRequired(message: String) : IllegalStateException(message)

    private fun displayName(uri: Uri): String {
        if (uri.scheme == "file") return File(requireNotNull(uri.path)).name
        if (uri.scheme == "file" || uri.scheme == null) return File(uri.path ?: uri.toString()).name
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0) ?: ""
        }
        return uri.lastPathSegment ?: ""
    }

    private fun extension(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    private fun installKeys(uri: Uri): String {
        val filename = displayName(uri)
        require(filename == "prod.keys" || filename == "title.keys") { "请选择名为 prod.keys 或 title.keys 的文件（区分大小写）" }
        if (filename == "title.keys") check(NativeLibrary.areKeysPresent()) { "请先安装有效的 prod.keys，再添加 title.keys。" }
        val root = File(requireNotNull(DirectoryInitialization.userDirectory), "keys").canonicalFile
        val target = File(root, filename).canonicalFile
        check(target.parentFile == root)
        val backup = if (target.exists()) File.createTempFile("ansui-key-", ".backup", cacheDir).also {
            target.copyTo(it, overwrite = true)
        } else null
        try {
            val code = NativeLibrary.installKeys(uri.toString(), "keys")
            check(code == 0 && NativeLibrary.areKeysPresent()) { "Eden 拒绝了密钥文件（错误 $code），请检查文件内容。" }
            return "${filename} 已由 Eden 导入。"
        } catch (failure: Exception) {
            // Eden's installer copies before validating. Preserve an existing working key set.
            runCatching {
                if (backup != null) backup.copyTo(target, overwrite = true)
                else if (target.exists()) check(target.delete())
                NativeLibrary.reloadKeys()
            }.onFailure { failure.addSuppressed(it) }
            throw failure
        } finally {
            backup?.delete()
        }
    }

    private fun installFirmware(uri: Uri) {
        val parent = File(NativeConfig.getNandDir(), "system/Contents").canonicalFile
        check(parent.isDirectory || parent.mkdirs()) { "不能创建固件目录" }
        val stage = File(parent, ".ansui-firmware-${System.nanoTime()}").canonicalFile
        val target = File(parent, "registered").canonicalFile
        val backup = File(parent, ".ansui-firmware-backup-${System.nanoTime()}").canonicalFile
        check(stage.parentFile == parent && target.parentFile == parent && backup.parentFile == parent)
        check(stage.mkdirs()) { "不能创建固件暂存目录" }
        var oldMoved = false
        var newCommitted = false
        var installed = false
        try {
            var count = 0
            var total = 0L
            val names = hashSetOf<String>()
            contentResolver.openInputStream(uri)?.use { source ->
                ZipInputStream(source.buffered()).use { zip ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val path = entry.name.replace('\\', '/')
                        require(!path.startsWith('/') && path.split('/').none { it == ".." }) { "固件 ZIP 含有非法路径" }
                        if (entry.isDirectory) continue
                        val name = path.substringAfterLast('/').lowercase(Locale.ROOT)
                        require(name.matches(Regex("[0-9a-f]{32}\\.nca"))) { "固件 ZIP 应只包含正确命名的 NCA 文件" }
                        require(names.add(name)) { "固件含重复 NCA" }
                        require(++count <= 2000) { "固件文件数量过多" }
                        val file = File(stage, name).canonicalFile
                        require(file.parentFile == stage)
                        file.outputStream().buffered().use { out ->
                            while (true) {
                                val read = zip.read(buffer)
                                if (read < 0) break
                                total += read
                                require(total <= 4L * 1024 * 1024 * 1024) { "固件解压超过 4 GiB 上限" }
                                out.write(buffer, 0, read)
                            }
                        }
                        require(file.length() >= 0x4000) { "固件 NCA 不完整" }
                    }
                }
            } ?: error("无法读取固件 ZIP")
            require(count > 0) { "ZIP 中没有找到固件 NCA 文件" }
            if (target.exists()) {
                check(target.renameTo(backup)) { "不能备份现有固件" }
                oldMoved = true
            }
            check(stage.renameTo(target)) { "不能提交固件安装" }
            newCommitted = true
            NativeLibrary.initializeSystem(true)
            check(NativeLibrary.isFirmwareAvailable() && NativeLibrary.firmwareVersion() != "N/A") {
                "Eden 未识别到有效固件，已尝试恢复之前的版本"
            }
            installed = true
        } catch (failure: Exception) {
            runCatching {
                if (newCommitted && target.exists()) check(target.deleteRecursively()) { "不能移除无效固件" }
                if (oldMoved) check(backup.renameTo(target)) { "不能恢复固件备份" }
                if (newCommitted || oldMoved) NativeLibrary.initializeSystem(true)
            }.onFailure {
                Log.e("AnsuiEden", "Firmware rollback failed; backup=$backup", it)
                failure.addSuppressed(it)
            }
            throw failure
        } finally {
            if (stage.exists() && !stage.deleteRecursively()) Log.w("AnsuiEden", "Cannot clean firmware staging directory")
            if (installed && backup.exists() && !backup.deleteRecursively()) Log.w("AnsuiEden", "Cannot clean old firmware backup")
        }
    }

}
