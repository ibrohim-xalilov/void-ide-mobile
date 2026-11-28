package uz.alien.voidide.pytools

import org.junit.Assert.assertEquals
import org.junit.Test
import uz.alien.voidide.editor.assist.lspOffset

/** The text handling around ty: positions, prefixes, signatures (applying a suggestion: editor-core). */
class TyClientTextTest {

    @Test
    fun libraryTheCompletionLooksInto() {
        fun at(code: String) = TyClient.libraryAt(code, code.length)
        assertEquals("sqlalchemy", at("from sqlalchemy import create_en"))
        assertEquals("sqlalchemy.orm", at("x = 1\nfrom sqlalchemy.orm import Sess"))
        assertEquals("fastapi", at("from fastapi import FastAPI, Ht"))
        assertEquals("uvicorn", at("import uvicorn\nuvicorn.ru"))
        assertEquals("os.path", at("import os, sys\nos.path.jo"))
        // Not a module: an object's attributes, a name never imported, plain code.
        assertEquals(null, at("from fastapi import FastAPI\napp = FastAPI()\napp.ge"))
        assertEquals(null, at("oscar = 1\nos.pa"))
        assertEquals(null, at("pri"))
        assertEquals(null, at("from sqla"))
    }

    @Test
    fun signatureHelpWithOffsetsOrStrings() {
        val withOffsets = org.json.JSONObject("""
            {"signatures":[{"label":"range(start: int, stop: int, step: int = 1)",
              "parameters":[{"label":[6,16]},{"label":[18,27]},{"label":[29,42]}],"activeParameter":1}],
             "activeSignature":0}
        """)
        val sig = TyClient.parseSignature(withOffsets)!!
        assertEquals("range(start: int, stop: int, step: int = 1)", sig.label)
        assertEquals("stop: int", sig.label.substring(sig.parameters[1]))
        assertEquals(1, sig.active)
        // Labels as strings, the active parameter on the help itself, the second signature.
        val withStrings = org.json.JSONObject("""
            {"signatures":[{"label":"f()"},{"label":"f(a, b)","parameters":[{"label":"a"},{"label":"b"}]}],
             "activeSignature":1,"activeParameter":1}
        """)
        val s2 = TyClient.parseSignature(withStrings)!!
        assertEquals("b", s2.label.substring(s2.parameters[s2.active!!]))
        // range(1, |: ty marks the first overload, the second has room for parameter 2.
        val overloads = org.json.JSONObject("""
            {"signatures":[{"label":"(stop)","parameters":[{"label":"stop"}]},
                           {"label":"(start, stop, step=1)","parameters":[{"label":"start"},{"label":"stop"},{"label":"step=1"}]}],
             "activeSignature":0,"activeParameter":1}
        """)
        val s3 = TyClient.parseSignature(overloads)!!
        assertEquals("(start, stop, step=1)", s3.label)
        assertEquals("stop", s3.label.substring(s3.parameters[s3.active!!]))
        assertEquals(null, TyClient.parseSignature(org.json.JSONObject("""{"signatures":[]}""")))
        assertEquals(null, TyClient.parseSignature(org.json.JSONObject.NULL))
    }

    @Test
    fun argumentIndexCountsCommasOfTheCallItself() {
        fun at(code: String) = TyClient.argumentIndex(code, code.length)
        assertEquals(0, at("range("))
        assertEquals(1, at("range(1, "))
        assertEquals(2, at("range(1, len(x, y), "))          // commas inside an inner call do not count
        assertEquals(1, at("print(\"a, b\", "))               // nor inside a string
        assertEquals(2, at("f([1, 2], {3: 4}, "))             // nor inside a list or a dict
        assertEquals(null, at("x = 1"))
        assertEquals(null, at("[1, 2"))                       // in a list, not a call
        assertEquals(1, at("print(\n  a,\n  "))               // arguments on their own lines
    }

    @Test
    fun placeKeyIsTheLineUpToTheWord() {
        fun at(code: String) = TyClient.placeKey(code, code.length)
        assertEquals("app.", at("x = 1\napp.g"))
        assertEquals(at("x = 1\napp.g"), at("x = 1\napp.ge"))   // same place while typing
        assertEquals("  print(", at("if x:\n  print(so"))
        assertEquals("", at("pri"))
        assertEquals("os.", at("os."))
    }

    @Test
    fun positionsAndOffsetsRoundTrip() {
        val text = "import os\nos.pa\n\nx"
        assertEquals(1 to 5, TyClient.position(text, 15))
        assertEquals(15, lspOffset(text, 1, 5))
        assertEquals(3 to 0, TyClient.position(text, text.length - 1))
        assertEquals(text.length, lspOffset(text, 9, 0))   // past the end: clamped
    }
}
