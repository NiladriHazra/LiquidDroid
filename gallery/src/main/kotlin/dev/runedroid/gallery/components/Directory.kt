package dev.runedroid.gallery.components

import dev.runedroid.gallery.Page
import dev.liquiddroid.liquid.GalleryExample

/** One index for Browse, search, the tablet sidebar and the two renderer shortcuts. */
internal enum class Example(
    val page: Page?,
    val keywords: String,
    val title: String = requireNotNull(page).label,
    val detail: String = requireNotNull(page).detail,
    val demo: GalleryExample? = null,
) {
    Rune(null, "rust native liquid glass wgpu clear large wallpaper lens pearl coast glacier lagoon 玻璃 液态玻璃 壁纸",
        "Rune 画廊", "体验原生 GPU 渲染器", GalleryExample.Materials),
    Mixer(null, "rune native audio playback equalizer volume 音频 播放 音量 调音台", "Kotlin 调音台", "用实时声音控件编辑场景"),
    Materials(Page.Glass, "liquid glass blur background photo capsule prominent translucent surface refraction small medium large 玻璃 模糊 背景 照片 折射"),
    Controls(Page.Controls, "toggle track thumb volume balance spatial audio segmented control button head tracking fade preview 开关 音量 空间音频 分段 按钮"),
    Presentations(Page.Presentations, "bottom sheet dialog action sheet modal overlay submenu context menu recording quality 弹窗 菜单 录音"),
    Pickers(Page.Pickers, "overview start appointment form 概览 预约 表单"),
    Adaptive(Page.Adaptive, "tint contrast drag lens adaptive colors 着色 对比 拖动 自适应"),
    Navigation(Page.Navigation, "navigation bar tab bar tabbar toolbar buttons 导航 标签 工具栏 按钮"),
    Lists(Page.Lists, "table row disclosure delete drag drop pull to refresh grid 列表 删除 拖动 下拉刷新 网格"),
    Messages(Page.Messages, "message bubble chat reply pin conversation send 消息 气泡 聊天 回复 置顶"),
    Type(Page.Type, "text font weight dynamic type 文字 字体 字重"),
    Editing(Page.Editing, "keyboard text field textfield cursor notes magnifier cut copy paste 键盘 输入框 光标 笔记 放大镜 剪切 复制 粘贴"),
    Indicators(Page.Indicators, "loading spinner download page control album carousel pager 加载 下载 页码 相册"),
    Buttons(null, "rune native styles sizes plain prominent destructive icon 按钮 样式 大小 图标",
        "按钮", "试试按钮的样式和大小", GalleryExample.Buttons),
    Magnifier(null, "rune native zoom loupe magnify text edit selection 放大镜 文字编辑 选择",
        "放大镜", "放大手指下的文字", GalleryExample.Magnifier),
    Morphing(null, "rune native toolbar animation separate merge 工具栏 动画 合并",
        "变形融合", "拆分再合并玻璃操作", GalleryExample.Morphing),
    Study(null, "rune native photo lens texture light refraction clear regular 照片 玻璃 折射",
        "玻璃效果对比", "在照片上对比不同玻璃效果", GalleryExample.GlassStudy),
    Settings(Page.Settings, "theme transparency diffusion dark mode light mode refraction hdr fps frame rate performance haptic feedback vibration 主题 透明度 扩散 深色模式 浅色模式 折射 帧率 震动"),
    About(Page.About, "liquiddroid information build version github repository source code license licence apache notices 关于 版本 源代码 许可证"),
    // Each focused picker is also a direct Search and sidebar destination.
    Color(Page.Color, "color picker colour picker colour well hue saturation opacity hex rgb eyedropper 颜色 选择器 取色器 色相 饱和度"),
    Date(Page.Date, "datepicker calendar day month year 日期 日历 年 月 日"),
    Time(Page.Time, "timepicker clock compact wheel am pm 时间 时钟 滚轮"),
    DateTime(Page.DateTime, "date and time picker datetimepicker datepicker timepicker combined 日期 时间 选择器"),
    MonthYear(Page.MonthYear, "month and year picker monthyear date 年月 选择器"),
    Calendar(Page.Calendar, "calendar picker range dates multi select 日历 范围 多选"),
    Timer(Page.Timer, "clock hour minute second duration 时钟 小时 分钟 秒 时长"),
    Countdown(Page.Countdown, "countdown picker clock count down 倒计时 时钟"),
    Wheels(Page.Wheels, "wheel picker drum scroll snap hour minute second 滚轮 选择器 小时 分钟 秒"),
    ;

    fun open(go: (Page) -> Unit, launch: (Example) -> Unit) {
        if (page == null) launch(this) else go(page)
    }

    companion object {
        fun submitted(query: String, results: List<Example>): Example? =
            results.singleOrNull() ?: results.firstOrNull { it.title.equals(query.trim(), ignoreCase = true) }

        private val space = Regex("[^\\p{L}\\p{N}]+")
        fun matching(query: String, titlesOnly: Boolean = false): List<Example> {
            if (query.isBlank()) return entries
            val terms = query.trim().split(space).filter(String::isNotEmpty)
            if (terms.isEmpty()) return emptyList()
            val words = if (!titlesOnly && terms.size > 2 && terms[0].equals("liquid", true) &&
                terms[1].equals("glass", true)) terms.drop(2) else terms
            val phrase = words.joinToString(" ")
            return entries.filter { entry ->
                val text = if (titlesOnly) entry.title else "${entry.title} ${entry.detail} ${entry.keywords}"
                words.all { text.contains(it, ignoreCase = true) }
            }.sortedBy { entry ->
                val title = space.replace(entry.title, " ")
                when {
                    title.equals(phrase, ignoreCase = true) -> 0
                    title.startsWith(phrase, ignoreCase = true) -> 1
                    title.contains(phrase, ignoreCase = true) -> 2
                    else -> 3
                }
            }
        }
    }
}

/** Browse is grouped by use. Query ranking and the tablet sidebar stay independent. */
internal data class DirectoryGroup(val heading: String?, val examples: List<Example>)

internal val directoryGroups = listOf(
    DirectoryGroup(null, listOf(Example.Materials, Example.Controls, Example.Pickers, Example.Color)),
    DirectoryGroup("实时演示", listOf(Example.Rune, Example.Mixer)),
    DirectoryGroup("日期和时间", listOf(Example.Calendar, Example.Timer, Example.Date, Example.Time, Example.DateTime, Example.MonthYear, Example.Countdown, Example.Wheels)),
    DirectoryGroup("导航与操作", listOf(Example.Navigation, Example.Presentations, Example.Buttons, Example.Indicators, Example.Morphing, Example.Magnifier)),
    DirectoryGroup("列表与文字", listOf(Example.Lists, Example.Messages, Example.Type, Example.Editing)),
    DirectoryGroup("玻璃效果", listOf(Example.Adaptive, Example.Study)),
    DirectoryGroup("资料库", listOf(Example.Settings, Example.About)),
)
