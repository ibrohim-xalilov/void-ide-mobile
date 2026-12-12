package uz.alien.voidide.editor.assist

/**
 * The words [WebCompletions] offers: HTML tags and attributes, CSS properties and values,
 * JavaScript keywords and the objects a learner meets first. Each list is in order of how
 * often a beginner needs it: that is the order among words that match equally well.
 */
internal object WebVocabulary {

    val TAGS = listOf(
        "div", "p", "a", "img", "h1", "h2", "h3", "span", "button", "input", "ul", "li", "ol", "br",
        "form", "label", "section", "header", "footer", "nav", "main", "article", "aside", "table",
        "tr", "td", "th", "thead", "tbody", "textarea", "select", "option", "strong", "em", "b", "i",
        "hr", "h4", "h5", "h6", "script", "style", "link", "meta", "title", "head", "body", "html",
        "canvas", "video", "audio", "source", "iframe", "pre", "code", "blockquote", "figure",
        "figcaption", "small", "sub", "sup", "dl", "dt", "dd", "fieldset", "legend", "details",
        "summary", "dialog", "template", "svg", "noscript", "time", "mark", "progress", "meter",
    )

    val GLOBAL_ATTRIBUTES = listOf(
        "class", "id", "style", "title", "hidden", "lang", "tabindex", "onclick", "oninput",
        "onchange", "onsubmit", "onload", "onkeydown", "contenteditable", "draggable", "dir",
    )

    val TAG_ATTRIBUTES = mapOf(
        "a" to listOf("href", "target", "rel", "download"),
        "img" to listOf("src", "alt", "width", "height", "loading"),
        "input" to listOf("type", "name", "value", "placeholder", "required", "disabled", "checked", "min", "max", "step", "autofocus", "readonly"),
        "button" to listOf("type", "disabled", "name", "value"),
        "form" to listOf("action", "method"),
        "label" to listOf("for"),
        "link" to listOf("rel", "href"),
        "script" to listOf("src", "defer", "async", "type"),
        "meta" to listOf("charset", "name", "content"),
        "textarea" to listOf("name", "rows", "cols", "placeholder", "required", "disabled"),
        "select" to listOf("name", "multiple", "required", "disabled"),
        "option" to listOf("value", "selected", "disabled"),
        "html" to listOf("lang"),
        "td" to listOf("colspan", "rowspan"),
        "th" to listOf("colspan", "rowspan"),
        "ol" to listOf("start", "reversed"),
        "video" to listOf("src", "controls", "autoplay", "loop", "muted", "width", "height"),
        "audio" to listOf("src", "controls", "autoplay", "loop", "muted"),
        "source" to listOf("src", "type"),
        "iframe" to listOf("src", "width", "height"),
        "canvas" to listOf("width", "height"),
    )

    /** Attributes with no value (`<input required>`): picked without `=""`. */
    val BOOLEAN_ATTRIBUTES = setOf(
        "hidden", "required", "disabled", "checked", "autofocus", "readonly", "multiple", "selected",
        "defer", "async", "controls", "autoplay", "loop", "muted", "reversed", "download",
    )

    val ATTRIBUTE_VALUES = mapOf(
        "type" to listOf("text", "button", "submit", "number", "email", "password", "checkbox", "radio", "date", "color", "range", "file", "reset", "search", "tel", "url", "time", "hidden"),
        "target" to listOf("_blank", "_self"),
        "rel" to listOf("stylesheet", "icon", "noopener"),
        "method" to listOf("post", "get"),
        "charset" to listOf("utf-8"),
        "loading" to listOf("lazy", "eager"),
        "dir" to listOf("ltr", "rtl", "auto"),
        "lang" to listOf("en", "uz", "ru"),
        "contenteditable" to listOf("true", "false"),
        "draggable" to listOf("true", "false"),
    )

    val CSS_PROPERTIES = listOf(
        "color", "background", "background-color", "margin", "padding", "font-size", "width", "height",
        "display", "border", "border-radius", "text-align", "font-weight", "font-family", "justify-content",
        "align-items", "flex-direction", "gap", "position", "top", "left", "right", "bottom", "box-shadow",
        "cursor", "opacity", "transition", "transform", "line-height", "max-width", "min-height", "min-width",
        "max-height", "overflow", "z-index", "flex", "flex-wrap", "grid-template-columns", "grid-template-rows",
        "margin-top", "margin-bottom", "margin-left", "margin-right", "padding-top", "padding-bottom",
        "padding-left", "padding-right", "text-decoration", "font-style", "letter-spacing", "text-transform",
        "background-image", "background-size", "background-position", "background-repeat", "border-color",
        "border-width", "border-style", "border-top", "border-bottom", "border-left", "border-right",
        "outline", "list-style", "white-space", "visibility", "animation", "box-sizing", "align-self",
        "justify-items", "place-items", "object-fit", "aspect-ratio", "user-select", "content", "filter",
        "vertical-align", "word-break", "text-shadow", "inset", "accent-color",
    )

