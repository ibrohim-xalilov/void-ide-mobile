package uz.alien.voidide.editor.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.alien.voidide.editor.assist.CompletionRanker.Group
import uz.alien.voidide.editor.assist.CompletionRanker.RawItem
import uz.alien.voidide.editor.assist.LspEdit

/**
 * Ranking rules, with items shaped like ty 0.0.110's real answers (probed on
 * a phone): fuzzy matches, auto-imports first, all keywords everywhere.
 */
class CompletionRankerTest {

    private fun kw(name: String) = RawItem(name, 14, null, null, null, emptyList())
    private fun name(name: String, kind: Int = 6) = RawItem(name, kind, null, null, null, emptyList())
    private fun param(name: String) = RawItem(name, 6, name, null, null, emptyList())
    private fun autoImport(name: String, module: String, kind: Int = 9) = RawItem(
        "$name (import $module)", kind, name, null, null,
        listOf(LspEdit(0, 0, 0, 0, "import $module\n")),
    )

    private fun rank(text: String, items: List<RawItem>, cursor: Int = text.length, usage: Map<String, Int> = emptyMap()) =
        CompletionRanker.rank(items, CompletionContext.analyze(text, cursor), usage)

    private fun labels(text: String, items: List<RawItem>, usage: Map<String, Int> = emptyMap()) =
        rank(text, items, usage = usage).map { it.label }

    // ty's order for "sa": auto-imports and fuzzy matches first.
    private val forSa = listOf(
        autoImport("marshal", "marshal"),
        autoImport("safe_check_signature", "inspect", kind = 3),
        autoImport("sched", "sched"),
        name("IsADirectoryError", 7),
        name("hasattr", 3),
        name("saved"),
        name("sample_rate"),
    )

    @Test
    fun shortPrefixHidesAutoImportsAndFuzzyNoise() {
        val got = labels("saved = 1\nsa", forSa)
        assertEquals(listOf("saved", "sample_rate"), got)   // own variable first; no marshal/hasattr
    }

    @Test
    fun autoImportsComeLastAndOnlyFromThreeLetters() {
        val got = labels("saf", forSa)
        assertEquals(listOf("safe_check_signature"), got)
        assertEquals(Group.AutoImport, rank("saf", forSa).single().group)
        assertEquals("import inspect", rank("saf", forSa).single().hint)
    }

    private val keywordsAndNames = listOf(
        kw("if"), kw("import"), kw("in"), kw("is"), kw("while"), kw("with"), kw("return"),
        name("input", 3), name("int", 7), name("isinstance", 3), name("item"),
    )

    @Test
    fun atLineStartStatementKeywordsLeadAfterOwnNames() {
        val got = labels("item = 'Ann'\ni", keywordsAndNames)
        assertEquals("item", got.first())                         // own variable
        assertEquals(listOf("if", "import"), got.subList(1, 3))   // then keywords that can start a line
        assertFalse(got.toString(), "in" in got || "is" in got)
        assertTrue(got.indexOf("input") > got.indexOf("import"))
    }

    @Test
    fun midLineStatementKeywordsAreHidden() {
        val got = labels("x = i", keywordsAndNames)
        assertFalse(got.toString(), "import" in got || "while" in got || "return" in got)
        assertTrue(got.toString(), "in" in got && "is" in got && "if" in got)
        assertEquals("int", got.first())   // everyday builtins before keywords mid-line
    }

    @Test
    fun aStatementKeywordAtLineStartBecomesATemplate() {
        val s = rank("i", keywordsAndNames).first { it.label == "if" }
        assertEquals("if :", s.insert)
        assertEquals(3, s.cursorInInsert)
        assertEquals("…:", s.hint)
    }

    @Test
    fun fullyTypedKeywordOnlyOffersItsTemplate() {
        assertEquals(listOf("if"), labels("if", keywordsAndNames))
        assertTrue(labels("x = if", keywordsAndNames).isEmpty())   // mid-line: nothing to add
    }

    @Test
    fun keywordArgumentsLeadInsideACall() {
        val items = listOf(param("end="), param("file="), param("sep="), kw("else"), name("enumerate", 7),
            autoImport("e", "math", kind = 6))
        val got = rank("print(1, e", items)
        assertEquals("end=", got.first().label)
        assertEquals(Group.Param, got.first().group)
        assertFalse(got.any { it.label == "e" })   // 1-letter prefix: no auto-imports
    }

