package uz.alien.voidide.editor.assist

import uz.alien.voidide.editor.assist.CompletionRanker.Badge
import uz.alien.voidide.editor.assist.CompletionRanker.Group
import uz.alien.voidide.editor.assist.WebContext.Place
import uz.alien.voidide.editor.core.Language

/**
 * Completions for HTML, CSS and JavaScript from our own word lists ([WebVocabulary]) and the
 * file's own names: there is no language server for them on the phone. What is offered depends
 * on the place ([WebContext]): tags after `<`, attributes in a tag, values in an attribute's
 * quotes, properties in a CSS block and values after their colon, members after a dot.
 *
 * Picking one puts in what goes with it: `class="|"`, `color: |;`, `log(|)`, and a template
 * for a statement keyword at a line's start (`if (|) {…}`). Plain Kotlin, unit-tested on the JVM.
 */
object WebCompletions {

    fun complete(language: Language, text: String, cursor: Int): List<Suggestion> {
        val ctx = WebContext.at(language, text, cursor)
        val prefix = ctx.prefix
        val before = text.substring(0, cursor - prefix.length)
        val next = text.getOrNull(cursor)
        val items: List<Item> = when (val place = ctx.place) {
            Place.Quiet, Place.Text -> emptyList()
            is Place.TagName -> if (place.closing) {
                WebAssist.openTags(text, before.length - 2).reversed().distinct().map { Item(it, "$it>", group = Group.Tag, badge = Badge.Tag) }
            } else {
                WebVocabulary.TAGS.map { Item(it, it, group = Group.Tag, badge = Badge.Tag) }
            }
            is Place.Attribute -> if (prefix.isEmpty()) emptyList() else {
                (WebVocabulary.TAG_ATTRIBUTES[place.tag].orEmpty() + WebVocabulary.GLOBAL_ATTRIBUTES).distinct().map {
                    if (it in WebVocabulary.BOOLEAN_ATTRIBUTES || next == '=') Item(it, it, group = Group.Attribute, badge = Badge.Attribute)
                    else Item(it, "$it=\"\"", cursorInInsert = it.length + 2, group = Group.Attribute, badge = Badge.Attribute)
                }
            }
            is Place.AttributeValue -> WebVocabulary.ATTRIBUTE_VALUES[place.attribute].orEmpty().map { Item(it, it, group = Group.Value, badge = Badge.Value) } +
                if (place.attribute == "class") classNames(text).map { Item(it, it, group = Group.Local, badge = Badge.Value) } else emptyList()
            Place.Selector -> if (prefix.isEmpty()) emptyList() else WebVocabulary.TAGS.map { Item(it, it, group = Group.Tag, badge = Badge.Tag) }
            Place.Pseudo -> if (before.endsWith("::")) {
                WebVocabulary.PSEUDO_ELEMENTS.map { Item(it, it, group = Group.Keyword, badge = Badge.Keyword) }
            } else {
                WebVocabulary.PSEUDO_CLASSES.map {
                    if (it == "nth-child" || it == "not" || it == "nth-of-type") Item(it, "$it()", cursorInInsert = it.length + 1, group = Group.Keyword, badge = Badge.Keyword)
                    else Item(it, it, group = Group.Keyword, badge = Badge.Keyword)
                }
            }
            Place.AtRule -> WebVocabulary.AT_RULES.map { Item(it, "$it ", group = Group.Keyword, badge = Badge.Keyword) }
            Place.Property -> if (prefix.isEmpty()) emptyList() else WebVocabulary.CSS_PROPERTIES.map {
                if (next == ':') Item(it, it, group = Group.Property, badge = Badge.Property)
                else Item(it, "$it: ;", cursorInInsert = it.length + 2, group = Group.Property, badge = Badge.Property)
            }
            is Place.Value -> if (prefix.isEmpty() && !before.trimEnd().endsWith(":")) emptyList() else {
                WebVocabulary.cssValues(place.property).map { Item(it, it, group = Group.Value, badge = Badge.Value) } +
                    WebVocabulary.CSS_FUNCTIONS.map { Item(it, "$it()", cursorInInsert = it.length + 1, group = Group.Name, badge = Badge.Function) } +
                    WebVocabulary.CSS_GLOBAL_VALUES.map { Item(it, it, group = Group.Keyword, badge = Badge.Keyword) }
            }
            is Place.Code -> js(place, prefix, before, text, cursor)
        }
        return rank(items, prefix).map { it.toSuggestion(prefix.length) }
    }