    private val COLORS = listOf(
        "black", "white", "red", "green", "blue", "yellow", "orange", "purple", "pink", "gray", "grey",
        "brown", "transparent", "currentColor", "navy", "teal", "olive", "maroon", "silver", "gold",
        "crimson", "tomato", "coral", "salmon", "skyblue", "steelblue", "royalblue", "darkblue",
        "lightblue", "lightgray", "darkgray", "whitesmoke", "beige", "ivory", "lime", "cyan", "magenta",
        "indigo", "violet", "turquoise", "khaki", "chocolate", "tan",
    )

    private val CSS_VALUES = mapOf(
        "display" to listOf("flex", "block", "none", "grid", "inline-block", "inline", "inline-flex", "contents"),
        "position" to listOf("relative", "absolute", "fixed", "sticky", "static"),
        "text-align" to listOf("center", "left", "right", "justify"),
        "justify-content" to listOf("center", "space-between", "space-around", "space-evenly", "flex-start", "flex-end"),
        "align-items" to listOf("center", "flex-start", "flex-end", "stretch", "baseline"),
        "align-self" to listOf("center", "flex-start", "flex-end", "stretch", "baseline"),
        "flex-direction" to listOf("column", "row", "column-reverse", "row-reverse"),
        "flex-wrap" to listOf("wrap", "nowrap"),
        "font-weight" to listOf("bold", "normal", "100", "200", "300", "400", "500", "600", "700", "800", "900", "lighter", "bolder"),
        "font-style" to listOf("italic", "normal"),
        "font-family" to listOf("sans-serif", "serif", "monospace", "system-ui", "cursive"),
        "cursor" to listOf("pointer", "default", "text", "move", "not-allowed", "grab", "wait"),
        "overflow" to listOf("hidden", "auto", "scroll", "visible"),
        "text-decoration" to listOf("none", "underline", "line-through"),
        "text-transform" to listOf("uppercase", "lowercase", "capitalize", "none"),
        "border-style" to listOf("solid", "dashed", "dotted", "double", "none"),
        "border" to listOf("solid", "dashed", "dotted", "none"),
        "visibility" to listOf("visible", "hidden"),
        "white-space" to listOf("nowrap", "normal", "pre", "pre-wrap"),
        "box-sizing" to listOf("border-box", "content-box"),
        "background-repeat" to listOf("no-repeat", "repeat", "repeat-x", "repeat-y"),
        "background-size" to listOf("cover", "contain", "auto"),
        "background-position" to listOf("center", "top", "bottom", "left", "right"),
        "object-fit" to listOf("cover", "contain", "fill", "none"),
        "list-style" to listOf("none", "disc", "circle", "square", "decimal"),
        "vertical-align" to listOf("middle", "top", "bottom", "baseline"),
        "user-select" to listOf("none", "auto", "text"),
        "word-break" to listOf("break-word", "break-all", "normal"),
        "transition" to listOf("all", "ease", "ease-in", "ease-out", "ease-in-out", "linear"),
        "width" to listOf("auto", "fit-content", "max-content", "min-content"),
        "height" to listOf("auto", "fit-content"),
        "margin" to listOf("auto"),
    )

    /** Functions in a value: picked with their parentheses, the cursor inside. */
    val CSS_FUNCTIONS = listOf("rgb", "rgba", "var", "calc", "hsl", "linear-gradient", "url", "translate", "rotate", "scale", "repeat", "minmax")

    val CSS_GLOBAL_VALUES = listOf("inherit", "initial", "unset")

    /** The values that fit [property] best: its own, colours where a colour goes. */
    fun cssValues(property: String): List<String> {
        val own = CSS_VALUES[property].orEmpty()
        val colors = if ("color" in property || property in setOf("background", "border", "outline", "fill", "stroke", "box-shadow", "text-shadow")) COLORS else emptyList()
        return own + colors
    }

