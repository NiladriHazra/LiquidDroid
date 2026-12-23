package dev.liquiddroid.liquid

/**
 * A menu action or a group of related actions. Keys are unique within the menu.
 * A non-null [checked] value exposes a checkable item to accessibility services.
 * A group opens a second page. Only a leaf delivers its key to the caller.
 */
public data class MenuEntry(
    val key: Int,
    val title: String,
    val icon: GlassIcon? = null,
    val checked: Boolean? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val separated: Boolean = false,
    val children: List<MenuEntry> = emptyList(),
)

internal fun encodeMenu(entries: List<MenuEntry>): List<String> {
    require(entries.isNotEmpty()) { "Provide at least one menu item" }
    val keys = mutableSetOf<Int>()
    val result = ArrayList<String>()
    fun append(entry: MenuEntry) {
        require(entry.key > 0 && keys.add(entry.key)) { "Provide a unique positive menu key" }
        require(keys.size <= 51) { "A menu can contain at most 51 entries" }
        require(entry.title.isNotBlank() && entry.children.size <= 50)
        val flags = (if (entry.enabled) 1 else 0) or
            (if (entry.destructive) 2 else 0) or (if (entry.separated) 4 else 0) or
            when (entry.checked) { null -> 0; false -> 8; true -> 16 }
        result.add(entry.key.toString())
        result.add(entry.title)
        result.add(entry.icon?.ordinal?.toString().orEmpty())
        result.add(flags.toString())
        result.add(entry.children.size.toString())
    }
    entries.forEach { parent ->
        append(parent)
        parent.children.forEach { child ->
            require(child.children.isEmpty()) { "Use a single level of submenus" }
            append(child)
        }
    }
    return result
}
