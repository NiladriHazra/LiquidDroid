package dev.runedroid.gallery.components

import dev.runedroid.gallery.Page
import dev.liquiddroid.liquid.GalleryExample

/** One index for Browse, search, the tablet sidebar and the two renderer shortcuts. */
internal enum class Example(
    val page: Page?,
    val english: String,
    val keywords: String,
    val title: String = requireNotNull(page).label,
    val detail: String = requireNotNull(page).detail,
    val demo: GalleryExample? = null,
) {
    Rune(null, "Rune gallery", "rust native liquid glass wgpu clear large wallpaper lens pearl coast glacier lagoon 玻璃 液态玻璃 壁纸 explore the native gpu renderer",
        "Rune 画廊", "体验原生 GPU 渲染器", GalleryExample.Materials),
    Mixer(null, "Kotlin mixer", "rune native audio playback equalizer volume 音频 播放 音量 调音台 edit a scene with live sound controls", "Kotlin 调音台", "用实时声音控件编辑场景"),
    Materials(Page.Glass, "Materials", "liquid glass blur background photo capsule prominent translucent surface refraction small medium large 玻璃 模糊 背景 照片 折射 regular clear buttons and fusion 常规小面板"),
    Controls(Page.Controls, "Controls", "toggle track thumb volume balance spatial audio segmented control button head tracking fade preview 开关 音量 空间音频 分段 按钮 switches sliders segments and steppers"),
    Presentations(Page.Presentations, "Presentations", "bottom sheet dialog action sheet modal overlay submenu context menu recording quality 弹窗 菜单 录音 menus alerts popovers and sheets 录音质量"),
    Pickers(Page.Pickers, "Pickers", "overview start appointment form 概览 预约 表单 plan a photo session and explore all picker styles"),
    Adaptive(Page.Adaptive, "Adaptive Glass", "tint contrast drag lens adaptive colors 着色 对比 拖动 自适应 light and dark backgrounds"),
    Navigation(Page.Navigation, "Navigation", "navigation bar tab bar tabbar toolbar buttons 导航 标签 工具栏 按钮 tab selection badges and toolbars"),
    Lists(Page.Lists, "Lists", "table row disclosure delete drag drop pull to refresh grid 列表 删除 拖动 下拉刷新 网格 swipe reorder and preferences"),
    Messages(Page.Messages, "Messages", "message bubble chat reply pin conversation send 消息 气泡 聊天 回复 置顶 bubbles reactions and replies"),
    Type(Page.Type, "Typography", "text font weight dynamic type 文字 字体 字重 system sizes and text styles"),
    Editing(Page.Editing, "Text Editing", "keyboard text field textfield cursor notes magnifier cut copy paste 键盘 输入框 光标 笔记 放大镜 剪切 复制 粘贴 selection magnification and input"),
    Indicators(Page.Indicators, "Indicators", "loading spinner download page control album carousel pager 加载 下载 页码 相册 progress pages and empty states"),
    Buttons(null, "Buttons", "rune native styles sizes plain prominent destructive icon 按钮 样式 大小 图标 try button styles and sizes",
        "按钮", "试试按钮的样式和大小", GalleryExample.Buttons),
    Magnifier(null, "Magnifier", "rune native zoom loupe magnify text edit selection 放大镜 文字编辑 选择 enlarge text under your finger",
        "放大镜", "放大手指下的文字", GalleryExample.Magnifier),
    Morphing(null, "Morphing", "rune native toolbar animation separate merge 工具栏 动画 合并 split and rejoin glass actions",
        "变形融合", "拆分再合并玻璃操作", GalleryExample.Morphing),
    Study(null, "Glass study", "rune native photo lens texture light refraction clear regular 照片 玻璃 折射 compare lenses on a photo",
        "玻璃效果对比", "在照片上对比不同玻璃效果", GalleryExample.GlassStudy),
    Settings(Page.Settings, "Settings", "theme transparency diffusion dark mode light mode refraction hdr fps frame rate performance haptic feedback vibration 主题 透明度 扩散 深色模式 浅色模式 折射 帧率 震动 appearance accessibility and rendering"),
    About(Page.About, "About", "liquiddroid information build version github repository source code license licence apache notices 关于 版本 源代码 许可证 version source code and license"),
    // Each focused picker is also a direct Search and sidebar destination.
    Color(Page.Color, "Colors", "color picker colour picker colour well hue saturation opacity hex rgb eyedropper 颜色 选择器 取色器 色相 饱和度 grid spectrum sliders and eyedropper"),
    Date(Page.Date, "Date picker", "datepicker calendar day month year 日期 日历 年 月 日 inline compact and wheel styles"),
    Time(Page.Time, "Time picker", "timepicker clock compact wheel am pm 时间 时钟 滚轮 set the hour and minute"),
    DateTime(Page.DateTime, "Date & Time", "date and time picker datetimepicker datepicker timepicker combined 日期 时间 选择器 schedule an appointment"),
    MonthYear(Page.MonthYear, "Month & Year", "month and year picker monthyear date 年月 选择器 choose a month and year"),
    Calendar(Page.Calendar, "Calendar", "calendar picker range dates multi select 日历 范围 多选 single multiple and range selection"),
    Timer(Page.Timer, "Timer", "clock hour minute second duration 时钟 小时 分钟 秒 时长 start pause and resume"),
    Countdown(Page.Countdown, "Countdown", "countdown picker clock count down 倒计时 时钟 pick a duration in hours and minutes"),
    Wheels(Page.Wheels, "Wheels", "wheel picker drum scroll snap hour minute second 滚轮 选择器 小时 分钟 秒 scroll and snap to a duration"),
    ;

    private val names get() = listOf(title, english)

    fun open(go: (Page) -> Unit, launch: (Example) -> Unit) {
        if (page == null) launch(this) else go(page)
    }

    companion object {
        fun submitted(query: String, results: List<Example>): Example? =
            results.singleOrNull() ?: results.firstOrNull { entry ->
                entry.names.any { it.equals(query.trim(), ignoreCase = true) }
            }

        private val space = Regex("[^\\p{L}\\p{N}]+")
        fun matching(query: String, titlesOnly: Boolean = false): List<Example> {
            if (query.isBlank()) return entries
            val terms = query.trim().split(space).filter(String::isNotEmpty)
            if (terms.isEmpty()) return emptyList()
            val words = if (!titlesOnly && terms.size > 2 && terms[0].equals("liquid", true) &&
                terms[1].equals("glass", true)) terms.drop(2) else terms
            val phrase = words.joinToString(" ")
            return entries.filter { entry ->
                val text = if (titlesOnly) entry.names.joinToString(" ") else "${entry.names.joinToString(" ")} ${entry.detail} ${entry.keywords}"
                words.all { text.contains(it, ignoreCase = true) }
            }.sortedBy { entry ->
                val names = entry.names.map { space.replace(it, " ") }
                when {
                    names.any { it.equals(phrase, ignoreCase = true) } -> 0
                    names.any { it.startsWith(phrase, ignoreCase = true) } -> 1
                    names.any { it.contains(phrase, ignoreCase = true) } -> 2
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
