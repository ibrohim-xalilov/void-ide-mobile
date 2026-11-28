package uz.alien.voidide.projects

import java.io.File
import java.util.Properties
import java.util.UUID

/**
 * The learner's projects: one folder each under [root], with any files and
 * sub-folders (packages get an `__init__.py`). Plain Kotlin and java.io, so it
 * is unit-tested on the JVM.
 *
 * A folder is a project only if it has `.void/project.properties` (name,
 * dates); anything else under [root] is ignored. Paths given to the file
 * methods are relative ("app/models.py") and can never leave the project.
 * What it refuses comes as a [ProjectException]: the app says why in words.
 */
class ProjectStore(private val root: File) {

    data class Project(val id: String, val name: String, val dir: File, val createdAt: Long, val openedAt: Long)

    /** One row of the file tree: [path] is relative with "/", [depth] for indentation. */
    data class Node(val path: String, val name: String, val isDir: Boolean, val depth: Int, val isText: Boolean, val size: Long)

    fun list(): List<Project> =
        root.listFiles().orEmpty().mapNotNull(::load).sortedByDescending { it.openedAt }

    fun get(id: String): Project? = load(File(root, id))

    /**
     * A new project named [name] (made unique; [fallbackName] when blank, the app's word for
     * "Project") with [files] (relative path -> text).
     */
    fun create(name: String, files: Map<String, String> = mapOf(MAIN to DEFAULT_MAIN), fallbackName: String = "Project"): Project {
        val id = "p" + UUID.randomUUID().toString().replace("-", "").take(12)
        val dir = File(root, id)
        val now = System.currentTimeMillis()
        val project = Project(id, uniqueName(name.trim().ifEmpty { fallbackName }), dir, now, now)
        save(project)
        for ((path, text) in files) write(project, path, text)
        return project
    }

    fun rename(project: Project, name: String): Project =
        project.copy(name = uniqueName(name.trim().ifEmpty { project.name }, except = project.id)).also(::save)

    fun touch(project: Project): Project = project.copy(openedAt = System.currentTimeMillis()).also(::save)

    fun delete(project: Project) {
        project.dir.deleteRecursively()
    }

    /** "Hello" -> "Hello (2)" if a project is already called "Hello". */
    fun uniqueName(base: String, except: String? = null): String {
        val taken = list().filter { it.id != except }.map { it.name }.toSet()
        if (base !in taken) return base
        var n = 2
        while ("$base ($n)" in taken) n++
        return "$base ($n)"
    }

    // --- Files ---------------------------------------------------------------

    /** Folders first, then files; main.py and .env on top; tool files hidden. */
    fun tree(project: Project): List<Node> {
        val out = ArrayList<Node>()
        fun walk(dir: File, prefix: String, depth: Int) {
            val children = dir.listFiles().orEmpty().filter { it.name !in HIDDEN && !it.name.endsWith(".pyc") }
            val (dirs, files) = children.partition { it.isDirectory }
            for (d in dirs.sortedBy { it.name.lowercase() }) {
                out += Node(prefix + d.name, d.name, true, depth, false, 0)
                walk(d, prefix + d.name + "/", depth + 1)
            }
            for (f in files.sortedWith(compareBy({ fileOrder(it.name) }, { it.name.lowercase() }))) {
                out += Node(prefix + f.name, f.name, false, depth, isText(f.name), f.length())
            }
        }
        walk(project.dir, "", 0)
        return out
    }

    fun exists(project: Project, path: String): Boolean = resolve(project, path).exists()

    fun read(project: Project, path: String): String = resolve(project, path).readText()

    fun write(project: Project, path: String, text: String) {
        val file = resolve(project, path)
        file.parentFile?.mkdirs()
        file.writeText(text)
    }

    /** A new file; new parent folders become packages if it is Python. */
    fun createFile(project: Project, path: String, text: String = ""): String {
        val clean = normalize(path)
        val file = resolve(project, clean)
        if (file.exists()) throw ProjectException(ProjectException.Reason.AlreadyExists, clean)
        makeFolders(project, file.parentFile, packages = clean.endsWith(".py"))
        file.writeText(text)
        return clean
    }