    @Test
    fun noKeywordsOrImportsAfterADot() {
        val items = listOf(name("upper", 2), kw("unless_kw"), autoImport("urllib", "urllib"))
        assertEquals(listOf("upper"), labels("'saved'.u", items))
    }

    @Test
    fun privateNamesOnlyWhenAsked() {
        val items = listOf(name("__class__"), name("_x"), name("count", 2))
        assertEquals(listOf("count"), labels("s.", items))
        assertEquals(listOf("__class__"), labels("s.__", items))
    }

    @Test
    fun typosStillFindTheName() {
        assertEquals(listOf("print"), labels("prnt", listOf(name("print", 3), autoImport("pprint", "pprint"))))
    }

    @Test
    fun frequentPicksRise() {
        val items = listOf(name("random_ish", 3), name("range", 7), name("raise_it", 3))
        assertEquals("range", labels("x = ra", items).first())   // everyday builtin
        assertEquals("raise_it", labels("x = ra", items, usage = mapOf("raise_it" to 5)).first())
    }

    @Test
    fun duplicatesAreMerged() {
        val items = listOf(name("path", 9), name("path", 9), name("pathsep"))
        assertEquals(listOf("path", "pathsep"), labels("from os import pa", items))
    }

    private fun fn(name: String, detail: String, kind: Int = 3) = RawItem(name, kind, null, null, detail, emptyList())

    @Test
    fun functionsComeWithParenthesesAndTheCursorInside() {
        val items = listOf(fn("print", "def print(*values: object, sep: str | None = \" \") -> None"))
        val s = rank("pr", items).single()
        assertEquals("print()", s.insert)
        assertEquals(6, s.cursorInInsert)   // print(|)
    }

    @Test
    fun noArgumentMethodsPutTheCursorAfterTheParentheses() {
        val items = listOf(fn("upper", "bound method Literal[\"saved\"].upper() -> str", kind = 2))
        val s = rank("'saved'.up", items).single()
        assertEquals("upper()", s.insert)
        assertEquals(7, s.cursorInInsert)   // upper()|
    }

    @Test
    fun noParenthesesWhereTheyWouldBeWrong() {
        val f = listOf(fn("sqrt", "def sqrt(x: float, /) -> float"))
        assertEquals("sqrt", rank("from math import sq", f).single().insert)   // import list
        assertEquals("sqrt", rank("sq", f, cursor = 2).let { rankWithNext("sq(x)", 2, f) }.single().insert)
        val classes = listOf(name("int", 7), name("ValueError", 7))
        assertEquals("int()", rank("x = in", classes).first { it.label == "int" }.insert)
        assertEquals("int", rank("isinstance(x, in", classes).first { it.label == "int" }.insert)
        assertEquals("ValueError", rank("except Val", classes).single().insert)
    }

    private fun rankWithNext(text: String, cursor: Int, items: List<RawItem>) =
        CompletionRanker.rank(items, CompletionContext.analyze(text, cursor))

    @Test
    fun argumentsAreReadFromTheSignature() {
        assertTrue(CompletionRanker.takesArguments("def f(x) -> None"))
        assertFalse(CompletionRanker.takesArguments("def f() -> None"))
        assertFalse(CompletionRanker.takesArguments("bound method A.f(self) -> None"))
        assertFalse(CompletionRanker.takesArguments("def f(self, /) -> int"))
        assertTrue(CompletionRanker.takesArguments("Overload[(width: SupportsIndex, /) -> str, () -> str]"))
        assertTrue(CompletionRanker.takesArguments(null))   // unknown: cursor inside is safer
    }

    @Test
    fun badgesSayWhatTheNameIs() {
        val got = rank("item = 1\ni", keywordsAndNames).associateBy { it.label }
        assertEquals(CompletionRanker.Badge.Variable, got.getValue("item").badge)
        assertEquals(CompletionRanker.Badge.Keyword, got.getValue("if").badge)
        assertEquals(CompletionRanker.Badge.Function, got.getValue("input").badge)
        assertEquals(CompletionRanker.Badge.Class, got.getValue("int").badge)
    }
}
