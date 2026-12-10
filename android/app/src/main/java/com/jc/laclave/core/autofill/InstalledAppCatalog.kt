package com.jc.laclave.core.autofill

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

data class InstalledLauncherApp(
    val packageName: String,
    val label: String,
    val canonicalUri: String
)

/**
 * 桌面可启动应用目录缓存与排序器：
 * - 暴露进程级 StateFlow 供 UI 0ms 首帧直出
 * - 支持解锁后延迟预热、编辑抽屉后台增量刷新与配置抽屉打开时包集合真差异更新
 * - 英文/数字应用按字母 A-Z 排在前，中文应用按汉语拼音 A-Z 排在后
 */
object InstalledAppCatalog {

    private const val DEFAULT_THROTTLE_MS = 15_000L
    private const val UNLOCK_PRELOAD_DELAY_MS = 300L

    private val loadMutex = Mutex()
    private val _appsFlow = MutableStateFlow<List<InstalledLauncherApp>>(emptyList())
    val appsFlow: StateFlow<List<InstalledLauncherApp>> = _appsFlow.asStateFlow()

    private val _isLoadedFlow = MutableStateFlow(false)
    val isLoadedFlow: StateFlow<Boolean> = _isLoadedFlow.asStateFlow()

    @Volatile
    private var cachedByPackage: Map<String, InstalledLauncherApp> = emptyMap()

    @Volatile
    private var lastRefreshTimeMs: Long = 0L

    @Volatile
    private var inFlightJob: Job? = null

    fun preloadAfterUnlock(scope: CoroutineScope, context: Context) {
        if (inFlightJob?.isActive == true) return
        val appContext = context.applicationContext
        inFlightJob = scope.launch(Dispatchers.IO) {
            delay(UNLOCK_PRELOAD_DELAY_MS)
            refreshIncremental(appContext, minIntervalMs = 0L)
        }
    }

    fun refreshIncrementalAsync(
        scope: CoroutineScope,
        context: Context,
        minIntervalMs: Long = DEFAULT_THROTTLE_MS
    ) {
        if (_isLoadedFlow.value && minIntervalMs > 0L &&
            (System.currentTimeMillis() - lastRefreshTimeMs) < minIntervalMs
        ) {
            return
        }
        if (inFlightJob?.isActive == true) return
        val appContext = context.applicationContext
        inFlightJob = scope.launch(Dispatchers.IO) {
            refreshIncremental(appContext, minIntervalMs = minIntervalMs)
        }
    }

    suspend fun getOrLoad(context: Context): List<InstalledLauncherApp> {
        if (_isLoadedFlow.value) return _appsFlow.value
        return refreshIncremental(context, minIntervalMs = 0L)
    }

    suspend fun refreshIncremental(
        context: Context,
        minIntervalMs: Long = DEFAULT_THROTTLE_MS
    ): List<InstalledLauncherApp> {
        if (_isLoadedFlow.value && minIntervalMs > 0L &&
            (System.currentTimeMillis() - lastRefreshTimeMs) < minIntervalMs
        ) {
            return _appsFlow.value
        }
        val appContext = context.applicationContext
        return loadMutex.withLock {
            if (_isLoadedFlow.value && minIntervalMs > 0L &&
                (System.currentTimeMillis() - lastRefreshTimeMs) < minIntervalMs
            ) {
                return@withLock _appsFlow.value
            }
            val nextList = withContext(Dispatchers.IO) {
                val pm = appContext.packageManager
                val currentResolveMap = queryLauncherResolveMap(pm, appContext.packageName)
                if (!_isLoadedFlow.value) {
                    val fullList = currentResolveMap.entries.mapNotNull { (pkg, info) ->
                        buildLauncherApp(pm, pkg, info)
                    }
                    val sorted = sortLauncherApps(fullList)
                    cachedByPackage = sorted.associateBy { it.packageName }
                    _appsFlow.value = sorted
                    _isLoadedFlow.value = true
                    lastRefreshTimeMs = System.currentTimeMillis()
                    sorted
                } else {
                    val existingKeys = cachedByPackage.keys
                    val currentKeys = currentResolveMap.keys
                    if (existingKeys == currentKeys) {
                        lastRefreshTimeMs = System.currentTimeMillis()
                        _appsFlow.value
                    } else {
                        val retained = cachedByPackage.filterKeys { it in currentKeys }
                        val addedPackages = currentKeys - existingKeys
                        val addedApps = addedPackages.mapNotNull { pkg ->
                            currentResolveMap[pkg]?.let { info -> buildLauncherApp(pm, pkg, info) }
                        }
                        val merged = retained.values.toMutableList().apply { addAll(addedApps) }
                        val sorted = sortLauncherApps(merged)
                        cachedByPackage = sorted.associateBy { it.packageName }
                        _appsFlow.value = sorted
                        lastRefreshTimeMs = System.currentTimeMillis()
                        sorted
                    }
                }
            }
            nextList
        }
    }

    internal fun sortLauncherApps(apps: List<InstalledLauncherApp>): List<InstalledLauncherApp> {
        val comparator = Comparator<InstalledLauncherApp> { a, b ->
            val aHan = startsWithHan(a.label)
            val bHan = startsWithHan(b.label)
            if (aHan != bHan) {
                return@Comparator if (aHan) 1 else -1
            }
            if (!aHan) {
                val lowerCmp = a.label.lowercase(Locale.ROOT).compareTo(b.label.lowercase(Locale.ROOT))
                if (lowerCmp != 0) return@Comparator lowerCmp
                val rawCmp = a.label.compareTo(b.label)
                if (rawCmp != 0) return@Comparator rawCmp
            } else {
                val pinyinCmp = compareChinesePinyin(a.label, b.label)
                if (pinyinCmp != 0) return@Comparator pinyinCmp
            }
            a.packageName.compareTo(b.packageName)
        }
        return apps.sortedWith(comparator)
    }

    private fun startsWithHan(text: String): Boolean {
        val trimmed = text.trimStart()
        if (trimmed.isEmpty()) return false
        val cp = trimmed.codePointAt(0)
        return Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN
    }

    private fun compareChinesePinyin(a: String, b: String): Int {
        return try {
            android.icu.text.Collator.getInstance(Locale.CHINA).compare(a, b)
        } catch (_: Throwable) {
            java.text.Collator.getInstance(Locale.CHINA).compare(a, b)
        }
    }

    private fun queryLauncherResolveMap(pm: PackageManager, selfPkg: String): Map<String, ResolveInfo> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }
        val result = linkedMapOf<String, ResolveInfo>()
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == selfPkg || result.containsKey(pkg)) continue
            if (UriNormalizer.normalizeAppPackage(pkg) == null) continue
            result[pkg] = info
        }
        return result
    }

    private fun buildLauncherApp(
        pm: PackageManager,
        pkg: String,
        info: ResolveInfo
    ): InstalledLauncherApp? {
        val canonical = UriNormalizer.normalizeAppPackage(pkg) ?: return null
        val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
        return InstalledLauncherApp(packageName = pkg, label = label, canonicalUri = canonical)
    }
}