    /** A new folder, with an `__init__.py` so `import folder.module` works. */
    fun createFolder(project: Project, path: String): String {
        val clean = normalize(path)
        val dir = resolve(project, clean)
        if (dir.exists()) throw ProjectException(ProjectException.Reason.AlreadyExists, clean)
        makeFolders(project, dir, packages = true)
        return clean
    }

    /** Renames the last part of [path]; returns the new path. */
    fun renamePath(project: Project, path: String, newName: String): String {
        val name = newName.trim()
        if (name.isEmpty() || '/' in name || '\\' in name || name == "." || name == "..") {
            throw ProjectException(ProjectException.Reason.InvalidName, newName)
        }
        val from = resolve(project, path)
        val newPath = (path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }) + name
        val to = resolve(project, newPath)
        if (to.exists()) throw ProjectException(ProjectException.Reason.AlreadyExists, newPath)
        if (!from.renameTo(to)) throw ProjectException(ProjectException.Reason.RenameFailed, path)
        return newPath
    }

    fun deletePath(project: Project, path: String) {
        val file = resolve(project, path)
        if (file == project.dir.canonicalFile) throw ProjectException(ProjectException.Reason.ProjectFolder, path)
        file.deleteRecursively()
    }

    /** The file for a relative path, refusing anything outside the project. */
    fun resolve(project: Project, path: String): File {
        val base = project.dir.canonicalFile
        val file = File(base, normalize(path)).canonicalFile
        if (file != base && !file.path.startsWith(base.path + File.separator)) {
            throw ProjectException(ProjectException.Reason.OutsideProject, path)
        }
        return file
    }

    private fun makeFolders(project: Project, dir: File?, packages: Boolean) {
        val base = project.dir.canonicalFile
        val chain = generateSequence(dir?.canonicalFile) { it.parentFile }.takeWhile { it != base }.toList().reversed()
        for (d in chain) {
            if (!d.exists()) {
                d.mkdirs()
                if (packages) File(d, "__init__.py").writeText("")
            }
        }
    }

    private fun load(dir: File): Project? {
        val meta = File(dir, META)
        if (!meta.isFile) return null
        val p = Properties().apply { meta.inputStream().use(::load) }
        return Project(
            id = dir.name,
            name = p.getProperty("name") ?: dir.name,
            dir = dir,
            createdAt = p.getProperty("created")?.toLongOrNull() ?: 0,
            openedAt = p.getProperty("opened")?.toLongOrNull() ?: 0,
        )
    }

    private fun save(project: Project) {
        val meta = File(project.dir, META)
        meta.parentFile.mkdirs()
        val p = Properties()
        p.setProperty("name", project.name)
        p.setProperty("created", project.createdAt.toString())
        p.setProperty("opened", project.openedAt.toString())
        meta.outputStream().use { p.store(it, "Void IDE project") }
    }

    companion object {
        const val MAIN = "main.py"
        const val ENV = ".env"
        const val DEFAULT_MAIN = "print(\"Hello!\")\n"
        private const val META = ".void/project.properties"

        /** Tool and cache files the learner does not need to see. */
        private val HIDDEN = setOf(".void", "__pycache__", "ty.toml", ".ruff_cache")

        private val TEXT_EXTENSIONS = setOf(
            "py", "pyi", "txt", "md", "json", "toml", "ini", "cfg", "csv", "html", "css", "js",
            "jsx", "ts", "tsx", "yaml", "yml", "sql", "xml", "svg", "env",
        )

        fun isText(name: String): Boolean =
            name.startsWith(".env") || name.substringAfterLast('.', "").lowercase() in TEXT_EXTENSIONS

        private fun fileOrder(name: String) = when (name) {
            MAIN -> 0
            ENV -> 1
            else -> 2
        }

        /** "app\\models.py", "/app//models.py" -> "app/models.py"; no "..". */
        fun normalize(path: String): String {
            val parts = path.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." }
            if (parts.isEmpty() || ".." in parts) throw ProjectException(ProjectException.Reason.InvalidName, path)
            return parts.joinToString("/")
        }
    }
}
