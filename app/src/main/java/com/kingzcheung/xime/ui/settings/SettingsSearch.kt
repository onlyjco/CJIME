package com.kingzcheung.xime.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * 设置搜索的一条索引：[title] 是页面上的原名，[path] 是去那里的路径，[target] 是导航路由，
 * [keywords] 放说明里的词和用户可能用的说法（如“长按”找到九键拂动）。新增设置时在这里补一条。
 * 点开后目标页上标着 [anchor] 的那一项滚到可见处并渐变高亮一次；那一项此刻不显示时（如按键音关着时的音量）
 * 退而高亮 [section] 那一组。[anchor] 为 null 的是整页，只打开页面。
 */
internal data class SettingsSearchEntry(
    val title: String,
    val path: String,
    val target: String,
    val keywords: String = "",
    val anchor: String? = title,
    val section: String? = null,
)

/** 字幕插件的那一页（字幕的设置都在这里）。 */
internal val CAPTION_PLUGIN_TARGET = "${SettingsRoutes.PluginSettings}/${com.kingzcheung.xime.ui.caption.CaptionPlugin.ID}"

/**
 * 字幕插件没装（或停用）时，字幕的几项设置不列出来（点进去是空页），换成一条「字幕」去插件市场装；装着就照常（11-05）。
 */
internal fun withCaptionPluginState(results: List<SettingsSearchEntry>, captionActive: Boolean): List<SettingsSearchEntry> {
    if (captionActive) return results
    val at = results.indexOfFirst { it.target == CAPTION_PLUGIN_TARGET }
    if (at < 0) return results
    val rest = results.filter { it.target != CAPTION_PLUGIN_TARGET }.toMutableList()
    rest.add(at.coerceAtMost(rest.size), SettingsSearchEntry("字幕", "系统 › 扩展 › 插件市场", SettingsRoutes.MarketPlugins,
        "字幕 插件", anchor = null))
    return rest
}

/** 按当前生效方案过滤只在特定方案下渲染的设置项，避免搜索跳入页面后找不到该开关。 */
internal fun filterByActiveSchema(
    results: List<SettingsSearchEntry>,
    schemaId: String,
): List<SettingsSearchEntry> {
    val activeDp = com.kingzcheung.xime.settings.DoublePinyinSchemes.find(schemaId)
    val isDoublePinyin = activeDp != null
    val usesSemicolon = activeDp?.usesSemicolon == true
    return results.filter { entry ->
        when (entry.title) {
            "双拼键位提示" -> isDoublePinyin
            "微软双拼 ing 放 Shift 键" -> usesSemicolon
            else -> true
        }
    }
}

/** 布局编辑器是独立的 Activity，不在设置的导航图里。 */
internal const val SEARCH_TARGET_CUSTOM_LAYOUT = "activity:custom_layout"

