package dev.runedroid.gallery

import java.io.Serializable

/** Search has its own history. Closing it reveals the exact tab and detail that launched it. */
internal data class GalleryRoutes(
    val tab: Page = Page.Catalog,
    private val catalog: List<Page> = listOf(Page.Catalog),
    private val study: Boolean = false,
    private val about: Boolean = false,
    private val search: List<Page> = emptyList(),
) : Serializable {
    val path: List<Page>
        get() = when {
            search.isNotEmpty() -> search
            tab == Page.Catalog -> catalog
            tab == Page.Glass && study -> listOf(Page.Glass, Page.Adaptive)
            tab == Page.Settings && about -> listOf(Page.Settings, Page.About)
            else -> listOf(tab)
        }

    fun select(target: Page): GalleryRoutes {
        if (target == Page.Search) return copy(search = listOf(Page.Search))
        // Reselecting the current tab returns to its root. Changing tabs preserves their stacks.
        if (search.isEmpty() && tab == target) return open(target)
        return copy(tab = target, search = emptyList())
    }

    fun open(target: Page): GalleryRoutes {
        if (target == Page.Search) return select(target)
        val owner = tabOf(target)
        val branch = when {
            target == owner -> listOf(owner)
            path.last() == Page.Pickers && target.isPickerDetail -> listOf(owner, Page.Pickers, target)
            else -> listOf(owner, target)
        }
        return copy(
            tab = owner,
            catalog = if (owner == Page.Catalog) branch else catalog,
            study = if (owner == Page.Glass) target == Page.Adaptive else study,
            about = if (owner == Page.Settings) target == Page.About else about,
            search = emptyList(),
        )
    }

    fun follow(source: Page, target: Page): GalleryRoutes {
        // A retained page can finish a press after the user has already navigated away.
        if (source != path.last() || source == target) return this
        if (search.isNotEmpty()) return copy(search = search + target)
        return open(target)
    }

    fun back(): GalleryRoutes = when {
        path.size > 1 -> backTo(path.dropLast(1))
        search.isNotEmpty() -> copy(search = emptyList())
        else -> select(Page.Catalog)
    }

    /** The long-press back menu can skip directly to any visible ancestor. */
    fun backTo(prefix: List<Page>): GalleryRoutes {
        if (prefix.isEmpty() || prefix.size >= path.size || prefix != path.take(prefix.size)) return this
        return when {
            search.isNotEmpty() -> copy(search = prefix)
            tab == Page.Catalog -> copy(catalog = prefix)
            tab == Page.Glass -> copy(study = false)
            tab == Page.Settings -> copy(about = false)
            else -> this
        }
    }
}

private val Page.isPickerDetail: Boolean get() = picker != null && this != Page.Pickers

private fun tabOf(page: Page): Page = when (page) {
    Page.Glass, Page.Adaptive -> Page.Glass
    Page.Settings, Page.About -> Page.Settings
    Page.Search, Page.Controls -> page
    else -> Page.Catalog
}

/** One decision controls both the navigation header and the actual moving page. */
internal fun changesTab(from: Page, to: Page): Boolean {
    if (from == to) return false
    if (tabOf(from) != tabOf(to)) return true
    if (from == Page.Pickers && to.isPickerDetail || to == Page.Pickers && from.isPickerDetail) return false
    // A sidebar selection can replace a sibling without pushing an extra history entry.
    return from != tabOf(from) && to != tabOf(to)
}