    val PSEUDO_CLASSES = listOf(
        "hover", "active", "focus", "first-child", "last-child", "nth-child", "not", "checked", "disabled",
        "focus-visible", "visited", "root", "empty", "nth-of-type", "first-of-type", "last-of-type",
    )
    val PSEUDO_ELEMENTS = listOf("before", "after", "placeholder", "first-letter", "first-line", "selection", "marker")
    val AT_RULES = listOf("media", "keyframes", "import", "font-face", "supports")

    val JS_KEYWORDS = listOf(
        "const", "let", "function", "return", "if", "else", "for", "while", "true", "false", "null",
        "undefined", "new", "class", "this", "of", "in", "break", "continue", "switch", "case", "default",
        "try", "catch", "finally", "throw", "async", "await", "typeof", "instanceof", "do", "var",
        "extends", "super", "import", "export", "delete", "static", "yield",
    )

    /** Statement keywords picked at a line's start: templates with stops (see [Snippets]). */
    val JS_SNIPPETS = mapOf(
        "if" to "if ($1) {\n\t$2\n}",
        "for" to "for (let i = 0; i < $1; i++) {\n\t$2\n}",
        "while" to "while ($1) {\n\t$2\n}",
        "function" to "function $1($2) {\n\t$3\n}",
        "class" to "class $1 {\n\t$2\n}",
        "try" to "try {\n\t$1\n} catch (error) {\n\t$2\n}",
        "switch" to "switch ($1) {\n\tcase $2:\n\t\tbreak;\n}",
        "else" to "else {\n\t$1\n}",
    )

    val JS_GLOBALS = listOf(
        "console", "document", "Math", "JSON", "Array", "Object", "String", "Number", "parseInt",
        "parseFloat", "setTimeout", "setInterval", "clearInterval", "clearTimeout", "alert", "prompt",
        "confirm", "window", "localStorage", "Date", "Promise", "fetch", "Map", "Set", "Boolean",
        "isNaN", "Error", "requestAnimationFrame", "structuredClone",
    )

    /** Members of the objects a learner meets first; a name ending in ( is a method. */
    val JS_MEMBERS = mapOf(
        "console" to listOf("log(", "error(", "warn(", "info(", "table(", "clear("),
        "document" to listOf(
            "getElementById(", "querySelector(", "querySelectorAll(", "createElement(", "body", "title",
            "addEventListener(", "head", "getElementsByClassName(", "documentElement",
        ),
        "Math" to listOf("random(", "floor(", "round(", "ceil(", "max(", "min(", "abs(", "sqrt(", "pow(", "PI", "trunc(", "sign("),
        "JSON" to listOf("stringify(", "parse("),
        "Object" to listOf("keys(", "values(", "entries(", "assign(", "freeze("),
        "Array" to listOf("from(", "isArray(", "of("),
        "Number" to listOf("isInteger(", "parseFloat(", "parseInt(", "isNaN("),
        "String" to listOf("fromCharCode("),
        "localStorage" to listOf("getItem(", "setItem(", "removeItem(", "clear("),
        "Promise" to listOf("all(", "resolve(", "reject(", "race("),
        "Date" to listOf("now("),
        "window" to listOf("addEventListener(", "innerWidth", "innerHeight", "location", "scrollTo("),
    )

    /** After a dot on any other value: what arrays, strings, elements and events have. */
    val JS_COMMON_MEMBERS = listOf(
        "length", "push(", "map(", "filter(", "forEach(", "join(", "includes(", "indexOf(", "slice(",
        "split(", "toUpperCase(", "toLowerCase(", "trim(", "find(", "reduce(", "sort(", "pop(", "shift(",
        "unshift(", "splice(", "some(", "every(", "reverse(", "concat(", "findIndex(", "replace(",
        "startsWith(", "endsWith(", "padStart(", "repeat(", "at(", "toFixed(", "toString(",
        "textContent", "innerHTML", "value", "style", "classList", "addEventListener(", "appendChild(",
        "remove(", "setAttribute(", "getAttribute(", "querySelector(", "children", "parentElement",
        "add(", "toggle(", "contains(", "preventDefault(", "target", "key", "then(", "catch(", "json(",
        "keys(", "values(", "entries(", "get(", "set(", "has(", "delete(", "size", "focus(", "click(",
        "getContext(", "fillRect(", "fillStyle", "getTime(", "getFullYear(", "getHours(",
    )
}