    private fun js(place: Place.Code, prefix: String, before: String, text: String, cursor: Int): List<Item> {
        if (place.receiver != null) {
            val members = WebVocabulary.JS_MEMBERS[place.receiver] ?: WebVocabulary.JS_COMMON_MEMBERS
            return members.map { member ->
                if (member.endsWith("(")) {
                    val name = member.dropLast(1)
                    Item(name, "$name()", cursorInInsert = name.length + 1, group = Group.Name, badge = Badge.Function)
                } else {
                    Item(member, member, group = Group.Name, badge = Badge.Variable)
                }
            }
        }
        if (prefix.isEmpty()) return emptyList()
        val lineStart = before.substringAfterLast('\n').isBlank()
        val indent = before.substringAfterLast('\n').takeWhile { it == ' ' }
        val keywords = WebVocabulary.JS_KEYWORDS.map { word ->
            val template = WebVocabulary.JS_SNIPPETS[word]?.takeIf { lineStart }
            if (template == null) {
                Item(word, word, group = Group.Keyword, badge = Badge.Keyword)
            } else {
                val parsed = Snippets.parse(template.replace("\t", EditorAssist.INDENT).replace("\n", "\n$indent"))
                Item(word, parsed.text, cursorInInsert = parsed.stops.firstOrNull(), stops = parsed.stops,
                    hint = parsed.hint(word).substringBefore('\n').trim(), group = Group.Keyword, badge = Badge.Keyword)
            }
        }
        val locals = jsNames(text, cursor).map { Item(it, it, group = Group.Local, badge = Badge.Variable) }
        val globals = WebVocabulary.JS_GLOBALS.map { name ->
            val call = name.first().isLowerCase() && name !in setOf("console", "document", "window", "localStorage")
            if (call) Item(name, "$name()", cursorInInsert = name.length + 1, group = Group.Name, badge = Badge.Function)
            else Item(name, name, group = Group.Name, badge = Badge.Class)
        }
        return locals + keywords + globals
    }

    /** The names this file declares (variables, functions, classes, parameters), the one being typed left out. */
    private fun jsNames(text: String, cursor: Int): List<String> {
        val start = cursor - WebContext.wordBefore(text.substring(0, cursor)) { CompletionContext.isIdentifierChar(it) || it == '$' }.length
        val code = text.substring(0, start) + text.substring(cursor)
        val names = LinkedHashSet<String>()
        for (m in JS_DECLARATION.findAll(code)) names += m.groupValues[1]
        for (m in JS_PARAMETERS.findAll(code)) m.groupValues[1].split(',').forEach { p ->
            p.trim().substringBefore('=').trim().takeIf { JS_NAME.matches(it) }?.let(names::add)
        }
        for (m in JS_ARROW_PARAMETER.findAll(code)) names += m.groupValues[1]
        return names.toList()
    }

    /** The classes this HTML file uses or its `<style>` defines: for another `class="..."`. */
    private fun classNames(text: String): List<String> {
        val names = LinkedHashSet<String>()
        for (m in CLASS_ATTRIBUTE.findAll(text)) m.groupValues[1].split(' ').filter { it.isNotBlank() }.forEach(names::add)
        for (m in CSS_CLASS.findAll(text)) names += m.groupValues[1]
        return names.toList()
    }

    /**
     * Those that start with [prefix] (any case), in their lists' order, the ones in the same
     * case first. The word typed in full is not offered (nothing to complete), unless picking
     * it adds something (`div` -> its template, `class` -> `class=""`).
     */
    private fun rank(items: List<Item>, prefix: String): List<Item> =
        items.filter { it.label.startsWith(prefix, ignoreCase = true) && (it.label != prefix || it.insert != it.label) }
            .distinctBy { it.label }
            .sortedBy { if (it.label.startsWith(prefix)) 0 else 1 }

    private class Item(
        val label: String,
        val insert: String,
        val cursorInInsert: Int? = null,
        val stops: List<Int> = emptyList(),
        val hint: String? = null,
        val group: Group,
        val badge: Badge,
    ) {
        fun toSuggestion(replace: Int) = Suggestion(
            label = label, kind = null, insert = insert, extraEdits = emptyList(), group = group, badge = badge,
            hint = hint, cursorInInsert = cursorInInsert, stops = stops, replace = replace,
        )
    }

    private val JS_NAME = Regex("""[A-Za-z_$][\w$]*""")
    private val JS_DECLARATION = Regex("""\b(?:let|const|var|function|class)\s+([A-Za-z_$][\w$]*)""")
    private val JS_PARAMETERS = Regex("""function\s*[\w$]*\s*\(([^)]*)\)""")
    private val JS_ARROW_PARAMETER = Regex("""([A-Za-z_$][\w$]*)\s*=>""")
    private val CLASS_ATTRIBUTE = Regex("""class\s*=\s*["']([^"']*)["']""")
    private val CSS_CLASS = Regex("""\.([A-Za-z_-][\w-]*)\s*[{,:]""")
}
