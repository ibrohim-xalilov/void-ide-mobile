package uz.alien.voidide.projects

/**
 * Reads a `.env` file the way python-dotenv does for the common cases, so the
 * runner can put the values into `os.environ` before the program starts
 * (then `os.getenv`, `load_dotenv()` and pydantic-settings all agree).
 */
object EnvFile {

    private val KEY = Regex("""[A-Za-z_][A-Za-z0-9_]*""")

    /**
     * `KEY=value`, `export KEY=value`, `KEY="quoted # not a comment"`,
     * `KEY='single'`, `KEY=value  # comment`; blank lines and `# comments`
     * are skipped, and so are lines that are not assignments.
     */
    fun parse(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in text.lines()) {
            val line = raw.trim().removePrefix("export ").trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            if (!KEY.matches(key)) continue
            out[key] = value(line.substring(eq + 1).trim())
        }
        return out
    }

    private fun value(v: String): String {
        if (v.length >= 2 && v[0] == '"' && v.last() == '"') {
            return v.substring(1, v.length - 1).replace("\\n", "\n").replace("\\\"", "\"")
        }
        if (v.length >= 2 && v[0] == '\'' && v.last() == '\'') return v.substring(1, v.length - 1)
        // Unquoted: " #" starts a comment.
        val hash = v.indexOf(" #")
        return (if (hash >= 0) v.substring(0, hash) else v).trim()
    }
}
