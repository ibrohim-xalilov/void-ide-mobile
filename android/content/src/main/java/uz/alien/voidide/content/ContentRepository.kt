package uz.alien.voidide.content

import android.content.res.AssetManager

/**
 * The app's content, in the user's [language] when there is a folder for it, else English.
 * Reads assets: call it off the main thread.
 */
class ContentRepository(private val assets: AssetManager, private val language: String) {

    /** The project templates, in their order. */
    fun templates(): List<ProjectTemplate> {
        val dir = templatesDir()
        return assets.list(dir).orEmpty()
            .mapNotNull { id ->
                runCatching { ProjectTemplate.parse(id, read("$dir/$id/$TEMPLATE_JSON")) }.getOrNull()
            }
            .sortedBy { it.order }
    }

    /** [template]'s files: path in the project -> text. */
    fun files(template: ProjectTemplate): Map<String, String> {
        val dir = "${templatesDir()}/${template.id}"
        return template.files.mapValues { (_, asset) -> read("$dir/$asset") }
    }

    private fun templatesDir(): String {
        val wanted = "$ROOT/$language/$TEMPLATES"
        return if (assets.list(wanted).isNullOrEmpty()) "$ROOT/$FALLBACK/$TEMPLATES" else wanted
    }

    private fun read(path: String): String = assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) }

    companion object {
        const val ROOT = "content"
        const val FALLBACK = "en"
        const val TEMPLATES = "templates"
        const val TEMPLATE_JSON = "template.json"
    }
}
