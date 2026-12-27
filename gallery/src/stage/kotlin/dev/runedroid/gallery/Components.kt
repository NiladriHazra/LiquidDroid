package dev.runedroid.gallery

/** Stable component identifiers shared by the recorder and the standalone Android preview. */
internal enum class Section(val title: String) {
    Glass("玻璃"), Controls("控件"), Pickers("选择器"), Navigation("导航"),
    Overlays("菜单与弹窗"), Native("原生场景"),
}

internal data class Component(val id: String, val title: String, val section: Section)

internal val components = listOf(
    Component("app", "应用宿主", Section.Glass),
    Component("theme", "玻璃主题", Section.Glass),
    Component("host", "玻璃宿主", Section.Glass),
    Component("pane", "玻璃面板", Section.Glass),
    Component("wallpaper", "壁纸宿主", Section.Glass),
    Component("wallpaper-layer", "壁纸层", Section.Glass),
    Component("portable", "安卓 8 背景", Section.Glass),
    Component("button", "按钮", Section.Controls),
    Component("icon", "图标", Section.Controls),
    Component("icon-button", "图标按钮", Section.Controls),
    Component("badge", "带角标图标", Section.Controls),
    Component("switch", "开关", Section.Controls),
    Component("slider", "滑杆", Section.Controls),
    Component("adaptive-slider", "自适应滑杆", Section.Controls),
    Component("volume-slider", "音量滑杆", Section.Controls),
    Component("stepper", "步进器", Section.Controls),
    Component("segments", "分段选择", Section.Controls),
    Component("material", "Material 适配器", Section.Controls),
    Component("select", "选择", Section.Pickers),
    Component("calendar", "日历", Section.Pickers),
    Component("month-year", "年月", Section.Pickers),
    Component("date", "日期选择器", Section.Pickers),
    Component("time", "时间选择器", Section.Pickers),
    Component("date-time", "日期和时间", Section.Pickers),
    Component("timer", "计时器", Section.Pickers),
    Component("countdown", "倒计时", Section.Pickers),
    Component("wheel", "滚轮选择器", Section.Pickers),
    Component("color-well", "色块", Section.Pickers),
    Component("color", "颜色选择器", Section.Pickers),
    Component("toolbar", "工具栏", Section.Navigation),
    Component("dock", "底栏", Section.Navigation),
    Component("tab-host", "标签容器", Section.Navigation),
    Component("scaffold", "页面骨架", Section.Navigation),
    Component("list", "列表页", Section.Navigation),
    Component("alert", "提醒弹窗", Section.Overlays),
    Component("sheet", "底部面板", Section.Overlays),
    Component("menu", "菜单", Section.Overlays),
    Component("menu-item", "菜单项", Section.Overlays),
    Component("menu-separator", "菜单分隔线", Section.Overlays),
    Component("native", "原生场景", Section.Native),
    Component("editor", "文字编辑器", Section.Native),
    Component("swipe", "滑动操作", Section.Native),
    Component("reorder", "可排序列表", Section.Native),
    Component("progress", "进度与活动指示", Section.Native),
    Component("refresh", "下拉刷新", Section.Native),
    Component("message", "消息", Section.Native),
    Component("page-control", "页码指示器", Section.Native),
    Component("popover", "气泡弹窗", Section.Native),
    Component("search", "搜索", Section.Native),
    Component("actions", "操作菜单", Section.Native),
    Component("unavailable", "空状态", Section.Native),
)
internal val componentIds = components.mapTo(mutableSetOf()) { it.id }
internal val nativeIds = components.filter { it.section == Section.Native }.mapTo(mutableSetOf()) { it.id }
// Select is a menu-backed picker and shares its renderer with the controls.
internal val pickerIds = components.filter { it.section == Section.Pickers && it.id != "select" }
    .mapTo(mutableSetOf()) { it.id }
