package com.kingzcheung.xime.clipboard

import android.content.Context
import android.content.SharedPreferences

/**
 * 新装首次启动的剪贴板与常用语一次性引导预置。
 *
 * 原则：
 * 1. 仅由 [com.kingzcheung.xime.model.DeviceDefaults] 在确认为全新安装时置位待预置标记，老用户升级绝不写入；
 * 2. 剪贴板与常用语各自消费一次且仅在当前列表为空时返回引导条目，用户删除后绝不再生；
 * 3. 默认不置顶（isPinned = false），随手可删或清空。
 */
internal object ClipboardOnboardingDefaults {
    private const val PREFS_NAME = "clipboard_onboarding_v1"
    private const val KEY_CLIPBOARD_PENDING = "seed_clipboard_pending"
    private const val KEY_FAVORITES_PENDING = "seed_favorites_pending"

    val CLIPBOARD_TIPS: List<String> = listOf(
        "欢迎使用 CJIME！复制的文字和图片会留在这里，点击直接上屏。",
        "长按任意一条记录可固定置顶、加入常用语或拆字选段；拆字支持横滑连选，长按词块可二次拆成单字。",
        "小技巧：长按工具栏剪贴板图标可直达常用语，下拉或点搜索可用拼音首字母查找。",
    )

    val FAVORITE_TIPS: List<String> = listOf(
        "常用语独立保存，不会随剪贴板清理丢失；点右上角菜单可新增或拖动排序。",
        "收到，我稍后回复你~",
        "不好意思，现在不太方便接电话，有事请留言。",
        "请把收件地址、电话或邮箱改成你常用的内容，长按即可编辑或删除。",
    )

    fun markFreshInstall(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_CLIPBOARD_PENDING, true)
            .putBoolean(KEY_FAVORITES_PENDING, true)
            .apply()
    }

    fun consumeClipboardSeed(context: Context, isCurrentlyEmpty: Boolean): List<String> {
        val p = prefs(context)
        if (!p.getBoolean(KEY_CLIPBOARD_PENDING, false)) return emptyList()
        p.edit().putBoolean(KEY_CLIPBOARD_PENDING, false).apply()
        return if (isCurrentlyEmpty) CLIPBOARD_TIPS else emptyList()
    }

    fun consumeFavoritesSeed(context: Context, isCurrentlyEmpty: Boolean): List<String> {
        val p = prefs(context)
        if (!p.getBoolean(KEY_FAVORITES_PENDING, false)) return emptyList()
        p.edit().putBoolean(KEY_FAVORITES_PENDING, false).apply()
        return if (isCurrentlyEmpty) FAVORITE_TIPS else emptyList()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
