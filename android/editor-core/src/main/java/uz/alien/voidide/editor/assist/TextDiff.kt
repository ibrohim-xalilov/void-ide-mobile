package uz.alien.voidide.editor.assist

/**
 * The smallest single replacement that turns one text into another: the
 * editor applies changes made by our logic (auto-pairs, templates, ruff) this
 * way, so undo, scrolling and the keyboard's state are disturbed as little as
 * possible.
 */
object TextDiff {

    /** Replace [start, end) of the old text with [text]. */
    data class Change(val start: Int, val end: Int, val text: String)

    /** null when the texts are equal. */
    fun between(old: String, new: String): Change? {
        if (old == new) return null
        val max = minOf(old.length, new.length)
        var prefix = 0
        while (prefix < max && old[prefix] == new[prefix]) prefix++
        var suffix = 0
        while (suffix < max - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
        // Never split a surrogate pair (emoji) between the kept and replaced parts.
        if (prefix > 0 && Character.isHighSurrogate(old[prefix - 1])) prefix--
        if (suffix > 0 && Character.isLowSurrogate(old[old.length - suffix])) suffix--
        return Change(prefix, old.length - suffix, new.substring(prefix, new.length - suffix))
    }
}
