package uz.alien.voidide.content

import android.content.res.AssetManager

/**
 * The app's content, in the user's [language] when there is a folder for it, else English.
 * Reads assets: call it off the main thread.
 */
class ContentRepository(private val assets: AssetManager, private val language: String) {

    /** The project templates, in their order. */
    fun templates(): List<ProjectTemplate> = list(TEMPLATES, TEMPLATE_JSON)

    /**
     * The samples: finished programs to open, run and change (Samples tab), in collections
     * (nanogame's games, ...). A collection is `content/<language>/samples/<collection>/` with its
     * collection.json; each sample a project template in its own folder there, with sample.json.
     */
    fun sampleCollections(): List<SampleCollection> {
        val dir = dir(SAMPLES)
        return assets.list(dir).orEmpty()
            .mapNotNull { id ->
                runCatching {
                    val samples = list("$SAMPLES/$id", SAMPLE_JSON)
                    SampleCollection.parse(id, read("$dir/$id/$COLLECTION_JSON"), samples).takeIf { samples.isNotEmpty() }
                }.getOrNull()
            }
            .sortedBy { it.order }
    }

    /** The lessons of the Learn tab, in their order (`content/<language>/learn/<id>/`). */
    fun lessons(): List<Lesson> {
        val dir = dir(LEARN)
        return assets.list(dir).orEmpty()
            .mapNotNull { id -> runCatching { Lesson.parse(id, read("$dir/$id/$LESSON_JSON")) }.getOrNull() }
            .sortedBy { it.order }
    }

    /** One of [lesson]'s files: lesson.md, or a program its steps run. */
    fun lessonFile(lesson: Lesson, name: String): String = read("${dir(LEARN)}/${lesson.id}/$name")

    /** [template]'s files: path in the project -> text. */
    fun files(template: ProjectTemplate): Map<String, String> {
        val dir = "${dir(template.folder)}/${template.id}"
        return template.files.mapValues { (_, asset) -> read("$dir/$asset") }
    }

    private fun list(folder: String, json: String): List<ProjectTemplate> {
        val dir = dir(folder)
        return assets.list(dir).orEmpty()
            .mapNotNull { id ->
                runCatching { ProjectTemplate.parse(id, read("$dir/$id/$json"), folder) }.getOrNull()
            }
            .sortedBy { it.order }
    }

    private fun dir(folder: String): String {
        val wanted = "$ROOT/$language/$folder"
        return if (assets.list(wanted).isNullOrEmpty()) "$ROOT/$FALLBACK/$folder" else wanted
    }

    private fun read(path: String): String = assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) }

    companion object {
        const val ROOT = "content"
        const val FALLBACK = "en"
        const val TEMPLATES = "templates"
        const val TEMPLATE_JSON = "template.json"
        const val SAMPLES = "samples"
        const val SAMPLE_JSON = "sample.json"
        const val COLLECTION_JSON = "collection.json"
        const val LEARN = "learn"
        const val LESSON_JSON = "lesson.json"
        const val LESSON_TEXT = "lesson.md"
    }
}