internal val SettingsSearchIndex: List<SettingsSearchEntry> = run {
    val input = "输入"
    val look = "外观"
    val smart = "智能"
    val system = "系统"
    val languages = "$input › 语言与方案"
    val chinesePath = "$languages › 中文输入"
    val englishPath = "$languages › 英文输入"
    val chinese = SettingsRoutes.ChineseInput
    val english = SettingsRoutes.EnglishInput
    val layouts = "$input › 主键盘按键区 › 布局"
    val kbSizePath = "$input › 主键盘按键区 › 尺寸"
    val qwertyPath = "$input › 主键盘按键区 › 26 键"
    val ninePath = "$input › 主键盘按键区 › 九键与 14 键"
    val glidePath = "$input › 主键盘按键区 › 滑行输入"
    val gestures = "$input › 主键盘按键区 › 功能"
    val hardware = "$input › 物理键盘"
    val preeditPath = "$look › 编码显示区"
    val theme = "$look › 主键盘按键区 › 外观"
    val candidates = "$look › 候选栏与工具栏"
    val effect = "$look › 主键盘按键区 › 音震光效"
    val bottomLiftPath = "$look › 底部留白与快捷栏"
    val dictionary = "$smart › 词库"
    val prediction = "$smart › 无痕与词频学习"
    val speech = "$smart › 语音输入"
    val captionPage = "$system › 扩展 › 插件 › 字幕"
    val handwriting = "$layouts › 手写"
    val clipboard = "$system › 剪贴板与常用语"
    val clipboardSync = "$clipboard › 剪贴板同步"
    val other = "$system › 通用与系统"
    val backup = "$system › 备份与配置包"
    val about = "$system › 关于 CJ输入法"
    val preeditDisplay = SettingsRoutes.zone(SettingsZone.PREEDIT.key, "display")
    val candidatePage = SettingsRoutes.zone(SettingsZone.CANDIDATE.key, "display")
    val candidateSmart = SettingsRoutes.zone(SettingsZone.CANDIDATE.key, "smart")
    val candidateToolbar = SettingsRoutes.zone(SettingsZone.CANDIDATE.key, "toolbar")
    val gesturePage = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function")
    val glide = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function:glide")
    val qwerty = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "function:qwerty")
    val kbSize = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "size")
    val themePage = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "skin")
    val themeColor = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "skin:color")
    val themeMaterial = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "skin:theme")
    val themeImage = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "skin:image")
    val themeFont = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "skin:font")
    val layoutIndex = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys")
    val keysQwerty = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:qwerty")
    val nine = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:nine")
    val keysFourteen = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:14")
    val keysCustom = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:custom")
    val keysStroke = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:stroke")
    val keysNumber = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:number")
    val keysSymbol = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:symbol")
    val keysHandwriting = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:handwriting")
    val keysZhuyin = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "keys:zhuyin")
    val effectPage = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "sound")
    val effectHaptic = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "sound:haptic")
    val effectVisual = SettingsRoutes.zone(SettingsZone.KEYBOARD.key, "sound:visual")
    val bottomLiftPage = SettingsRoutes.zone(SettingsZone.BOTTOM_LIFT.key, "lift")
    val bottomGesturePage = SettingsRoutes.zone(SettingsZone.BOTTOM_LIFT.key, "gesture")
    fun page(title: String, path: String, target: String, keywords: String, anchor: String? = title) =
        SettingsSearchEntry(title, path, target, keywords, anchor = anchor)
    listOf(
        // 首页入口（整页）
        page("语言与方案", input, "languages", "语言 输入方案 键盘布局 切换方式 双拼 五笔 形码 笔画 仓颉 速成 注音 大千 粤语 英语 九键 26键 14键 语言管理 中文 英文 拼音 导入方案的语言 未标注语言 方案语言"),
        page("键盘布局", input, layoutIndex, "布局 26键 九键 14键 布局与显示 自定义布局 按键符号 分体"),
        page("按键与手势", input, gesturePage, "手势 角标 光标 空格 长按 上滑 下滑 滑动"),
        page("按键技巧", gestures, SettingsRoutes.KeyTips, "技巧 说明 教程 帮助 Shift Ctrl 大写 锁定 快捷键 复制 粘贴 隐藏 功能 拖动 九键 数字键"),
        page("物理键盘", input, SettingsRoutes.HardwareKeyboard, "实体键盘 蓝牙键盘 外接键盘 硬键盘 语言切换快捷键 候选跟随 浮条 浮窗"),
        page("主题与外观", look, themeMaterial, "主题 皮肤 颜色 配色 深色 浅色 夜间 玻璃 背景 外观 视觉样式 定制"),
        page("候选词", look, candidatePage, "候选 候选栏 字号 候选注释 每页候选数"),
        page("按键效果", look, effectPage, "按键音 声音 音效 振动 震动 反馈 发光 动画 炫光", anchor = null),
        page("词库", smart, SettingsRoutes.Dictionary, "我的短语 导入的词库 分类词库 删掉的候选 查词 个人词库 用户词 自定义短语 方案词库 词典 词库管理 导入词库"),
        page("智能联想", smart, candidateSmart, "联想 预测 个人学习 模型增强 下一个词"),
        page("无痕与词频学习", smart, SettingsRoutes.SmartPrediction, "无痕 词频 学习 自造词 锁定词序 个人语料 校准"),
        page("语音输入", smart, SettingsRoutes.SpeechToText, "语音转文本 语音 识别 麦克风 说话 听写 在线 本地 语音输入 开关 字幕 语音在哪 语音输入在哪 怎么说话"),
        page("手写", layouts, keysHandwriting, "手写 写字 笔迹 公式 手写模型"),
        page("剪贴板与常用语", system, SettingsRoutes.ClipboardPanel, "剪贴板 常用语 剪贴板面板 剪贴板与同步 菜单 更多 设置 面板 验证码 短信 复制"),
        page("扩展", system, SettingsRoutes.Market, "下载 输入方案 模型 插件 商店 扩展商店"),
        page("通用与系统", system, SettingsRoutes.Other, "其他设置 其他 更多 界面语言 显示语言 Language 后台 防清理 日志 设备信息"),
        page("备份与配置包", system, SettingsRoutes.Backup, "备份 恢复 备份与恢复 导出 导入 本地备份 换机 迁移 皮肤包 布局包 配置包 分享"),
        page("WebDAV 同步与备份", backup, SettingsRoutes.WebDav, "WebDAV 坚果云 网盘 云端 云备份 云同步 上传备份 定时备份 自动备份 剪贴板同步 Nextcloud 群晖"),
        page("关于 CJ输入法", system, SettingsRoutes.About, "CJIME 版本 开发者 联系 许可 检查更新 最新版本 源代码 更新内容", anchor = "关于"),
        // 输入 › 语言与方案
        SettingsSearchEntry("语言键切换方式", gestures, gesturePage, "语言键 切换语言 中英切换 循环切换 指定语言 英文 地球键 点按语言键", anchor = "语言键切换方式", section = "删除、回车、Shift 与语言键"),
        SettingsSearchEntry("全拼长句备选", chinesePath, chinese, "长句 备选 整句 候选 模型 cylm 全拼", section = "中文输出"),
        SettingsSearchEntry("繁体输出", chinesePath, chinese, "繁体 繁體 正体 简繁 简繁切换 简体 台湾 转换 注音简体 注音繁体 注音转简体 大千 ㄅㄆㄇ"),
        SettingsSearchEntry("生僻字", chinesePath, chinese, "生僻字 罕用字 缺字 打不出 大字表 扩展字 字库 冷僻字"),
        SettingsSearchEntry("日文汉字", chinesePath, chinese, "日文汉字 日语汉字 日本汉字 日本字 新字体 和制汉字 国字 日本人名 日本地名 打不出 字库"),
        SettingsSearchEntry("韩文汉字", chinesePath, chinese, "韩文汉字 韩语汉字 韩国汉字 韩国字 朝鲜汉字 国字 打不出 字库"),
        SettingsSearchEntry("粤语字", chinesePath, chinese, "粤语字 粤语 广东话 白话 香港字 佢 嘅 咗 打不出 字库"),
        SettingsSearchEntry("时间日期候选", chinesePath, chinese, "时间 日期 星期 今天 几点 当前时间 当前日期 年月日 联想 候选 ts 时间戳 unix"),
        SettingsSearchEntry("网址、邮箱框自动切英文", englishPath, english, "网址 邮箱 链接 地址栏 url email 自动英文 自动切英文 切成英文 变英文 中文 换软件 输入框"),
        SettingsSearchEntry("选词后自动加空格", englishPath, english, "英文 英语 空格 自动空格 自动加空格 补全 标点 iOS 苹果 西班牙语"),
        SettingsSearchEntry("打开键盘时退出英文", englishPath, english, "英文 中文 切回中文 回到中文 默认中文 固定中文 打开键盘 弹出键盘 换应用 回到应用 换输入框 中英 每次"),
        SettingsSearchEntry("英文拼写纠错", englishPath, english, "英文 拼写 纠错 错词 误触 打反 漏字 多字 漏空格", section = "英文输入"),
        SettingsSearchEntry("英文空格自动纠正", englishPath, english, "英文 自动纠正 空格 标点 自动替换 撤销 纠错", section = "英文输入"),
        SettingsSearchEntry("英文下一词", englishPath, english, "英文 英语 联想 下一个词 下一词 预测 联想词 next word 候选 Gboard"),
        SettingsSearchEntry("标点后自动加空格", englishPath, english, "英文 英语 空格 自动空格 自动加空格 标点 逗号 句号 问号 英文标点 标点空格 西班牙语"),
        SettingsSearchEntry("打 @ 时给邮箱后缀", englishPath, english, "邮箱 邮件 电子邮件 email 后缀 @ 艾特 qq.com 163 gmail 补全 联想 域名"),
        SettingsSearchEntry("候选里显示表情", chinesePath, chinese, "表情 emoji 联想表情 候选表情 开心 爱心 笑脸"),
        SettingsSearchEntry("候选显示全部表情", chinesePath, chinese, "表情 emoji 全部表情 所有表情 新表情 非常用 鹿 悬浮"),
        SettingsSearchEntry("打符号名出符号", chinesePath, chinese, "符号 符号名 加号 减号 等号 问号 括号 引号 百分号 标点 打字出符号 数学符号"),
        SettingsSearchEntry("希腊字母", chinesePath, chinese, "希腊 希腊字母 西塔 派 圆周率 阿尔法 贝塔 伽马 德尔塔 兰姆达 西格玛 欧米伽 xita pi alpha theta 数学符号 物理符号"),
        SettingsSearchEntry("智能标点", chinesePath, chinese, "智能标点 标点 半角 全角 数字 英文 自动半角 小数点 符号"),
        SettingsSearchEntry("交错排列注音键盘", chinesePath, chinese, "注音 大千 交错 直列 10列 11列 排列 布局 Gboard ㄅㄆㄇ ㄦ", section = "注音"),
        page("中文输入", languages, chinese, "中文 拼音 繁体 生僻字 日文汉字 韩文汉字 粤语字 时间日期 表情 符号名 希腊字母 纠错 模糊音 候选"),
        page("英文输入", languages, english, "英文 英语 网址 邮箱 自动空格 空格 邮箱后缀"),
        SettingsSearchEntry("导入方案", "$languages › 已安装的方案", SettingsRoutes.SchemaImport, "导入 导入方案 rime 方案文件 压缩包 zip yaml 外部方案 第三方方案 自定义方案 万象 雾凇 白霜 怎么导入 导入在哪", anchor = "已安装的方案"),
        page("已安装的方案", languages, SettingsRoutes.Schema, "下载 导入 启停 方案 部署 输入资源 排序 方案资源 启用14键 中文14键"),
        SettingsSearchEntry("Rime 配置文件", languages, SettingsRoutes.Schema, "rime 配置文件 yaml 高级 编辑 查看 源码 custom", anchor = "Rime 配置文件"),
        SettingsSearchEntry("外部方案配置", languages, SettingsRoutes.Schema, "外部方案 导入方案 配置 万象 雾凇 白霜 直接辅助 间接辅助 方案自带开关 键盘联动 方案语言", anchor = "已安装的方案"),
        page("双拼方案", languages, SettingsRoutes.DoublePinyin, "双拼 自定义双拼 首道双拼 小鹤双拼 自然码 智能ABC 拼音加加 微软双拼 乱序十七 乱序17 乱十七 17键双拼 分号 九键双拼 14键双拼 键位 韵母 零声母 新建 编辑 小鹤14 小鹤14键 双拼14键"),
        SettingsSearchEntry("双拼键位提示", qwertyPath, qwerty, "双拼 键位 提示 键位图 记不住 韵母 声母 显示 键盘上 主题 双拼主题 小鹤 自然码 乱序十七"),
        SettingsSearchEntry("ing 放在 Shift 键上", "$languages › 双拼方案", SettingsRoutes.DoublePinyin, "微软双拼 分号 ing Shift 大写键 分词键 L 最右边 布局 搜狗 讯飞 微信"),
        SettingsSearchEntry("微软双拼 ing 放 Shift 键", qwertyPath, qwerty, "微软双拼 分号 ing Shift 大写键 分词键"),
        SettingsSearchEntry("辅助码", "$languages › 双拼方案", SettingsRoutes.DoublePinyin, "辅助码 辅码 形码 音形 自然码辅助码 小鹤形码 鹤形 双拼辅助码 全拼辅助码 14键辅助码 自定义布局辅助码 手心 筛选 选字 导入 自定义辅助码 码表 txt 首右 墨奇 虎码 直接辅助 句中辅助 连打", section = "辅助码"),
        SettingsSearchEntry("双拼直接辅助", "$languages › 双拼方案", SettingsRoutes.DoublePinyin, "双拼直接辅助 直接辅助 句中辅助 连打 辅助码 形码 首右 自然码 小鹤 14键 合并键", section = "辅助码"),
        SettingsSearchEntry("全拼直接辅助", "$languages › 双拼方案", SettingsRoutes.DoublePinyin, "全拼直接辅助 直接辅助 全拼辅助码 形码 首右 自然码 小鹤 26键", section = "辅助码"),
        // 输入 › 键盘布局
        page("26 键", layouts, keysQwerty, "26键 全键盘 全拼 qwerty 中英混输"),
        page("九键", layouts, nine, "九键 9键 九宫格 拂动 触发距离 九键与 14 键"),
        SettingsSearchEntry("注音角标符号", layouts, keysZhuyin, "注音 大千 角标 上滑 下滑 符号 自定义 ㄅㄆㄇ ㄦ"),
        page("14 键", layouts, keysFourteen, "14键 十四键 双字母 左右滑动 合并键 九键与 14 键"),
        // 滑行输入提升到首页「输入」一级入口。
        page("滑行输入", input, glide, "滑行 划词 滑动输入 手势输入 swype 英文滑行 中文滑行 九键滑行 26键 九键"),
        SettingsSearchEntry("第三方方案滑行编码", glidePath, SettingsRoutes.ExternalGlide, "外部方案 第三方方案 滑行 编码 拼音映射"),
        SettingsSearchEntry("布局管理", layouts, SEARCH_TARGET_CUSTOM_LAYOUT, "自定义布局 自定义按键布局 切换栏 隐藏布局 布局排序 新建布局 复制 编辑按键排列", anchor = null),
        SettingsSearchEntry("横竖屏分开记布局", kbSizePath, kbSize, "横屏 竖屏 转屏 旋转 方向 横屏26键 竖屏九键 不同布局 分别 各自 记住布局"),
        SettingsSearchEntry("标点上屏首选", gestures, gesturePage, "标点 逗号 句号 问号 首选 第一个候选 上屏 候选上屏 打逗号 选词 搜狗"),
        SettingsSearchEntry("输入成对符号", gestures, gesturePage, "成对 配对 括号 引号 书名号 自动补全 闭合 光标中间"),
        SettingsSearchEntry("选完符号自动返回", gestures, gesturePage, "符号页 符号面板 自动返回 回到打字 回到键盘 选完 点完 退出符号 锁定符号"),
        SettingsSearchEntry("回车发送", gestures, gesturePage, "回车 发送 换行 enter 回车键发送消息 微信 QQ 直接发送 Ctrl+回车"),
        SettingsSearchEntry("分体键盘", kbSizePath, kbSize, "分体 分离 拆分 平板 两手 双手 间距 九键 数字"),
        SettingsSearchEntry("分体右半边补充 G、V 键", kbSizePath, kbSize, "分体 右边 右手 G键 V键 g v 重复 两个G 双G 两个V 双V 中排 底排 对齐 对称 右半边也放 G 键 分体右半边补充 G 键", section = "分体键盘"),
        SettingsSearchEntry("填满留空处", kbSizePath, kbSize, "一体 一体式 镂空 中缝 两侧 空白 留空 透明 遮住 背景 连起来 分体 填满键盘中缝与两侧空白"),
        SettingsSearchEntry("加宽按键", kbSizePath, kbSize, "按键宽度 键宽 宽键 按键间距 键间距 间隙 缝 留白 边距 误触 按错 手机"),
        SettingsSearchEntry("合并键均匀排布", layouts, keysFourteen, "合并键 合并 14键 17键 18键 20键 自定义布局 键宽 均匀 等宽 单键 放宽 对齐 小屏 窄屏"),
        SettingsSearchEntry("数字框自动数字键盘", layouts, keysNumber, "数字 验证码 号码 电话 数字键盘 自动弹出"),
        SettingsSearchEntry("数字键盘空格位置", layouts, keysNumber, "数字键盘 空格 小数点 点 返回 主键盘 互换 对调 位置 右栏", anchor = "数字键盘空格位置"),
        SettingsSearchEntry("数字键盘返回键与 123 同位", layouts, keysNumber, "数字键盘 同位 同位返回 互换 对调 符号 返回 主键盘 九键 123 中文 !@# 位置"),
        SettingsSearchEntry("数字键盘左栏符号", layouts, keysNumber, "数字键盘 左栏 侧栏 符号 运算符 加减乘除 + - * / 冒号 自定义 顺序 上下滑 数字侧栏"),
        SettingsSearchEntry("符号键盘底栏与常用符号", layouts, keysSymbol, "符号键盘 符号格 符号分类栏 常用符号 符号面板 锁定键 符号大小 符号单键", anchor = "符号键盘底栏"),
        SettingsSearchEntry("自定义布局编辑", layouts, keysCustom, "自定义布局 合并键 拆键 换位 17键 18键 自定义键位 新建布局 布局编辑 删除布局 删除自定义布局 放弃草稿", anchor = null),
        SettingsSearchEntry("隐藏符号键（!@#）", layouts, keysQwerty, "隐藏符号键 符号键 !@# 隐藏 去掉 不显示 底排 符号按键 26键 14键", anchor = "隐藏「!@# 符号」键"),
        SettingsSearchEntry("隐藏数字键（123）", layouts, keysQwerty, "隐藏数字键 数字键 123 隐藏 去掉 不显示 底排 数字按键 26键 14键", anchor = "隐藏「123 数字」键"),
        SettingsSearchEntry("隐藏语言键", layouts, keysQwerty, "隐藏语言键 语言键 语言切换键 地球键 中英键 中/英切换键 隐藏 去掉 不显示 底排 26键 14键", anchor = "隐藏「语言键」"),
        SettingsSearchEntry("语言键位置", gestures, gesturePage, "语言键 语言键位置 中英切换键 中/英切换键 语言切换键 地球键 位置 移动 回车左侧 空格左侧 数字键右侧 底排 26键 九键 14键 17键 笔画", anchor = "语言键位置"),
        SettingsSearchEntry("九键隐藏符号键与数字键", ninePath, nine, "九键 9键 隐藏符号键 隐藏数字键 隐藏语言键 !@# 123 隐藏 去掉 左侧符号栏", anchor = "隐藏「!@# 符号」键"),
        SettingsSearchEntry("隐藏符号键时左栏向下延伸", ninePath, nine, "九键 笔画 隐藏符号键 左侧符号栏 向下延伸 空格居中 123 移入左栏 双键位", anchor = "隐藏符号键时左栏向下延伸"),
        SettingsSearchEntry("按住 !@# / 123 键当 Ctrl 快捷键", layouts, keysQwerty, "Ctrl 快捷键 符号键 数字键 !@# 123 按住 复制 粘贴 剪切 全选 撤销 重做", anchor = "按住此键当 Ctrl 快捷键"),
        SettingsSearchEntry("26 键第二排两侧留白", layouts, keysQwerty, "第二排 留白 缩进 A L 延伸 整排拉伸 整排均分 等宽 26键 中排 两侧留白", anchor = "第二排两侧留白"),
        SettingsSearchEntry("14 键第二排两侧留白", layouts, keysFourteen, "第二排 留白 缩进 AS L 延伸 整排拉伸 整排均分 等宽 14键 中排 两侧留白", anchor = "第二排两侧留白"),
        SettingsSearchEntry("自定义布局第二排两侧留白", layouts, keysCustom, "第二排 留白 缩进 延伸 整排拉伸 整排均分 等宽 自定义布局 中排 两侧留白", anchor = "第二排两侧留白"),
        SettingsSearchEntry("独立分号键", layouts, keysCustom, "分号 独立分号 26键 L右边 双拼 分号键", anchor = "独立分号键"),
        SettingsSearchEntry("单键宽窄与内缩圆角", layouts, keysQwerty, "单键 宽窄 宽度 比例 内缩 视觉大小 独立圆角 单键圆角 单键尺寸 调节宽度", anchor = "单键宽窄与内缩圆角"),
        SettingsSearchEntry("单键皮肤与单键贴图", layouts, keysQwerty, "单键皮肤 单键贴图 单键背景 单键颜色 文字色 图标色 格式刷 皮肤格式刷 单独换肤 独立贴图 单个按键", anchor = "单键皮肤"),
        SettingsSearchEntry("单键音效与音效格式刷", layouts, keysQwerty, "单键音效 自定义音效 独立音效 音效格式刷 格式刷 单个按键 声音 音频 钢琴音", anchor = "单键音效"),
        SettingsSearchEntry("显示空格小符号与自定义空格文字", layouts, keysQwerty, "空格 小符号 空格文字 自定义空格 中文空格 英文空格 方案名 隐藏空格文字", anchor = "显示空格小符号 (␣)"),
        SettingsSearchEntry("显示删除图标与自定义删除键文字", layouts, keysQwerty, "删除键 退格图标 自定义删除文字 清空 隐藏删除图标", anchor = "显示删除图标 (⌫)"),
        SettingsSearchEntry("自定义符号键文字", layouts, keysQwerty, "符号键 !@# 符 自定义文字 显示文字 切换键", anchor = "自定义符号键文字"),
        SettingsSearchEntry("自定义数字键文字", layouts, keysQwerty, "数字键 123 自定义文字 显示文字 切换键", anchor = "自定义数字键文字"),
        SettingsSearchEntry("数字行", layouts, keysQwerty, "数字行 数字栏 一排数字 顶部数字 第五行 平板 1234567890 数字顺序 数字位置 自定义数字"),
        page("键盘尺寸与位置", kbSizePath, kbSize, "尺寸 大小 高度 宽度 调整尺寸 键盘调节 悬浮 浮动 分体 透明度 底部留白 单手 单手模式 位置 旋转"),
        SettingsSearchEntry("竖屏固定键盘高度", kbSizePath, kbSize, "键盘高度 竖屏高度 固定高度 高度 调高 调矮 键盘大小 变高 变矮"),
        SettingsSearchEntry("键盘各排高度比例", kbSizePath, kbSize, "行高 每排高度 数字行 第一排 第二排 第三排 底排 高度比例 键盘行高", anchor = "数字行高度"),
        SettingsSearchEntry("悬浮键盘模式", kbSizePath, kbSize, "悬浮键盘 浮动键盘 卡片悬浮 自由拖动 小键盘 悬浮"),
        SettingsSearchEntry("锁定悬浮键盘位置和大小", kbSizePath, kbSize, "固定悬浮键盘 防误拖 锁住 解锁 底部短横条 底部小锁 长按 宽高 四角"),
        SettingsSearchEntry("底部留白快捷按钮", bottomLiftPath, bottomLiftPage, "底部留白 快捷按钮 切换中英文 剪贴板 语音 收起键盘 开关 左右按钮 底部按钮 自定义"),
        SettingsSearchEntry("底部留白左侧按钮功能", bottomLiftPath, bottomLiftPage, "底部留白 左侧按钮 语言切换 剪贴板 语音 收起键盘 自定义", section = "底部留白快捷按钮"),
        SettingsSearchEntry("底部留白右侧按钮功能", bottomLiftPath, bottomLiftPage, "底部留白 右侧按钮 语言切换 剪贴板 语音 收起键盘 自定义", section = "底部留白快捷按钮"),
        SettingsSearchEntry("底部位置", bottomLiftPath, bottomLiftPage, "手势导航时键盘贴底 强制贴底 保留底栏 贴到最底 留出导航按钮 切换输入法按钮 收起键盘按钮 键盘底部留白 下边距 底部空白 贴到底 手势导航栏 忽略窗口边衬区 忽略系统窗口边衬区 边衬区 insets 全面屏手势 底部高度"),
        page("底部留白校准", bottomLiftPath, bottomLiftPage, "底部空白 多一行 全面屏手势 导航栏 挡住 按键重叠 底边拖不动 调低 抬高 恢复系统建议 滑块 坐标"),
        SettingsSearchEntry("底部留白区自定义背景色", bottomLiftPath, bottomLiftPage, "底部留白 背景色 底栏颜色 调色 自定义颜色"),
        SettingsSearchEntry("邻键纠错", chinesePath, chinese, "纠错 打错 误触 全拼 双拼 按错 相邻 26键", section = "拼音纠错"),
        SettingsSearchEntry("双拼邻键纠错", chinesePath, chinese, "双拼 纠错 打错 误触 按错 相邻 小鹤 自然码", section = "拼音纠错"),
        SettingsSearchEntry("顺序纠错", chinesePath, chinese, "纠错 顺序 打反 颠倒 换位 调换 字母顺序 交换 ain ian", section = "拼音纠错"),
        SettingsSearchEntry("多键纠错", chinesePath, chinese, "纠错 多键 多打 多按 重复按 多一个字母", section = "拼音纠错"),
        SettingsSearchEntry("漏键纠错", chinesePath, chinese, "纠错 漏键 漏打 少打 少一个字母 缺字母", section = "拼音纠错"),
        SettingsSearchEntry("中文键盘英文候选", chinesePath, chinese, "英文单词 英文候选 中文出英文 bug 不过 ok 常用英文 关闭英文", section = "中英混输"),
        SettingsSearchEntry("整句中英混输", chinesePath, chinese, "中英混输 中英混打 混输 混打 夹英文 拼音里打英文 中文里打英文 nihaohello", section = "中英混输"),
        SettingsSearchEntry("九键按数字也模糊", chinesePath, chinese, "九键模糊音 九宫格模糊音 九键 模糊音 数字 直接模糊 平翘舌 前后鼻音 性能 卡顿", section = "模糊音"),
        SettingsSearchEntry("模糊音与精确音同权", chinesePath, chinese, "模糊音 双拼模糊音 抢第一 首位 词频 上下文 同权 in ing 前后鼻音 平翘舌 应该", section = "模糊音"),
        SettingsSearchEntry("模糊音", chinesePath, chinese, "模糊音 模糊 平翘舌 前后鼻音 z zh c ch s sh n l f h r an ang en eng in ing u v ü lu lv nu nv 分不清 口音 方言 九键模糊音 九宫格 14键模糊音 14 键 双拼"),
        SettingsSearchEntry("英文滑行", glidePath, glide, "滑行 划词 滑动输入 手势输入 英文 整词 26键 swype 滑行输入"),
        SettingsSearchEntry("中文滑行", glidePath, glide, "滑行 划词 中文滑行 拼音滑行 双拼滑行 手势输入 26键 swype 中文滑行输入"),
        SettingsSearchEntry("九键滑行", glidePath, glide, "九宫格 九鍵 九键 滑行 连划 滑动拼音 连续输入 手势 九键滑行输入"),
        SettingsSearchEntry("逐字删除中文滑行", glidePath, glide, "滑行 划词 删除 退格 拼音 音节 中文"),
        SettingsSearchEntry("连滑自动上屏前词", glidePath, glide, "滑行 划词 连续滑行 自动上屏 前词 直接上屏 中文 Gboard"),
        SettingsSearchEntry("滑行时实时显示词", glidePath, glide, "滑行 实时 预览 显示 抬手 gboard 划词 swype"),
        SettingsSearchEntry("空格两侧的标点", qwertyPath, keysQwerty, "逗号键 句号键 空格 标点 全角 半角 宽度 日语 顿号 自定义 点按功能 快捷功能 启动应用"),
        SettingsSearchEntry("空格左侧逗号键", qwertyPath, keysQwerty, "逗号 空格 加宽 标点"),
        SettingsSearchEntry("首字母大写", englishPath, english, "英文句首自动大写 英文键盘 首句大写 句首大写 自动大写 大小写"),
        SettingsSearchEntry("空格右侧句号键", qwertyPath, keysQwerty, "句号 空格 标点"),
        SettingsSearchEntry("Shift 键分词", gestures, gesturePage, "分词 分词键 隔音符 分隔符 Shift 大小写 大写键 音节 西安 xian 撇号 单引号 英文 缩写 what's", anchor = "Shift 键分词", section = "删除、回车、Shift 与语言键"),
        SettingsSearchEntry("点一下 Shift 锁定大写", gestures, gesturePage, "Shift 大写锁定 锁定大写 一直大写 全大写 大写键 Caps Lock 大小写 单次大写 连点两下", anchor = "点一下 Shift 锁定大写", section = "删除、回车、Shift 与语言键"),
        SettingsSearchEntry("拖到候选选词的距离", ninePath, nine, "九键 0键 零键 拖动 拖拽 托转 选词 候选 距离 阈值 Shift 百分比 拖线"),
        SettingsSearchEntry("拂动选字母", ninePath, nine, "九键 拂动 滑动 长按 数字 字母 字母菜单 上下左右"),
        SettingsSearchEntry("九键滑动动作", ninePath, nine, "九键 下滑 上滑 全选 复制 粘贴 剪切 撤销 剪贴板 快捷 森林集"),
        SettingsSearchEntry("左右滑动选字母", ninePath, keysFourteen, "14键 双字母键 滑动 选字母 小鹤 双拼 左滑 右滑 自建 合并 18键"),
        SettingsSearchEntry("滑动触发距离", ninePath, nine, "距离 灵敏度 误触 拂动 滑动 dp", section = "拂动选字母"),
        SettingsSearchEntry("拂动时显示方向圆盘", ninePath, nine, "圆盘 方向 箭头 拂动 提示", section = "拂动选字母"),
        // 输入 › 按键与手势
        SettingsSearchEntry("按键角标的符号和数字", gestures, gesturePage, "角标 角标输入方式 滑动输入 长按输入 符号 数字 上滑 下滑 输入方式 手势预设 预设 关闭角标滑动 长按时间 长按时长 长按触发 触发时间"),
        SettingsSearchEntry("长按弹出字母气泡", gestures, gesturePage, "长按 字母 大写 小写 音调 气泡 弹出 拼音声调 九键 字母键长按弹出大小写 字母菜单 滑动＋字母气泡", section = "按键角标的符号和数字"),
        SettingsSearchEntry("长按默认首选", gestures, gesturePage, "长按 首选 默认 上角标 下角标 大写字母 菜单", section = "按键角标的符号和数字"),
        SettingsSearchEntry("长按菜单隐藏元音变音字母", gestures, gesturePage, "元音 变音 声调 音调 隐藏 aeiou 长按菜单", section = "按键角标的符号和数字"),
        SettingsSearchEntry("长按触发时长", gestures, gesturePage, "长按 时长 延迟 触发时间 秒 符号 字母", section = "按键角标的符号和数字"),
        SettingsSearchEntry("反转上下滑方向", gestures, gesturePage, "反转 方向 上滑 下滑 上拉 下拉 删除键 清空 撤销"),
        SettingsSearchEntry("左右滑动删除", gestures, gesturePage, "删除键 左滑 右滑 滑动删除 按距离 向后删 Delete 光标后 连删 长按 误触 撤回 恢复", section = "删除键"),
        SettingsSearchEntry("长按删除速度", gestures, gesturePage, "删除键 长按 按住 连删 连续删除 速度 快慢 振动 震动 退格 回删", section = "删除键"),
        SettingsSearchEntry("删除键上下滑动作", layouts, keysQwerty, "删除键 删除键单独反向 反向 反转 对调 上滑 下滑 清空 撤回 撤销 方向 全选 复制 剪切 粘贴 剪贴板 常用语", section = "删除键"),
        SettingsSearchEntry("回车键上下滑动作", layouts, keysQwerty, "回车键 发送键 确定键 上滑 下滑 换行 剪贴板 常用语 收起键盘 展开候选 清空 撤销 全选 复制 剪切 粘贴"),
        SettingsSearchEntry("清空滑动距离", gestures, gesturePage, "删除键 清空 撤回 撤销 上滑 下滑 距离 灵敏度 滑不到 屏幕边缘", section = "删除键"),
        SettingsSearchEntry("打字中清空整个输入框", gestures, gesturePage, "清空 删除键 上滑 拼音 候选 输入框 全部 一次 跳过候选", section = "删除键"),
        SettingsSearchEntry("只清空光标前的内容", gestures, gesturePage, "清空 删除键 上滑 下滑 光标前 光标后 保留 部分 一半", section = "删除键"),
        SettingsSearchEntry("长按语言键切换输入法", gestures, gesturePage, "语言键 地球键 底部留白 长按 切换输入法 选择输入法 其他输入法 系统输入法 KeePassDX 密码键盘"),
        SettingsSearchEntry("长按语言键弹出列表", gestures, gesturePage, "语言键 切换语言 长按 时长 语言列表 秒", section = "时长与距离"),
        SettingsSearchEntry("符号键松手打开符号的时限", layouts, keysQwerty, "符号键 !@# Ctrl 控制键 快捷键 复制 粘贴 剪切 撤销 全选 长按 时长 时限 过期 秒", section = "按住此键当 Ctrl 快捷键"),
        SettingsSearchEntry("键盘面板滑动光标", gestures, gesturePage, "光标 移动 滑动 整个键盘 键盘滑动 滑动移动光标 整个键盘滑动移动光标 关闭", section = "光标与空格"),
        SettingsSearchEntry("空格横滑移动光标", gestures, gesturePage, "空格 横滑 左右滑动 光标 移动 无需长按 不用长按 快速", section = "光标与空格"),
        SettingsSearchEntry("底部留白滑动移动光标", bottomLiftPath, bottomGesturePage, "光标 移动 滑动 底部 留白 抬高 键盘下面 空白 选择 扩选"),
        SettingsSearchEntry("底部留白长按拖选", bottomLiftPath, bottomGesturePage, "底部 留白 长按 1秒 拖选 选中 文字 扩选 震动 振动 光标", section = "底部留白滑动移动光标"),
        SettingsSearchEntry("按键区挡住屏幕边缘手势", gestures, gesturePage, "边缘 侧滑 返回 手势 防误触 误触 丢字 吞字 侧边栏 分屏 荣耀 华为 贴边 a键", section = "屏幕边缘"),
        SettingsSearchEntry("长按空格多久开始", gestures, gesturePage, "长按空格 时长 秒 延迟 移动光标 连续输入空格 开关语音 说话", section = "时长与距离"),
        SettingsSearchEntry("从中间滑到边缘走几行", gestures, gesturePage, "光标 一行 行数 灵敏 灵敏度 速度 平板 大屏 滑到边缘", section = "时长与距离"),
        SettingsSearchEntry("上下滑输入符号的距离", gestures, gesturePage, "上滑 下滑 符号 角标 误触 灵敏 灵敏度 距离 滑动距离 打拼音 不小心", section = "时长与距离"),
        SettingsSearchEntry("光标每移动一字所需距离", gestures, gesturePage, "光标 距离 灵敏 灵敏度 速度 dp 毫米", section = "时长与距离"),
        SettingsSearchEntry("移动光标时振动", gestures, gesturePage, "光标 振动 震动 触感", section = "光标与空格"),
        SettingsSearchEntry("移动光标时播放按键音", gestures, gesturePage, "光标 声音 按键音", section = "光标与空格"),
        SettingsSearchEntry("长按空格", gestures, gesturePage, "空格 长按 移动光标 连续空格 语音 语音开关 按住说话 麦克风 上滑取消 松手取消 取消语音", section = "光标与空格"),
        SettingsSearchEntry("空格键笔画筛选", gestures, gesturePage, "空格 笔画 笔画筛选 筛选候选 偏旁 部首 划笔画 手写笔画", section = "光标与空格"),
        SettingsSearchEntry("按键区笔画筛选", gestures, gesturePage, "按键区 键盘区 笔画 笔画筛选 筛选候选 偏旁 部首 划笔画 手写笔画", section = "光标与空格"),
        SettingsSearchEntry("展开时顶部候选栏笔画筛选", gestures, gesturePage, "展开 候选栏 横向 顶部 笔画 笔画筛选 筛选候选 偏旁 部首", section = "光标与空格"),
        SettingsSearchEntry("展开候选区直接画笔画筛选", gestures, gesturePage, "展开 候选区 候选页 网格 直接画 笔画 笔画筛选 筛选候选 翻页键", section = "光标与空格"),
        // 输入 › 物理键盘
        SettingsSearchEntry("Ctrl + 空格", hardware, SettingsRoutes.HardwareKeyboard, "ctrl 空格 语言切换 快捷键 循环切换"),
        SettingsSearchEntry("右 Alt 按住说话", hardware, SettingsRoutes.HardwareKeyboard, "右alt alt 按住说话 语音 松开上屏 豆包 物理键盘 实体键盘"),
        SettingsSearchEntry("工具快捷键", hardware, SettingsRoutes.HardwareKeyboard, "快捷键 ctrl alt 标点 剪贴板 语音 alt+v alt+h sym 符号键 关闭快捷键 快捷键冲突"),
        SettingsSearchEntry("候选翻页", hardware, SettingsRoutes.HardwareKeyboard, "翻页 上一页 下一页 减号 等号 中括号 逗号 句号"),
        SettingsSearchEntry("候选快选", hardware, SettingsRoutes.HardwareKeyboard, "快选 二选 三选 分号 单引号 引号 ; ' 选词 候选"),
        SettingsSearchEntry("分号选第 2 候选", hardware, SettingsRoutes.HardwareKeyboard, "分号 ; 二选 第二 候选 快选 快捷选词 实体键盘", section = "候选快选"),
        SettingsSearchEntry("单引号选第 3 候选", hardware, SettingsRoutes.HardwareKeyboard, "单引号 引号 ' 三选 第三 候选 快选 快捷选词 实体键盘", section = "候选快选"),
        SettingsSearchEntry("候选跟随光标", hardware, SettingsRoutes.HardwareKeyboard, "候选 跟随 光标 浮窗 浮条 位置"),
        SettingsSearchEntry("实体键盘联想", hardware, SettingsRoutes.HardwareKeyboard, "实体键盘 物理键盘 联想 联想词 预测 候选 开关"),
        SettingsSearchEntry("靠边停靠", hardware, SettingsRoutes.HardwareKeyboard, "停靠 吸附 边缘 竖条 浮窗 浮条"),
        SettingsSearchEntry("锁定浮窗位置", hardware, SettingsRoutes.HardwareKeyboard, "锁定 固定 不能拖 拖不动 误拖 浮窗 浮条 工具条 位置"),
        SettingsSearchEntry("浮条按钮", hardware, SettingsRoutes.HardwareKeyboard, "浮条 按钮 收起 展开 隐藏 始终显示 键盘 语言 表情 剪贴板 语音 设置"),
        SettingsSearchEntry("闲置半透明", hardware, SettingsRoutes.HardwareKeyboard, "半透明 淡出 透明度 闲置 浮条 浮窗", section = "浮条按钮"),
        SettingsSearchEntry("浮条大小", hardware, SettingsRoutes.HardwareKeyboard, "浮条大小 缩放 尺寸 放大 缩小 物理键盘 浮条", section = "浮条按钮"),
        SettingsSearchEntry("游戏直通", hardware, SettingsRoutes.HardwareKeyboard, "游戏 打游戏 玩游戏 wasd 按键被吞 收不到 不弹键盘 蓝牙键盘 otg 外接键盘 实体键盘"),
        SettingsSearchEntry("按应用直通", hardware, SettingsRoutes.HardwareKeyboard, "直通 应用 远程桌面 投屏 模拟器 方向键 按键被吞 实体键盘"),
        // 外观 › 主键盘按键区 › 皮肤
        SettingsSearchEntry("显示模式", theme, themeMaterial, "深色 浅色 跟随系统 夜间 暗色 黑色 白色 明暗 日间"),
        SettingsSearchEntry("深浅色共用一套自定义皮肤", theme, themeMaterial, "深浅共用 暗色皮肤 深色皮肤 单键皮肤 同步 共享 通用"),
        SettingsSearchEntry("玻璃效果", theme, themeMaterial, "玻璃 毛玻璃 透明 材质 磨砂", section = "材质效果"),
        SettingsSearchEntry("透明度与模糊", theme, themeMaterial, "透明度 模糊 模糊强度 背景不透明度 按键不透明度 玻璃", section = "玻璃效果"),
        SettingsSearchEntry("液态玻璃", theme, themeMaterial, "液态 液体 玻璃 高光 亮边 反光 iOS 苹果 Liquid Glass", section = "玻璃效果"),
        SettingsSearchEntry("液态玻璃强度", theme, themeMaterial, "液态 液体 玻璃 强度 加强 最强 标准 更强 更明显 折射 厚度 高光 亮边 色散 透镜 彩虹", section = "液态玻璃"),
        SettingsSearchEntry("候选与图标防遮挡光晕", theme, themeMaterial, "光晕 发光 白边 白光 托底 柔光 候选光晕 玻璃光晕 阴影", section = "玻璃效果"),
        SettingsSearchEntry("浅色遮罩", theme, themeImage, "遮罩 变暗 暗度 压暗 变淡 发白 图片太暗 图片太淡 图片看不清 背景亮度 背景暗度 白天", section = "背景图片"),
        SettingsSearchEntry("深色遮罩", theme, themeImage, "遮罩 变暗 暗度 压暗 变淡 图片太暗 图片太淡 图片看不清 背景亮度 背景暗度 黑夜 夜间", section = "背景图片"),
        SettingsSearchEntry("配色方案", theme, themeMaterial, "配色 颜色 主题色 皮肤 预览"),
        SettingsSearchEntry("自由调色", theme, themeColor, "自由调色 全自由调色板 调色板 自定义配色 背景色 键帽色 候选色 强调色 浅色配色 深色配色 HSV 色码", anchor = null),
        SettingsSearchEntry("无按键边框（透明键帽）", theme, themeMaterial, "透明键帽 全透明 无按键边框 无边框 透明按键 透出背景 仅显示文字"),
        SettingsSearchEntry("按键阴影", theme, themeMaterial, "阴影 去除阴影 去掉阴影 投影 扁平 边界颜色 按键边框 按键阴影"),
        SettingsSearchEntry("整图覆盖按键皮肤", theme, themeImage, "整图覆盖 按键皮肤 一张图 整张图 覆盖 键帽贴图 不裁切 不拉伸 整图 整图在上 整图在下 单键叠加 图层顺序"),
        SettingsSearchEntry("用自己的图片", theme, themeImage, "背景图 背景图片 自定义背景 图片 照片 相册 壁纸 我的图片 换背景 换一张 调整图片 调整位置 裁剪 缩放 对齐 留白 删除图片 使用背景图片 关掉图片", section = "背景图片"),
        SettingsSearchEntry("动态背景", theme, themeImage, "动图 动态壁纸 背景动 会动 缓动 放大 缩小 推远 拉近 平移 左右移动 轮换 组合 速度 ken burns 背景动画", section = "背景图片"),
        SettingsSearchEntry("轮播图片", theme, themeImage, "轮播 多张图片 多图 幻灯片 图片切换 换图 相册 背景图 加图片 清空轮播 删除轮播 删掉一张", section = "背景图片"),
        SettingsSearchEntry("本地皮肤保存位", theme, themeImage, "皮肤包 保存位 槽位 皮肤预览 切换皮肤 收藏皮肤 导出 导入 卸载皮肤 还原默认外观 恢复默认 清除皮肤 重置外观", section = "背景图片"),
        SettingsSearchEntry("键盘装饰贴纸", theme, themeImage, "贴纸 装饰 键盘前 键盘后 上边沿 超出 PNG 透明贴图 挂件", section = "背景图片"),
        SettingsSearchEntry("视觉样式", theme, themeMaterial, "样式 圆角 扁平 立体 材质 默认 霓光描边"),
        SettingsSearchEntry("按键形状", theme, themeMaterial, "形状 圆角 圆角矩形 大圆角 胶囊 弧度 方形 方角 直角 方块 键帽 按键外形 按键形状与圆角 iOS 无框 无间距 分割框 网格 边框"),
        SettingsSearchEntry("自定义字体与字体库", theme, themeFont, "字体 导入字体 ttf otf 换字体 按键字体 候选字体 编码字体 字体库", anchor = null),
        SettingsSearchEntry("彩色字体配色模式", theme, themeFont, "彩色字体 字体自带颜色 保留字体原色 自定义颜色覆盖 染色 颜色冲突 字体颜色"),
        SettingsSearchEntry("强调元音与改位字母", layouts, keysCustom, "元音 AEIOU 改位字母 强调 高亮 颜色", anchor = "强调元音 A E I O U"),
        SettingsSearchEntry("按键字号", theme, themeFont, "字号 字体 文字大小 按键文字 字体大小 上下偏移 字母位置 主字位置 垂直偏移"),
        SettingsSearchEntry("编码显示区", look, preeditDisplay, "编码 预编辑 拼音 气泡 浮条 编码显示 编码外观", anchor = null),
        SettingsSearchEntry("显示编码预览", preeditPath, preeditDisplay, "编码预览 隐藏编码 关闭编码 拼音预览 编码开关 显示拼音编辑栏 顶部 拼音浮条"),
        SettingsSearchEntry("展开候选时显示编码", preeditPath, preeditDisplay, "展开候选 仅展开候选时显示 编码 拼音 显示编码 预编辑"),
        SettingsSearchEntry("锁定悬浮编码位置", preeditPath, preeditDisplay, "锁定编码 悬浮编码 防误拖 编码位置 固定编码 拖动编码", section = "编码显示"),
        SettingsSearchEntry("编码外观样式与字重", preeditPath, preeditDisplay, "编码外观 编码字号 编码字重 编码背景图 编码对齐 靠左 居中 靠右", anchor = "编码字重", section = "编码显示"),
        SettingsSearchEntry("候选栏与工具栏", look, candidatePage, "候选栏 候选词 工具栏 联想 纠错 图标 排列", anchor = null),
        SettingsSearchEntry("顶部工具栏快捷按钮", candidates, candidateToolbar, "工具栏 快捷按钮 排序 隐藏 图标 剪贴板 语音 表情 翻译 菜单 拍照识字 OCR 表格", anchor = null),
        SettingsSearchEntry("主键盘按键区", look, SettingsRoutes.zone(SettingsZone.KEYBOARD.key), "键盘 按键 功能 尺寸 皮肤 贴图 单键 音震光效 声音 振动 视觉工坊", anchor = null),
        SettingsSearchEntry("底部留白与快捷栏", look, bottomLiftPage, "底部留白 快捷按钮 留白手势 滑动光标 拖选", anchor = null),
        SettingsSearchEntry("Emoji 显示大小", theme, themeFont, "emoji 表情 表情大小 表情字号 表情尺寸 视觉工坊 放大 缩小"),
        SettingsSearchEntry("键帽字母大小写", theme, themeFont, "大写 小写 大小写 字母 键帽 按键文字 显示 干净 简洁 中英 中文 英文 分辨 区分 搜狗 盲打 大写QWER 字母键显示大写 中文键盘字母显示大写"),
        SettingsSearchEntry("上下滑输入符号", gestures, gesturePage, "角标 符号 上滑 下滑 上下滑 拖动 滑动 关闭 关掉 误触 滑到哪个键 三星 滑动按键 手势"),
        SettingsSearchEntry("上方角标提示", theme, themeFont, "角标 提示 符号 显示 上方 干净 干净模式 简洁 隐藏 上角标 隐藏上角标 单键角标 隐藏单个角标 上方角标"),
        SettingsSearchEntry("下方角标提示", theme, themeFont, "角标 提示 符号 显示 下方 干净 干净模式 简洁 隐藏 下角标 隐藏下角标 单键角标 隐藏单个角标 下方角标"),
        SettingsSearchEntry("英文跟随中文角标（自动转半角）", layouts, keysQwerty, "英文 角标 跟随中文 同步 半角 按键符号"),
        SettingsSearchEntry("隐藏角标时同步关闭对应滑动触发", theme, themeFont, "隐藏角标 关闭滑动 角标 盲滑 误触 上滑 下滑 字体显示"),
        SettingsSearchEntry("快捷功能显示为图标", layouts, keysQwerty, "角标图标 数字行图标 快捷功能图标 图标与文字 快捷功能"),
        SettingsSearchEntry("角标不透明度", theme, themeFont, "角标 透明度 不透明度 淡 变淡 减淡 颜色 灰 玻璃 层次 突出 主字"),
        SettingsSearchEntry("功能键仅显示图标", theme, themeFont, "空格 方案名 方案名称 隐藏 不显示 删除键 清空 重输 提示 小字 功能键 图标 闪显 干净 功能键不显示提示字 隐藏功能键提示字"),
        SettingsSearchEntry("点按弹出气泡", gestures, gesturePage, "气泡 预览 弹出 按键放大"),
        SettingsSearchEntry("底部圆角与透明导航栏", kbSizePath, kbSize, "圆角 导航栏 底部 直角 键盘底部样式"),
        // 外观 › 候选词
        SettingsSearchEntry("候选字大小", candidates, candidatePage, "候选 字号 字体大小 文字大小"),
        SettingsSearchEntry("候选词字重", candidates, candidatePage, "候选字重 粗细 加粗 细体 候选字体"),
        SettingsSearchEntry("候选注释大小", candidates, candidatePage, "候选注释 字号 大小 拼音注释 释义大小", section = "候选注释"),
        SettingsSearchEntry("候选词间距加宽", candidates, candidatePage, "候选 间距 间隔 太挤 密度 单字 宽松 分隔线 竖线"),
        // 11-09 反馈：有人按「取消候选按钮」「关闭候选按钮」找，记不住「候选栏」在前。
        SettingsSearchEntry("候选栏取消按钮", candidates, candidatePage, "取消 左箭头 取消输入 取消候选 关闭候选 取消候选按钮 关闭候选按钮 候选时取消按钮 关闭按钮 返回按钮 返回键 退出输入 取消联想 关闭联想"),
        SettingsSearchEntry("联想关闭键用叉号", candidates, candidatePage, "联想 关闭联想 取消联想 关闭键 关闭按钮 叉 叉号 圆叉 左箭头", section = "候选栏取消按钮"),
        SettingsSearchEntry("联想时展开键改为取消联想", candidates, candidatePage, "联想 取消联想 关闭联想 右上角 展开按钮 展开键 叉号"),
        SettingsSearchEntry("候选栏按钮按压高亮", candidates, candidatePage, "按住 反馈 取消键 关闭 展开箭头"),
        SettingsSearchEntry("候选注释", candidates, candidatePage, "注释 显示 自动 隐藏 候选显示"),
        SettingsSearchEntry("候选差异字高亮", candidates, candidatePage, "候选 高亮 差异字 差异高亮 替代候选 长句 颜色 变色 关闭"),
        SettingsSearchEntry("手写候选显示五笔编码", candidates, candidatePage, "手写 五笔 五笔编码 反查 编码 候选注释", section = "候选注释"),
        SettingsSearchEntry("候选注释内容", candidates, candidatePage, "注释 拼音 释义 辅助码 辅码 形码 翻译 编码 中英 英文意思 词典 英文 单词 英文单词 选英文 出英文 上屏英文 打英文 中译英 下一项 长按下一项 shift", section = "候选注释"),
        SettingsSearchEntry("候选首词划选改错", candidates, candidateSmart, "首候选拖动局部修改 长句首词划选改错 局部修改 首候选 拖动 拖选 划选 句内改错 改错 误触 候选栏"),
        // 九键的「下一项」键：搜「下一项」时排在上面「候选注释内容」后面（同分按先后）
        SettingsSearchEntry("去掉 0 键，回车加高", ninePath, nine, "九键 0键 零键 数字0 去掉0 大回车 回车加高 合并 下一项 上一项 回车键 确定键"),
        SettingsSearchEntry("笔画去掉 0 键，回车加高", layouts, keysStroke, "笔画 0键 零键 数字0 去掉0 大回车 回车加高 合并 回车键 确定键"),
        SettingsSearchEntry("笔画编码显示成 一丨丿丶乛", layouts, keysStroke, "笔画 编码 输入串 hspnz 字母 横竖撇点折 一丨丿丶乛 笔画显示 部首 乛 乙"),
        SettingsSearchEntry("显示纠错标记", candidates, candidatePage, "纠错 拼音 标注 红字 隐藏"),
        SettingsSearchEntry("编码显示", preeditPath, preeditDisplay, "预编辑 输入框 候选栏 编码位置 拼音显示 拼音框 拼音浮框 拼音气泡"),
        SettingsSearchEntry("双拼编码显示全拼", "$languages › 双拼方案", SettingsRoutes.DoublePinyin, "编码 显示 双拼键 原始按键 按键 字母 全拼 拼音 ul pb 小鹤 九键", section = "通用"),
        SettingsSearchEntry("拼音位置", preeditPath, preeditDisplay, "拼音放在键盘内 候选上方 候选栏左侧 气泡 浮在上方 一行小字 微信 候选栏内部 拼音 编辑 遮挡 底栏 抢戏"),
        SettingsSearchEntry("拼音气泡不透明度", preeditPath, preeditDisplay, "拼音 气泡 透明度 不透明度 透明 看不清 实底 浮条", section = "编码显示"),
        SettingsSearchEntry("横向候选初始词数", candidates, candidatePage, "每页候选词数 横向 候选数量 分页 每页 个数"),
        // 外观 › 主键盘按键区 › 音震光效
        SettingsSearchEntry("启用按键音", effect, effectPage, "按键音 声音 音效 静音 打字声"),
        SettingsSearchEntry("按键音色", effect, effectPage, "音色 Rain75 紫薇轴 线性轴 机械键盘 实体键盘 按键声音 音效", section = "按键音效"),
        SettingsSearchEntry("音量大小", effect, effectPage, "音量 声音大小 按键音", section = "按键音效"),
        SettingsSearchEntry("录屏时包含按键音", effect, effectPage, "录屏 录制 屏幕录制 按键音 媒体音量 声音", section = "按键音效"),
        SettingsSearchEntry("触觉反馈模式", effect, effectHaptic, "振动 震动 触感 触觉 跟随系统 关闭振动 马达"),
        SettingsSearchEntry("按键抬起振动", effect, effectHaptic, "抬起 松手 振动 震动", section = "振动反馈"),
        SettingsSearchEntry("按键振动时长", effect, effectHaptic, "振动 震动 时长 强度", section = "振动反馈"),
        SettingsSearchEntry("长按振动时长", effect, effectHaptic, "长按 振动 震动 时长", section = "振动反馈"),
        SettingsSearchEntry("按键振动振幅", effect, effectHaptic, "振动 震动 振幅 强度 力度 马达", section = "振动反馈"),
        SettingsSearchEntry("长按振动振幅", effect, effectHaptic, "长按 振动 震动 振幅 强度", section = "振动反馈"),
        SettingsSearchEntry("按键动效", effect, effectVisual, "动效 动画 缩放 回弹 键帽"),
        SettingsSearchEntry("键内炫光", effect, effectVisual, "炫光 发光 光效 渐变 彩虹"),
        SettingsSearchEntry("键缝动效", effect, effectVisual, "键缝 动效 动画 光线 线路 流光 扩散 特效"),
        // 智能 › 词库
        page("导入的词库", dictionary, SettingsRoutes.CellDictionaries, "分类词库 细胞词库 搜狗 scel txt json 导入词库 下载词库 本地导入 删除词库 自动更新词库 词库更新 在线词库 新词 导出词库 导出 QQ 百度 Gboard 微软拼音 dctx 电脑版"),
        SettingsSearchEntry("自动更新词库", "$dictionary › 导入的词库", SettingsRoutes.CellDictionaries, "分类词库 细胞词库 新词 自动更新 词库更新"),
        SettingsSearchEntry("分类词库英文候选", "$dictionary › 导入的词库", SettingsRoutes.CellDictionaries, "分类词库 英文 英文候选 导入词库 中文键盘"),
        SettingsSearchEntry("我的短语", dictionary, SettingsRoutes.Dictionary, "自定义短语 短语 快捷短语 常用语 编码"),
        SettingsSearchEntry("英文词库", dictionary, SettingsRoutes.Dictionary, "cyime_en_memory 英文自造词 英文记忆 英文词 个人英文词 英文固定"),
        SettingsSearchEntry("查词", dictionary, SettingsRoutes.Dictionary, "方案词库 词库 词条 编码 查找"),
        SettingsSearchEntry("删掉的候选", dictionary, SettingsRoutes.Dictionary, "屏蔽的候选 屏蔽 恢复 候选 九键 删词 忘记"),
        // 智能 › 联想与词频学习
        SettingsSearchEntry("启用智能联想", candidates, candidateSmart, "联想 开关 预测 基础联想"),
        SettingsSearchEntry("空格上屏联想候选", candidates, candidateSmart, "空格 联想 上屏", section = "智能联想"),
        SettingsSearchEntry("退格直接删字", candidates, candidateSmart, "退格 删除 删除键 删字 联想 收起联想 按两下 清空 正文 上滑 下滑 滑动清空时跳过联想 跳过联想"),
        SettingsSearchEntry("删字后给同音字", candidates, candidateSmart, "退格 删除 删除键 删错 恢复 撤销 同音字 纠错"),
        SettingsSearchEntry("删空字符后恢复联想", candidates, candidateSmart, "删空 字符 恢复 联想", section = "联想行为"),
        SettingsSearchEntry("连续联想", candidates, candidateSmart, "连续 联想 推理", section = "智能联想"),
        SettingsSearchEntry("单次联想", candidates, candidateSmart, "单次 联想 停止", section = "智能联想"),
        SettingsSearchEntry("无痕模式", prediction, SettingsRoutes.SmartPrediction, "无痕 隐私 不学习 不记录 剪贴板 私密 密码"),
        SettingsSearchEntry("删掉刚打的词不学习", prediction, SettingsRoutes.SmartPrediction, "自学习 学习 误触 怪词 删除 退格 删掉 不记 词库 调频", section = "无痕与词频学习"),
        SettingsSearchEntry("锁定词序", prediction, SettingsRoutes.SmartPrediction, "锁定词权 词权 词频 调频 固定 顺序 盲打 专业 不学习 候选顺序", section = "无痕与词频学习"),
        SettingsSearchEntry("显示自造词角标", prediction, SettingsRoutes.SmartPrediction, "自造词 编辑 角标 圆点 小圆点 铅笔 图标 学到的词 用户词 隐藏", section = "无痕与词频学习"),
        SettingsSearchEntry("用户学习数据", prediction, SettingsRoutes.SmartPrediction, "学习 记忆 个人语料 导出 导入 保存 统计 学习文件"),
        SettingsSearchEntry("数字出短语", prediction, SettingsRoutes.SmartPrediction, "数字 短语 我的短语 自定义短语 邮箱 网址 号码 数字串 候选"),
        SettingsSearchEntry("英文出短语", prediction, SettingsRoutes.SmartPrediction, "英文 字母 短语 我的短语 自定义短语 编码 英文状态 候选"),
        SettingsSearchEntry("联想常用数字", prediction, SettingsRoutes.SmartPrediction, "数字 常用数字 号码 电话 联想 学习 候选"),
        SettingsSearchEntry("全输入联想与局部改错自递进", prediction, SettingsRoutes.SmartPrediction, "联想 自递进 局部改错 重排 自学习"),
        SettingsSearchEntry("个人整句滑行自递进校准", glidePath, glide, "滑行 整句 自递进 校准 偏移 个人短语"),
        SettingsSearchEntry("查看 / 导入导出自学习校准数据", prediction, SettingsRoutes.SmartPrediction, "导入 导出 备份 脱敏 轨迹 样本 报告 自学习 校准 点按 偏移", section = "自学习校准与诊断"),
        SettingsSearchEntry("整句滑行历史调优", prediction, SettingsRoutes.SmartPrediction, "滑行 历史 调优 参数 回放", section = "自学习校准与诊断"),
        // 智能 › 语音输入
        SettingsSearchEntry("屏蔽外放音", speech, SettingsRoutes.SpeechToText, "屏蔽 外放 压低音量 暂停播放 不屏蔽 静音 音乐 视频 媒体 声音 其他声音 音频焦点 录音 语音", section = "语音输入"),
        SettingsSearchEntry("连续语音", speech, SettingsRoutes.SpeechToText, "连续语音 开车连续语音 开车 驾驶 免手 连续 自动 接着听 发送 语音", section = "语音输入"),
        SettingsSearchEntry("锁屏与长时间后保持连续语音", speech, SettingsRoutes.SpeechToText, "锁屏 熄屏 后台 长时间 连续语音 语音保持 不断开", section = "连续语音"),
        SettingsSearchEntry("本地模型空闲释放", speech, SettingsRoutes.SpeechToText, "本地模型 释放 卸载 常驻 内存 省电 闲置 分钟 语音模型", section = "识别方式"),
        SettingsSearchEntry("隔空输入", speech, SettingsRoutes.SpeechToText, "隔空输入 电脑 Windows 发到电脑 手机说话 电脑打字 远程 光标 微信", section = "语音输入"),
        SettingsSearchEntry("用蓝牙耳机的麦克风", speech, SettingsRoutes.SpeechToText, "蓝牙 蓝牙耳机 耳机 麦克风 骑车 收音 语音", section = "语音输入"),
        SettingsSearchEntry("悬浮语音小键盘", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "游戏 语音小键盘 悬浮语音 单钮球 语音球 语音条 悬浮球 四向滑动 防误触锁定 松手自动发送 轮廓 隐身 半透明", section = "悬浮语音小键盘"),
        SettingsSearchEntry("按住说话松手自动发送", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "按住说话 松手 自动发送 语音发送 游戏 语音小键盘", section = "悬浮语音小键盘"),
        SettingsSearchEntry("长按录音时上下滑发送 / 取消", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "长按 录音 上滑发送 下滑取消 上下滑 悬浮语音 语音小键盘 单钮球 语音条", section = "悬浮语音小键盘"),
        SettingsSearchEntry("反转上下滑发送 / 取消方向", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "反转 上滑 下滑 发送 取消 方向 悬浮语音 语音小键盘", section = "悬浮语音小键盘"),
        SettingsSearchEntry("语音悬浮窗自定义皮肤", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "语音悬浮窗 悬浮语音条 单钮语音球 独立皮肤 贴图 配色 圆角 自定义皮肤", section = "悬浮语音小键盘"),
        SettingsSearchEntry("换行 / 发送键自定义", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "语音条 换行 发送键 回车 空格 自定义输入 点按 上滑 下滑 撤回 清空", anchor = "换行发送键自定义", section = "悬浮语音小键盘"),
        SettingsSearchEntry("单钮球不显示轮廓", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "单钮球 语音球 轮廓 外框 描边 隐藏轮廓 透明", section = "悬浮语音小键盘"),
        SettingsSearchEntry("闲置自动半透明", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "闲置 自动半透明 淡化 隐身 透明度 单钮球 语音球 遮挡 游戏", section = "悬浮语音小键盘"),
        SettingsSearchEntry("单钮球四向滑动", "$speech › 悬浮语音键盘", SettingsRoutes.SpeechToText, "单钮球 语音球 四向滑动 左滑 右滑 上滑 下滑 防误触锁定 滑动删除 自定义", section = "悬浮语音小键盘"),
        SettingsSearchEntry("保存语音调优录音", speech, SettingsRoutes.SpeechToText, "录音 保存 调优 回放 分析", section = "本地识别"),
        SettingsSearchEntry("X-ASR", speech, SettingsRoutes.SpeechToText, "X-ASR XASR 中文 定稿 整句 准确 错字 模型 下载 语音", anchor = "整句定稿", section = "中文语音"),
        SettingsSearchEntry("整句定稿", speech, SettingsRoutes.SpeechToText, "整句 定稿 校正 二次校正 不校正 说完后 断句 分段 准确 SenseVoice X-ASR 说完", section = "中文语音"),
        SettingsSearchEntry("语音模型", speech, SettingsRoutes.SpeechToText, "语音模型 说话时 主模型 边说边出字 Paraformer SenseVoice FireRedASR2 方言 四川话 粤语 上海话 河南话 Zipformer 日语 韩语 英文 二次校正 SenseVoice 校正 换模型 本地识别 本地 离线 无需网络", anchor = null, section = "中文语音"),
        SettingsSearchEntry("自动加标点", speech, SettingsRoutes.SpeechToText, "标点 逗号 句号 问号 感叹号 顿号 分号 自动标点 去掉标点 不加标点 部分标点 只要逗号 不要句号 末尾标点 句末标点 最后不带标点 空格 在线接口 语音", section = "语音标点"),
        SettingsSearchEntry("停顿处加空格", speech, SettingsRoutes.SpeechToText, "空格 不加空格 去掉空格 没有空格 不要空格 停顿 断句 中文空格 语音", section = "语音标点"),
        SettingsSearchEntry("数字转阿拉伯数字", speech, SettingsRoutes.SpeechToText, "数字 阿拉伯数字 中文数字 大写数字 小写数字 ITN 金额 年份 电话 百分比 小数 时间 语音", section = "数字"),
        SettingsSearchEntry("语音纠错", speech, SettingsRoutes.SpeechToText, "纠错 错词 正词 替换 同音字 识别错 认错 改词 映射 纠错词库 语音", section = "纠错"),
        // 字幕是插件（11-05）：设置在字幕插件那一页；没装时搜索结果换成去插件市场（[withCaptionPluginState]）。
        SettingsSearchEntry("字幕", captionPage, CAPTION_PLUGIN_TARGET, "字幕 听障 老人 对话 实时字幕 插件"),
        SettingsSearchEntry("桌面显示“字幕”图标", captionPage, CAPTION_PLUGIN_TARGET, "字幕 桌面图标 快捷方式"),
        SettingsSearchEntry("后台浮窗", captionPage, CAPTION_PLUGIN_TARGET, "字幕 浮窗 后台 悬浮 其他应用"),
        SettingsSearchEntry("自动保存字幕", captionPage, CAPTION_PLUGIN_TARGET, "字幕 保存 文件 记录 下载"),
        SettingsSearchEntry("字幕只保留 3 天", captionPage, CAPTION_PLUGIN_TARGET, "字幕 记录 删除 三天 保留"),
        SettingsSearchEntry("有人叫我名字时振动", captionPage, CAPTION_PLUGIN_TARGET, "字幕 名字 振动 提醒 叫我"),
        SettingsSearchEntry("在线语音", speech, SettingsRoutes.SpeechToText, "在线 插件 api 密钥 接口 联网 openai whisper 在线语音接口", section = "在线语音"),
        SettingsSearchEntry("口语顺滑（去口水词）", speech, SettingsRoutes.SpeechToText, "口语 顺滑 口水词 语气词 语音 在线语音", section = "在线语音"),
        SettingsSearchEntry("在线语音使用个人热词", speech, SettingsRoutes.SpeechToText, "热词 个人热词 专有名词 专名 在线语音 兼容 转录 语音", section = "在线语音"),
        SettingsSearchEntry("结合已输入内容优化识别", speech, SettingsRoutes.SpeechToText, "上下文 已输入 优化识别 在线语音 语音", section = "在线语音"),
        // 输入 › 主键盘按键区 › 布局 › 手写
        SettingsSearchEntry("已安装的手写模型", handwriting, keysHandwriting, "手写模型 公式 个人手写 下载 切换 删除"),
        SettingsSearchEntry("手写停顿识别", handwriting, keysHandwriting, "手写 停顿 识别 延迟 时长 秒"),
        SettingsSearchEntry("手写边写边识别", handwriting, keysHandwriting, "手写 边写边识别 提前 延迟 慢 等待 快"),
        SettingsSearchEntry("手写公式两边的标记", handwriting, keysHandwriting, "公式 latex 美元 数学"),
        // 系统 › 剪贴板 › 剪贴板同步（同步插件的页面）
        page("剪贴板同步", clipboard, SettingsRoutes.ClipboardSync, "剪贴板 同步 电脑 Windows 互联 插件 WebDAV 拉取间隔"),
        SettingsSearchEntry("连接状态", clipboardSync, SettingsRoutes.ClipboardSync, "局域网同步 扫码添加 本机二维码 扫码连接电脑 连接电脑 Windows 配对 连接码 二维码 互联"),
        SettingsSearchEntry("本机设备名称", clipboardSync, SettingsRoutes.ClipboardSync, "设备名 自定义名称 改名 手机名 平板名 局域网"),
        SettingsSearchEntry("同步剪贴板", clipboardSync, SettingsRoutes.ClipboardSync, "同步 剪贴板 电脑 Windows 我的设备", section = "连接状态"),
        SettingsSearchEntry("让其他手机或平板连接本机", clipboardSync, SettingsRoutes.ClipboardSync, "手机 平板 互相同步 二维码 本机二维码 允许其他设备连接 允许其他手机/平板连接本机"),
        SettingsSearchEntry("通过网盘同步", clipboardSync, SettingsRoutes.ClipboardSync, "跨网络 网盘 WebDAV 坚果云 云同步 不在同一网络 流量 同步码", section = "跨网络同步"),
        // 系统 › 剪贴板与常用语
        SettingsSearchEntry("新短信验证码自动复制", clipboard, SettingsRoutes.ClipboardPanel, "验证码 短信 自动复制 code"),
        SettingsSearchEntry("验证码发到其他设备", clipboard, SettingsRoutes.ClipboardPanel, "验证码 短信 电脑 平板 同步 发送 code"),
        SettingsSearchEntry("记录密码等敏感内容", clipboard, SettingsRoutes.ClipboardPanel, "密码 敏感 银行卡 密码管理器 剪贴板 password"),
        SettingsSearchEntry("退格不删建议条", clipboard, SettingsRoutes.ClipboardPanel, "退格 删除 清空 建议条 候选栏 粘贴建议 验证码 常驻 剪贴板"),
        SettingsSearchEntry("上屏后自动关闭剪贴板", clipboard, SettingsRoutes.ClipboardPanel, "剪贴板 关闭 粘贴 连续贴"),
        SettingsSearchEntry("粘贴后移到最前", clipboard, SettingsRoutes.ClipboardPanel, "剪贴板 粘贴 置顶 移到最前 排序 最前面 排位"),
        SettingsSearchEntry("候选栏显示刚复制的内容", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 候选栏 最新复制 刚复制 最近复制 自动显示 弹出 不显示 隐私 关掉"),
        SettingsSearchEntry("候选栏拆分链接与号码", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 候选栏 胶囊 拆分 链接 网址 号码 手机号 单号 B站 BV 双胶囊"),
        SettingsSearchEntry("候选栏显示常用语替换胶囊", clipboard, SettingsRoutes.ClipboardPanel,
            "常用语 标题 触发编码 编码 替换 胶囊 候选栏 上屏 联想 关闭 关掉"),
        SettingsSearchEntry("卡片显示行数", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 卡片 行数 几行 显示 记录 折叠 最多显示 剪贴板卡片最多显示 卡片最多显示"),
        SettingsSearchEntry("卡片文字大小", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 字号 字体大小 字太小 看不清 老人 放大 文字大小"),
        SettingsSearchEntry("图片高度", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 图片 高度 太矮 比例 长图 截图 卡片"),
        SettingsSearchEntry("显示几张图片", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 图片 张数 几张 太多 全是图片 占地方 最近 照片 截图"),
        SettingsSearchEntry("标签显示与顺序", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 常用语 标签 分类 隐藏 显示 排序 顺序 全部 文本 链接 地址 电话 邮箱 图片"),
        SettingsSearchEntry("最近截图", clipboard, SettingsRoutes.ClipboardPanel, "剪贴板 截图 截屏 相册 图片 照片"),
        SettingsSearchEntry("也显示相册照片", clipboard, SettingsRoutes.ClipboardPanel, "剪贴板 相册 照片 最近 图片 不只截图"),
        SettingsSearchEntry("剪贴板数量上限", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 条数 数量 最多 上限 保存 历史记录 不限 存文档", anchor = "数量上限", section = "历史记录"),
        SettingsSearchEntry("剪贴板图片占用上限", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 图片 截图 空间 大小 占用 缓存 MB 上限", anchor = "图片占用上限", section = "历史记录"),
        SettingsSearchEntry("剪贴板保留时间", clipboard, SettingsRoutes.ClipboardPanel,
            "剪贴板 定期清理 自动清理 自动删除 过期 天数 保留 历史记录", anchor = "保留时间", section = "历史记录"),
        SettingsSearchEntry("导出剪贴板与常用语", clipboard, SettingsRoutes.ClipboardPanel, "导出 剪贴板 常用语 记录 固定内容 备份 导出剪贴板"),
        SettingsSearchEntry("导入剪贴板与常用语", clipboard, SettingsRoutes.ClipboardPanel, "导入 剪贴板 常用语 记录 固定内容 恢复 换机 导入剪贴板"),
        page("方案市场", "$system › 扩展 › 方案", "${SettingsRoutes.Market}?tab=0", "方案商店 下载 方案 双拼 五笔 仓颉 注音 扩展", anchor = "扩展"),
        page("模型市场", "$system › 扩展 › 模型", "${SettingsRoutes.Market}?tab=1", "模型商店 语音模型 手写模型 候选增强 本地导入 下载线路 扩展", anchor = "扩展"),
        SettingsSearchEntry("下载设置与本地导入", "$system › 扩展 › 模型", "${SettingsRoutes.Market}?tab=1", "模型 本地导入 选择文件 选择文件夹 下载线路 大陆 海外 镜像 自动更新", anchor = "下载设置与本地导入"),
        SettingsSearchEntry("下载线路", "$system › 扩展 › 模型", SettingsRoutes.ModelLocal, "线路 镜像 国内 中国大陆 海外 下载慢 失败 模型"),
        page("插件市场", "$system › 扩展 › 插件", SettingsRoutes.MarketPlugins, "插件商店 下载 安装 API AI 翻译 帮写 回复 改写 润色 在线语音 本地插件安装 xipk", anchor = "扩展"),
        page("已安装的插件", "$system › 扩展 › 插件", SettingsRoutes.MarketPlugins, "插件 已安装 插件管理 文件导入 xipk 本地插件安装", anchor = "扩展"),
        page("插件", "$system › 扩展", SettingsRoutes.MarketPlugins, "插件 已安装 插件管理 本地插件安装", anchor = null),
        page("已安装的模型", "$system › 扩展 › 模型", "${SettingsRoutes.Market}?tab=1", "模型 识字 拍照识字 OCR 表格 拍照识别模型 语音 手写 本地 下载 模型管理", anchor = "扩展"),
        SettingsSearchEntry("自动更新模型", "$system › 扩展 › 模型", SettingsRoutes.ModelLocal,
            "模型 自动更新 新版本 升级 更新 Wi-Fi 手写 九键 词组模型 语音", section = "自动更新"),
        // 系统 › 备份与配置包
        SettingsSearchEntry("皮肤与布局配置包", backup, SettingsRoutes.Backup, "皮肤包 布局包 分享 局部导入 导出皮肤 导入皮肤 配置包 悬浮语音皮肤", anchor = "皮肤与布局配置包（分享与局部导入）"),
        SettingsSearchEntry("包含皮肤、字体与按键音效", backup, SettingsRoutes.Backup, "备份 皮肤 背景图 贴纸 字体 按键音 音效"),
        SettingsSearchEntry("包含分类词库", backup, SettingsRoutes.Backup, "备份 分类词库 细胞词库"),
        SettingsSearchEntry("包含个人词库与学习数据", backup, SettingsRoutes.Backup, "个人词库 学习数据 自造词 调频 隐私"),
        SettingsSearchEntry("包含剪贴板历史", backup, SettingsRoutes.Backup, "备份 剪贴板 常用语 历史记录"),
        SettingsSearchEntry("导出备份", backup, SettingsRoutes.Backup, "导出 备份 zip 换机", anchor = "操作"),
        SettingsSearchEntry("从备份恢复", backup, SettingsRoutes.Backup, "恢复 导入 还原 备份文件", anchor = "操作"),
        SettingsSearchEntry("WebDAV 云端备份", backup, SettingsRoutes.Backup, "WebDAV 坚果云 网盘 云端 云备份 上传"),
        SettingsSearchEntry("定时自动备份", "$backup › WebDAV 同步与备份", SettingsRoutes.WebDav, "WebDAV 定时备份 自动备份 每天 每3天 每周 计划任务 云端自动备份 保留份数"),
        SettingsSearchEntry("仅在 Wi-Fi 下自动备份", "$backup › WebDAV 同步与备份", SettingsRoutes.WebDav, "WebDAV Wi-Fi 自动备份 移动网络 流量 定时备份", section = "定时自动备份"),
        // 系统 › 通用与系统
        SettingsSearchEntry("界面语言", other, SettingsRoutes.Other, "语言 显示语言 English 繁体 简体 Language", section = "通用与系统"),
        SettingsSearchEntry("防止被系统清理", other, SettingsRoutes.Other, "后台 保活 自启动 省电 杀后台 清理 电池优化", section = "后台"),
        // 系统 › 关于 CJ输入法
        SettingsSearchEntry("加入交流 QQ 群", about, SettingsRoutes.About, "qq 群 交流群 反馈群 社区 1136420751 加群"),
        SettingsSearchEntry("赞助支持", about, SettingsRoutes.About, "捐赠 捐助 打赏 赞助 咖啡 微信 支付宝 收款码 支持作者"),
        SettingsSearchEntry("检查更新", about, SettingsRoutes.About, "更新 升级 新版本 最新版本 下载 安装 版本号"),
        SettingsSearchEntry("自动检查更新", about, SettingsRoutes.About, "自动 更新 升级 新版本 提醒"),
        page("功能亮点", about, SettingsRoutes.FeatureHighlights, "亮点 特色 卖点 新手引导 快速上手 悬浮语音 手势 留白 物理键盘 蓝牙键盘 外接键盘 介绍"),
        page("更新内容", about, SettingsRoutes.ReleaseNotes, "更新内容 更新日志 更新说明 发布说明 新功能 改了什么 公告 changelog"),
        page("隐私策略", about, SettingsRoutes.Privacy, "隐私 数据 联网 收集"),
        page("开源许可证", about, SettingsRoutes.Licenses, "许可 开源 license 第三方"),
        page("日志查看器", other, SettingsRoutes.LogViewer, "日志 log 崩溃 错误"),
        page("存储空间", system, SettingsRoutes.StorageSpace, "存储 空间 占用 清理 缓存 容量 内存 运行内存 RAM 释放 安装包 体积"),
        page("打字统计", other, SettingsRoutes.TypingStats, "统计 字数 打字速度 码长 纠错 按错 首选率 称号 输入统计"),
        page("打字月报", "$other › 打字统计", SettingsRoutes.TypingMonthlyReport, "月报 月度报告 总结 打字回顾 统计 分享长图"),
        SettingsSearchEntry("记录打字统计", "$other › 打字统计", SettingsRoutes.TypingStats, "打字统计 开关 停止计数 统计"),
    ).filter {
        // Developer-only tools (speech tuning recordings) are hidden in public, elder and friend packages.
        it.title != "保存语音调优录音" || com.kingzcheung.xime.BuildConfig.DEV_TOOLS || com.kingzcheung.xime.BuildConfig.DEBUG
    }.filter {
        // The elder package and F-Droid installs have no update entry (AppUpdater.supported).
        com.kingzcheung.xime.update.AppUpdater.supported || it.title !in setOf("检查更新", "自动检查更新")
    }.filter {
        SponsorSupportPreferences.ENABLED || it.title != "赞助支持"
    }
}

/**
 * 同一个意思的不同说法，以及语音输入常写错的同音词（拳角＝全角、扶窗＝浮窗）：查询里出现其中一个，
 * 也按组里其他说法去找。只放意思真的相同或几乎相同的词，免得什么都搜得到。
 */
private val SearchSynonyms: List<List<String>> = listOf(
    listOf("振动", "震动", "震感", "触感", "触觉"),
    listOf("按键音", "按键声", "键盘音", "键盘声", "打字声", "打字音"),
    listOf("声音", "音效"),
    listOf("字号", "字体大小", "文字大小", "字大小"),
    listOf("主题", "皮肤"),
    listOf("配色", "颜色"),
    listOf("深色", "暗色", "夜间", "暗黑", "黑暗"),
    listOf("浅色", "亮色", "日间"),
    listOf("玻璃", "毛玻璃", "磨砂"),
    listOf("透明", "半透明"),
    listOf("剪贴板", "剪切板", "粘贴板", "剪帖板"),
    listOf("候选", "备选", "选词"),
    listOf("九键", "9键", "t9"),
    listOf("26键", "全键盘", "qwerty"),
    listOf("14键", "十四键"),
    listOf("全角", "拳角", "全脚"),
    listOf("半角", "板角", "半脚"),
    listOf("浮窗", "浮创", "扶窗", "悬浮窗", "浮条"),
    listOf("语音", "说话", "麦克风", "话筒"),
    listOf("光标", "游标"),
    listOf("长按", "按住"),
    listOf("拂动", "滑动", "划动"),
    listOf("词库", "词典", "字典"),
    listOf("学习", "记忆", "调频"),
    listOf("省电", "耗电", "电量", "续航"),
    listOf("卡顿", "掉帧", "不流畅", "性能"),
    listOf("电脑", "windows", "pc"),
    listOf("物理键盘", "实体键盘", "外接键盘", "蓝牙键盘", "硬键盘"),
    listOf("恢复", "还原"),
    listOf("图标", "icon"),
    listOf("分词", "隔音符", "分隔符", "撇号"),
    listOf("滑行", "划词", "swype", "glide"),
    listOf("模糊音", "模糊拼音", "近音"),
    // B站评论里的说法（11-01）：「双排」是双拼的口误。
    listOf("双拼", "双排"),
    listOf("角标", "小字", "上下角标"),
    listOf("繁体", "正体"),
    listOf("生僻字", "罕用字", "冷僻字"),
    listOf("联想", "预测"),
    listOf("插件", "扩展", "plugin"),
    listOf("商店", "市场", "store"),
    listOf("表情", "emoji", "颜文字"),
    // 语音输入常见的同音错字
    listOf("按键", "案件"),
    listOf("注音", "初音"),
    listOf("隐藏", "不显示", "去掉"),
    listOf("符号键", "!@#"),
    listOf("数字键", "123"),
).map { group -> group.map(::normalizeSearchText) }

/**
 * 繁体字转简体，只收设置页文字里用到的字（由设置页源码的汉字逐字转繁体后生成）：
 * 开了「繁体输出」或习惯繁体的用户搜“繁體”“鍵盤”也能找到简体写的设置。
 */
private const val SEARCH_TRADITIONAL = "萬與東兩個臨為義習書產僅從倉價優會傳體側儲兒兌關內冊寫沖決況凈準減湊幾擊劃則剛創刪別務動勢區協單歷壓雙發變疊臺號嗎聽啟響圍國圖圓場壞塊聲處備復夠頭夾學實審寬對尋導將爾層屬帶幀幫廣庫應廢開棄張彈強歸當錄徑憶態總懸懶戶執擴掃擾搶護報擬撥擇掛擋擠換據攜數斷無舊時顯暫機權條來構標棧欄樣檔檢橫氣漢沒潔淺測瀏濃漸灣潰滾滿濾燈靈點熱爺狀獨環現電畫暢監蓋盤著碼礎確礙離種積稱窩豎筆簽簡類粵緊糾紅約級純縱紙紋線練組細終經綁結給絡統繼緒續維綠緩編緣縫縮網翹聯膚腦腳節蘋薦獲藍虛雖補裝見觀規視覽覺觸計認讓訓議記許設訪證識訴詞譯試話詢該詳語誤說請諾讀誰調謹負責敗賬質貼費資賴車軌轉輪軟軸輕載較輔輯輸邊達遷過運還這進遠連遲跡適選遞鄰釋針鐘鑰鈕鋪鏈銷鎖錯鍵鏤長門閉問閑間際陸險隨隱霧靜韓韻頁頂項順須頓預領頻題顏風飾饋馬驅駐驗鶴麥齊後裡裏麼於隻製鬆範髮乾幹遊檯颱衝週佈鍾誌瞭"
private const val SEARCH_SIMPLIFIED = "万与东两个临为义习书产仅从仓价优会传体侧储儿兑关内册写冲决况净准减凑几击划则刚创删别务动势区协单历压双发变叠台号吗听启响围国图圆场坏块声处备复够头夹学实审宽对寻导将尔层属带帧帮广库应废开弃张弹强归当录径忆态总悬懒户执扩扫扰抢护报拟拨择挂挡挤换据携数断无旧时显暂机权条来构标栈栏样档检横气汉没洁浅测浏浓渐湾溃滚满滤灯灵点热爷状独环现电画畅监盖盘着码础确碍离种积称窝竖笔签简类粤紧纠红约级纯纵纸纹线练组细终经绑结给络统继绪续维绿缓编缘缝缩网翘联肤脑脚节苹荐获蓝虚虽补装见观规视览觉触计认让训议记许设访证识诉词译试话询该详语误说请诺读谁调谨负责败账质贴费资赖车轨转轮软轴轻载较辅辑输边达迁过运还这进远连迟迹适选递邻释针钟钥钮铺链销锁错键镂长门闭问闲间际陆险随隐雾静韩韵页顶项顺须顿预领频题颜风饰馈马驱驻验鹤麦齐后里里么于只制松范发干干游台台冲周布钟志了"

/** 小写、全角转半角、繁体转简体，去掉空格和标点：查询和索引都先这样处理。 */
internal fun normalizeSearchText(s: String): String = buildString {
    for (raw in s.lowercase()) {
        val t = SEARCH_TRADITIONAL.indexOf(raw)
        val c = if (t >= 0) SEARCH_SIMPLIFIED[t] else if (raw in '！'..'～') (raw.code - 0xFEE0).toChar() else raw
        if (c.isWhitespace() || c in "，。、·›：:；;（）()「」“”\"'+-_/．.,") continue
        append(c)
    }
}

/** 一个查询词连同同义说法：词里含组里某个说法，就把它换成同组其他说法各算一个变体（第一个是原词）。 */
private fun searchVariants(term: String): List<String> {
    val out = linkedSetOf(term)
    for (group in SearchSynonyms) for (word in group) {
        if (word.isEmpty() || word !in term) continue
        for (alt in group) if (alt != word) out += term.replace(word, alt)
    }
    return out.toList()
}

private const val FUZZY_MIN_COVERAGE = 0.6

/**
 * 一个查询词对一条索引的得分，0 表示不匹配：标题里有 > 说法里有 > 路径里有；同义说法打九折。
 * 都没有时按相邻两字逐段找，覆盖六成以上算弱匹配（“按键声音大小”能找到“音量大小”，“候选字号”找到“候选字大小”）。
 */
private fun termScore(term: String, title: String, keywords: String, path: String): Int {
    val variants = searchVariants(term)
    var best = 0
    variants.forEachIndexed { i, v ->
        val s = when {
            title == v -> 130
            title.startsWith(v) -> 115
            v in title -> 100
            v in keywords -> 60
            v in path -> 40
            else -> 0
        }
        best = maxOf(best, if (i == 0) s else s * 9 / 10)
    }
    if (best > 0) return best
    val all = "$title\u0000$keywords\u0000$path"
    var coverage = 0.0
    for (v in variants) {
        if (v.length < 3) continue
        val pieces = v.windowed(2)
        val hit = pieces.count { it in all }
        if (hit >= 2) coverage = maxOf(coverage, hit.toDouble() / pieces.size)
    }
    return if (coverage >= FUZZY_MIN_COVERAGE) (30 * coverage).toInt() else 0
}

/** 英文界面时按英文标题、路径的得分：只认整段包含，不做逐字模糊（英文两字母一段太容易乱配）。 */
private fun englishTermScore(term: String, title: String, path: String): Int = when {
    title == term -> 130
    title.startsWith(term) -> 115
    term in title -> 100
    term in path -> 40
    else -> 0
}

/**
 * 按空格分词，每个词都要匹配上；得分高的在前，同分保持索引顺序（整页在前，页内按页面顺序）。
 * [english] 不为 null（英文界面）时英文标题、路径也算，界面上看到的英文名能搜到；中文照样能搜。
 */
internal fun searchSettings(
    query: String,
    index: List<SettingsSearchEntry> = SettingsSearchIndex,
    english: com.kingzcheung.xime.ui.i18n.UiTranslations? = null,
): List<SettingsSearchEntry> {
    val terms = query.trim().split(Regex("\\s+")).map(::normalizeSearchText).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return emptyList()
    return index.mapNotNull { entry ->
        val title = normalizeSearchText(entry.title)
        val keywords = normalizeSearchText(entry.keywords)
        val path = normalizeSearchText(entry.path)
        val enTitle = english?.let { normalizeSearchText(it.translate(entry.title)) }
        val enPath = english?.let { normalizeSearchText(it.translate(entry.path)) }
        var total = 0
        for (term in terms) {
            var s = termScore(term, title, keywords, path)
            if (enTitle != null && enPath != null) s = maxOf(s, englishTermScore(term, enTitle, enPath))
            if (s == 0) return@mapNotNull null
            total += s
        }
        entry to total
    }.sortedByDescending { it.second }.map { it.first }
}

/**
 * 输入框里没上屏的部分（composing）。输入法「编码显示在输入框」时，没选字的拼音（如 wu'hen）就在这里，
 * 拿它去搜会在选字前先闪一句「没有找到「wu'hen」相关的设置」。
 */
internal fun committedSearchText(text: String, composition: TextRange?): String {
    if (composition == null || composition.collapsed) return text
    val start = composition.min.coerceIn(0, text.length)
    val end = composition.max.coerceIn(start, text.length)
    return text.removeRange(start, end)
}

/**
 * 实际拿去搜的词：整段文字能搜到就用整段（别的输入法边拼英文单词边搜照旧），
 * 搜不到而且有没上屏的部分，就只用已上屏的字，不为拼音报「没有找到」。
 */
internal fun searchTextFor(
    text: String,
    composition: TextRange?,
    english: com.kingzcheung.xime.ui.i18n.UiTranslations? = null,
): String {
    val committed = committedSearchText(text, composition)
    if (composition != null && !composition.collapsed) return committed
    return text
}

@Composable
internal fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var field by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val english = com.kingzcheung.xime.ui.i18n.LocalUiTranslations.current
    // 外面改了搜索词（点清除、返回时恢复）才同步回输入框；拼音还在拼时 query 不变，不打断输入法。
    LaunchedEffect(query) {
        if (searchTextFor(field.text, field.composition, english) != query) field = TextFieldValue(query, TextRange(query.length))
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
            BasicTextField(value = field, onValueChange = {
                    field = it
                    val next = searchTextFor(it.text, it.composition, english)
                    if (next != query) onQueryChange(next)
                }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().testTag("settings-search"))
            if (field.text.isEmpty()) Text(
                "搜索设置，如“拂动”“字号”",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (field.text.isNotEmpty()) IconButton(onClick = { field = TextFieldValue(""); onQueryChange("") }) { Icon(Icons.Default.Close, "清除搜索") }
        else Spacer(Modifier.width(12.dp))
    }
}

@Composable
internal fun SettingsSearchResults(query: String, onOpen: (SettingsSearchEntry) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val english = com.kingzcheung.xime.ui.i18n.LocalUiTranslations.current
    val activeSchemaId = com.kingzcheung.xime.settings.SettingsPreferences.getCurrentSchema(context)
    val results = filterByActiveSchema(
        withCaptionPluginState(searchSettings(query, english = english), com.kingzcheung.xime.ui.caption.CaptionPlugin.isActive(context)),
        activeSchemaId,
    )
    if (results.isEmpty()) {
        Text("没有找到「$query」相关的设置", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        return
    }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val view = androidx.compose.ui.platform.LocalView.current
    SettingsSection(title = "搜索结果", content = {
        results.take(30).forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Column(Modifier.fillMaxWidth().clickable {
                // 必须先收起软键盘再清焦点：先 clearFocus 会提前断开文本输入会话，导致 keyboardController.hide() 失效、
                // 键盘拖到切页动画结束才开始收起，进而与目标页滚动定位竞态并把列表弹回顶部。
                keyboardController?.hide()
                context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    ?.hideSoftInputFromWindow(view.windowToken, 0)
                focusManager.clearFocus(force = true)
                SettingsSearchFocus.open(entry)
                onOpen(entry)
            }.testTag("settings-search-result:${entry.title}")
                .padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(entry.title, style = MaterialTheme.typography.bodyLarge)
                Text(entry.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    })
}

private fun nowMs() = System.nanoTime() / 1_000_000

/** 页面切换动画（[SettingsPageMotion] 300 ms）结束后再滚动、高亮，用户看得到是哪一项。 */
private const val SEARCH_SETTLE_MS = 360L

/** 超过这个时间还没找到就放弃，免得以后进别的页面时突然亮起来。 */
private const val SEARCH_EXPIRE_MS = 8_000L

/**
 * 点开搜索结果后要定位的那一项。目标页上标了 [settingsSearchAnchor] 的项出现时，
 * 按请求里的先后（先具体那一行，再它所在的组）选一个滚到可见处并渐变高亮一次，然后清掉请求。
 */
internal object SettingsSearchFocus {
    internal class Request(val keys: List<String>, val at: Long, val entryTitle: String = keys.firstOrNull().orEmpty()) {
        var hasAutoScroller by mutableStateOf(false)
        var autoScrollDone by mutableStateOf(false)
        var autoScrollAligned by mutableStateOf(false)
    }

    var request by mutableStateOf<Request?>(null)
        private set

    /** 目标项因未展开或前置开关未开而回退定位时的轻提示（时间戳 + 文案）。 */
    var fallbackHint by mutableStateOf<Pair<Long, String>?>(null)
        private set

    private val shown = mutableMapOf<String, Int>()
    private val placed = mutableMapOf<String, androidx.compose.ui.layout.LayoutCoordinates>()

    fun open(entry: SettingsSearchEntry) {
        val keys = listOfNotNull(entry.anchor, entry.section).distinct()
        fallbackHint = null
        request = if (keys.isEmpty()) null else Request(keys, nowMs(), entry.title)
    }

    fun showFallbackHint(message: String) {
        fallbackHint = nowMs() to message
    }

    fun clearFallbackHint() {
        fallbackHint = null
    }

    fun cancelIfLive(r: Request) {
        if (request === r) request = null
    }

    internal fun register(key: String) { shown[key] = (shown[key] ?: 0) + 1 }

    internal fun unregister(key: String) {
        val n = (shown[key] ?: 0) - 1
        if (n > 0) shown[key] = n else shown.remove(key)
    }

    internal fun updatePlaced(key: String, coords: androidx.compose.ui.layout.LayoutCoordinates) {
        if (coords.isAttached && coords.size.height > 0) placed[key] = coords
        else if (placed[key] === coords) placed.remove(key)
    }

    internal fun clearPlaced(key: String, coords: androidx.compose.ui.layout.LayoutCoordinates? = null) {
        if (coords == null || placed[key] === coords) placed.remove(key)
    }

    /** 已完成布局放置的坐标（排除 LazyColumn 预取期间仅组合未放置的节点）。 */
    internal fun placedCoords(key: String): androidx.compose.ui.layout.LayoutCoordinates? =
        placed[key]?.takeIf { it.isAttached && it.size.height > 0 }

    /** 锚点已真正完成布局放置（排除 LazyColumn 预取期间仅组合未放置的节点）。 */
    internal fun isPlaced(key: String): Boolean = placedCoords(key) != null

    internal fun isLive(r: Request) = request === r && nowMs() - r.at < SEARCH_EXPIRE_MS

    /** 请求里有一项已经出现在页面上。 */
    internal fun anyShown(r: Request) = r.keys.any { it in shown }

    /** [key] 是不是该亮的那一项：排在它前面的项已在页面上就让给那一项。认领后清掉请求，只亮一次。 */
    internal fun claim(key: String, r: Request): Boolean {
        if (!isLive(r)) return false
        val rank = r.keys.indexOf(key)
        if (rank < 0 || r.keys.take(rank).any { isPlaced(it) || it in shown }) return false
        request = null
        if (rank > 0 && r.entryTitle.isNotEmpty() && r.entryTitle != key) {
            showFallbackHint("「${r.entryTitle}」需先开启或展开「$key」")
        }
        return true
    }
}

/** 设置首页本身不作为定位目标：它和子页面有同名项，切页动画期间首页还在，不能抢先亮。 */
internal val LocalSettingsSearchAnchors = staticCompositionLocalOf { true }

/**
 * 标出设置搜索能定位到的一项，[key] 与索引里的 anchor / section 相同（通常就是这一行的标题）。
 * 被搜索点中时滚到可见处（上下留出空隙，不贴边），再用主题色渐变亮起、停一下、慢慢褪去。
 * 高亮叠在内容上面，有自己底色的卡片也看得见；[bleed] 让内边距里的项把高亮铺到卡片两边。
 */
internal fun Modifier.settingsSearchAnchor(key: String, bleed: Dp = 0.dp, bleedVertical: Dp = 0.dp): Modifier = composed {
    if (!LocalSettingsSearchAnchors.current) return@composed Modifier
    val requester = remember { BringIntoViewRequester() }
    val glow = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var size by remember { mutableStateOf(IntSize.Zero) }
    var anchorCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val density = LocalDensity.current
    DisposableEffect(key) {
        SettingsSearchFocus.register(key)
        onDispose {
            SettingsSearchFocus.clearPlaced(key, anchorCoords)
            SettingsSearchFocus.unregister(key)
        }
    }
    val request = SettingsSearchFocus.request
    val imeBottomNow by androidx.compose.runtime.rememberUpdatedState(
        androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
    )
    LaunchedEffect(request, key) {
        val r = request ?: return@LaunchedEffect
        val rank = r.keys.indexOf(key)
        if (rank < 0) return@LaunchedEffect
        val wait = r.at + SEARCH_SETTLE_MS - nowMs()
        if (wait > 0) delay(wait)
        // 等搜索框收起键盘的 IME 动画完全结束（最多等到 r.at + 950ms），避免 imePadding 收缩期间触发定位造成回弹。
        val imeDeadline = r.at + 950L
        var stableZero = 0
        while (SettingsSearchFocus.isLive(r) && nowMs() < imeDeadline) {
            if (imeBottomNow == 0) {
                if (++stableZero >= 2) break
            } else {
                stableZero = 0
            }
            withFrameNanos { }
        }
        // 等 SettingsSearchAutoScroll 结束本次滚动循环后再执行 bringIntoView，避免两个滚动协程在 LazyListState 上互相取消。
        if (r.hasAutoScroller && !r.autoScrollDone) {
            val scanDeadline = nowMs() + 1200L
            while (SettingsSearchFocus.isLive(r) && !r.autoScrollDone && nowMs() < scanDeadline) {
                withFrameNanos { }
            }
        }
        if (rank > 0) {
            repeat(2) { withFrameNanos { } }
        } else if (anchorCoords?.let { it.isAttached && size.height > 0 } != true) {
            // 精确锚点等待完成布局放置与尺寸测量后再触发滚入视口；
            // LazyColumn 预取（prefetch）只会组合/测量而不放置，未放置节点调 bringIntoView 会把列表滚回顶部。
            repeat(8) {
                withFrameNanos { }
                val c = anchorCoords
                if (c != null && c.isAttached && size.height > 0) return@repeat
            }
        }
        val placedNow = anchorCoords?.let { it.isAttached && it.size.height > 0 } == true
        if (!placedNow) return@LaunchedEffect
        if (!SettingsSearchFocus.claim(key, r)) return@LaunchedEffect
        // 认领后请求清空会让本 effect 重启，动画放到不随它取消的作用域里。
        val alreadyAligned = r.autoScrollAligned
        scope.launch {
            if (!alreadyAligned) {
                val c = anchorCoords
                if (c != null && c.isAttached && size.height > 0) {
                    val margin = with(density) { 56.dp.toPx() }
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    requester.bringIntoView(Rect(0f, -margin, w, h + margin))
                }
            }
            glow.animateTo(1f, tween(220))
            delay(650)
            glow.animateTo(0f, tween(1400, easing = LinearOutSlowInEasing))
        }
    }
    val color = MaterialTheme.colorScheme.primary
    Modifier
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { coords ->
            anchorCoords = coords
            SettingsSearchFocus.updatePlaced(key, coords)
        }
        .onSizeChanged { size = it }
        .drawWithContent {
            drawContent()
            val a = glow.value
            if (a > 0f) {
                val bx = bleed.toPx()
                val by = bleedVertical.toPx()
                drawRoundRect(color.copy(alpha = 0.2f * a), topLeft = Offset(-bx, -by),
                    size = Size(this.size.width + 2 * bx, this.size.height + 2 * by),
                    cornerRadius = CornerRadius(12.dp.toPx()))
            }
        }
        .testTag("settings-search-anchor:$key")
}

/**
 * 顶部标题栏或固定标签页标题的搜索定位高亮：点开整页大选项时在标题上亮起同一套定位动画，
 * 不触发列表滚动或 bringIntoView。
 */
internal fun Modifier.settingsSearchTitleAnchor(
    key: String,
    bleed: Dp = 10.dp,
    bleedVertical: Dp = 4.dp,
): Modifier = composed {
    if (!LocalSettingsSearchAnchors.current) return@composed Modifier
    val glow = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var anchorCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val density = LocalDensity.current
    DisposableEffect(key) {
        SettingsSearchFocus.register(key)
        onDispose {
            SettingsSearchFocus.clearPlaced(key, anchorCoords)
            SettingsSearchFocus.unregister(key)
        }
    }
    val request = SettingsSearchFocus.request
    val imeBottomNow by androidx.compose.runtime.rememberUpdatedState(
        androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
    )
    LaunchedEffect(request, key) {
        val r = request ?: return@LaunchedEffect
        val rank = r.keys.indexOf(key)
        if (rank < 0) return@LaunchedEffect
        val wait = r.at + SEARCH_SETTLE_MS - nowMs()
        if (wait > 0) delay(wait)
        val imeDeadline = r.at + 950L
        var stableZero = 0
        while (SettingsSearchFocus.isLive(r) && nowMs() < imeDeadline) {
            if (imeBottomNow == 0) {
                if (++stableZero >= 2) break
            } else {
                stableZero = 0
            }
            withFrameNanos { }
        }
        if (rank > 0) repeat(2) { withFrameNanos { } }
        if (!SettingsSearchFocus.claim(key, r)) return@LaunchedEffect
        scope.launch {
            glow.animateTo(1f, tween(220))
            delay(650)
            glow.animateTo(0f, tween(1400, easing = LinearOutSlowInEasing))
        }
    }
    val color = MaterialTheme.colorScheme.primary
    Modifier
        .onGloballyPositioned { coords ->
            anchorCoords = coords
            SettingsSearchFocus.updatePlaced(key, coords)
        }
        .drawWithContent {
            drawContent()
            val a = glow.value
            if (a > 0f) {
                val bx = bleed.toPx()
                val by = bleedVertical.toPx()
                drawRoundRect(
                    color.copy(alpha = 0.2f * a),
                    topLeft = Offset(-bx, -by),
                    size = Size(this.size.width + 2 * bx, this.size.height + 2 * by),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                )
            }
        }
        .testTag("settings-search-anchor:$key")
}

/**
 * 懒加载列表页用的 [LazyListState]：要定位的项还没组合出来时往下翻，直到它出现或到底；
 * 出现后由 [settingsSearchAnchor] 自己滚准并高亮。
 */
@Composable
internal fun rememberSettingsSearchListState(): LazyListState = rememberLazyListState().also { SettingsSearchAutoScroll(it) }

/** 已有自己 [LazyListState] 的页面（如可拖动排序的语言列表）直接调这个。 */
@Composable
internal fun SettingsSearchAutoScroll(state: LazyListState) {
    TypingTrialKeepsPosition(state)
    val request = SettingsSearchFocus.request
    val density = LocalDensity.current
    val view = LocalView.current
    val imeBottomNow by androidx.compose.runtime.rememberUpdatedState(
        androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
    )
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        r.hasAutoScroller = true
        // 等切页动画与软键盘收起完全稳定（WindowInsets.ime 归零两帧）后再扫描滚动，防止中途被 imePadding 收缩打断。
        val wait = r.at + SEARCH_SETTLE_MS - nowMs()
        if (wait > 0) delay(wait)
        val imeDeadline = r.at + 950L
        var stableZero = 0
        while (SettingsSearchFocus.isLive(r) && nowMs() < imeDeadline) {
            if (imeBottomNow == 0) {
                if (++stableZero >= 2) break
            } else {
                stableZero = 0
            }
            withFrameNanos { }
        }
        val targetKey = r.keys.firstOrNull()
        val marginPx = with(density) { 56.dp.toPx() }
        val bottomReservePx = with(density) { 80.dp.toPx() }
        val topReservePx = with(density) { 96.dp.toPx() }
        fun desiredRemaining(coords: androidx.compose.ui.layout.LayoutCoordinates): Float {
            // 必须使用未裁剪的 positionInWindow + size.height，避免刚进入大卡片但仍在视口下方时被 boundsInWindow 裁成 Rect.Zero 误判为已到位。
            val top = coords.positionInWindow().y
            val bottom = top + coords.size.height.toFloat()
            val rootHeight = view.height.toFloat().takeIf { it > 0f }
                ?: (state.layoutInfo.viewportSize.height.toFloat() + topReservePx)
            val safeBottom = (rootHeight - bottomReservePx).coerceAtLeast(topReservePx + marginPx)
            val neededBottom = (bottom + marginPx) - safeBottom
            val maxKeepingTop = (top - topReservePx).coerceAtLeast(0f)
            return minOf(neededBottom, maxKeepingTop)
        }
        // 已在首屏或顶栏标题上：无需滚动，直接交给锚点高亮。
        val initialCoords = targetKey?.let { SettingsSearchFocus.placedCoords(it) }
        if (initialCoords != null && desiredRemaining(initialCoords) <= 1f) {
            r.autoScrollDone = true
            return@LaunchedEffect
        }
        // 单段平滑滚动到底位：按帧间隔推进，锚点出现后无缝减速停稳，避免「先翻页→顿一下→bringIntoView」两段卡顿。
        // 同步记下回退分组锚点（r.keys[1..]）第一次出现时的列表位置，若精确目标因未展开/前置开关关闭未出现，
        // 扫描到底后自动回到回退锚点位置（或回到顶部并提示），绝不把用户丢在列表最底部。
        val fallbackKeys = r.keys.drop(1)
        var fallbackScrollPos: Pair<Int, Int>? = if (fallbackKeys.any { SettingsSearchFocus.isPlaced(it) }) {
            state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
        } else null
        var lastNanos = withFrameNanos { it }
        while (SettingsSearchFocus.isLive(r) && state.canScrollForward) {
            val nowNanos = withFrameNanos { it }
            val dtSec = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
            lastNanos = nowNanos
            val viewport = state.layoutInfo.viewportSize.height.toFloat().coerceAtLeast(1f)
            val maxStep = (viewport * 5.0f * dtSec).coerceIn(viewport * 0.08f, viewport * 0.35f)
            if (fallbackScrollPos == null && fallbackKeys.any { SettingsSearchFocus.isPlaced(it) }) {
                fallbackScrollPos = state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
            }
            val coords = targetKey?.let { SettingsSearchFocus.placedCoords(it) }
            if (coords == null) {
                val moved = state.scrollBy(maxStep)
                if (moved < 0.5f) break
            } else {
                val desired = desiredRemaining(coords)
                if (desired <= 1f) {
                    r.autoScrollAligned = true
                    break
                }
                val eased = maxOf(desired * (14f * dtSec).coerceIn(0.22f, 0.72f), 2f)
                val step = minOf(desired, eased, maxStep)
                val moved = state.scrollBy(step)
                if (moved < 0.5f) {
                    r.autoScrollAligned = true
                    break
                }
            }
        }
        val finalCoords = targetKey?.let { SettingsSearchFocus.placedCoords(it) }
        if (finalCoords != null && desiredRemaining(finalCoords) <= 1f) {
            r.autoScrollAligned = true
        } else if (finalCoords == null && SettingsSearchFocus.isLive(r)) {
            if (fallbackScrollPos != null) {
                if (fallbackKeys.none { SettingsSearchFocus.isPlaced(it) }) {
                    state.scrollToItem(fallbackScrollPos.first, fallbackScrollPos.second)
                    repeat(2) { withFrameNanos { } }
                }
            } else if (!SettingsSearchFocus.anyShown(r)) {
                state.scrollToItem(0, 0)
                SettingsSearchFocus.cancelIfLive(r)
                if (r.entryTitle.isNotEmpty()) {
                    SettingsSearchFocus.showFallbackHint("当前模式下暂未显示「${r.entryTitle}」，请先开启前置开关或切换对应模式")
                }
            }
        }
        r.autoScrollDone = true
    }
}

/** 试打框关掉后，列表还要被焦点、键盘收起推着动这么久；这段时间里位置一变就放回去。 */
internal const val TYPING_TRIAL_RESTORE_MS = 800L

/**
 * 打开试打框时记住列表位置，关掉后放回去。关试打框那一下焦点会落到下面的设置项上，列表跟着滚过去，
 * 看起来就是返回后跳到了下面（11-08 反馈，主题与外观页）。只在关掉后的一小段时间里纠正，不影响之后的正常滚动。
 */
@Composable
internal fun TypingTrialKeepsPosition(state: LazyListState) {
    val open = LocalTypingTrialOpen.current
    var saved by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(open) {
        if (open) {
            saved = state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
            return@LaunchedEffect
        }
        val (index, offset) = saved ?: return@LaunchedEffect
        saved = null
        if (state.firstVisibleItemIndex != index || state.firstVisibleItemScrollOffset != offset) {
            state.scrollToItem(index, offset)
        }
    }
}
