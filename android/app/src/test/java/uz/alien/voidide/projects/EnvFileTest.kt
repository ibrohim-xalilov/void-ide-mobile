package uz.alien.voidide.projects

import org.junit.Assert.assertEquals
import org.junit.Test

class EnvFileTest {

    @Test
    fun commonForms() {
        val env = EnvFile.parse(
            """
            # Telegram
            BOT_TOKEN=123:abc
            export DB_URL=sqlite:///app.db
            NAME="Ann Lee"
            QUOTE='it # is not a comment'
            DEBUG=true  # comment
            EMPTY=
            spaced = value
            """.trimIndent()
        )
        assertEquals("123:abc", env["BOT_TOKEN"])
        assertEquals("sqlite:///app.db", env["DB_URL"])
        assertEquals("Ann Lee", env["NAME"])
        assertEquals("it # is not a comment", env["QUOTE"])
        assertEquals("true", env["DEBUG"])
        assertEquals("", env["EMPTY"])
        assertEquals("value", env["spaced"])
    }

    @Test
    fun ignoresWhatIsNotAnAssignment() {
        val env = EnvFile.parse("just text\n=nokey\n1BAD=x\nGOOD=1\n")
        assertEquals(mapOf("GOOD" to "1"), env)
    }

    @Test
    fun escapesInDoubleQuotes() {
        assertEquals("a\nb", EnvFile.parse("K=\"a\\nb\"")["K"])
    }
}
