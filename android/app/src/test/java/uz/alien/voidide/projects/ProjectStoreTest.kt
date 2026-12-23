package uz.alien.voidide.projects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectStoreTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun store() = ProjectStore(tmp.root)

    @Test
    fun createListAndOrderByLastOpened() {
        val s = store()
        val a = s.create("First")
        Thread.sleep(5)
        val b = s.create("Second")
        assertEquals(listOf("Second", "First"), s.list().map { it.name })
        Thread.sleep(5)
        s.touch(a)
        assertEquals("First", s.list().first().name)
        assertEquals(ProjectStore.DEFAULT_MAIN, s.read(b, "main.py"))
    }

    @Test
    fun aSampleOpensAsOneDraftUntilItChanges() {
        val s = store()
        val files = mapOf("main.py" to "print(1)\n")
        val first = s.openSample("nanogame/stars", "Stars", files)
        s.write(first, "best.txt", "9")   // the program wrote a file
        val again = s.openSample("nanogame/stars", "Stars", files)
        // The same folder, as the sample came, and not one of the learner's projects
        assertEquals(first.id, again.id)
        assertFalse(s.exists(again, "best.txt"))
        assertEquals("print(1)\n", s.read(again, "main.py"))
        assertTrue(s.list().isEmpty())
        // Changed: kept as a project of its own; the next opening is a new draft
        s.create("Stars")
        val kept = s.keep(again)
        assertEquals(null, kept.sample)
        assertEquals("Stars (2)", kept.name)
        assertEquals(listOf("Stars", "Stars (2)"), s.list().map { it.name }.sorted())
        val fresh = s.openSample("nanogame/stars", "Stars", files)
        assertTrue(fresh.id != kept.id)
        assertEquals(2, s.list().size)
    }

    @Test
    fun foldersWithoutMetadataAreNotProjects() {
        File(tmp.root, "scratch").mkdirs()   // the old single-project folder
        assertTrue(store().list().isEmpty())
    }

    @Test
    fun namesStayUnique() {
        val s = store()
        s.create("Hello")
        assertEquals("Hello (2)", s.create("Hello").name)
        assertEquals("Hello (3)", s.create("Hello").name)
        // Renaming to a taken name: the next free one (its own old name counts as free).
        val p = s.list().first { it.name == "Hello (3)" }
        assertEquals("Hello (3)", s.rename(p, "Hello").name)
        val q = s.list().first { it.name == "Hello (2)" }
        assertEquals("Fresh", s.rename(q, "Fresh").name)
    }

    @Test
    fun foldersBecomePackages() {
        val s = store()
        val p = s.create("Web")
        s.createFolder(p, "app")
        assertTrue(s.exists(p, "app/__init__.py"))
        // A Python file in new nested folders: each new folder is a package.
        s.createFile(p, "app/routers/users.py", "x = 1\n")
        assertTrue(s.exists(p, "app/routers/__init__.py"))
        // Other files do not create __init__.py.
        s.createFile(p, "static/style.css")
        assertFalse(s.exists(p, "static/__init__.py"))
    }

    @Test
    fun treeShowsFoldersFirstMainOnTopAndHidesToolFiles() {
        val s = store()
        val p = s.create("T", mapOf("main.py" to "", "b.py" to "", ".env" to "K=1", "ty.toml" to "", "data.db" to ""))
        s.createFolder(p, "app")
        s.createFile(p, "app/models.py")
        File(p.dir, "__pycache__").mkdirs()
        val tree = s.tree(p)
        assertEquals(listOf("app", "app/__init__.py", "app/models.py", "main.py", ".env", "b.py", "data.db"), tree.map { it.path })
        assertEquals(1, tree.first { it.path == "app/models.py" }.depth)
        assertFalse(tree.first { it.path == "data.db" }.isText)
        assertTrue(tree.first { it.path == ".env" }.isText)
    }

    @Test
    fun renameAndDelete() {
        val s = store()
        val p = s.create("R")
        s.createFile(p, "app/a.py", "A")
        assertEquals("app/b.py", s.renamePath(p, "app/a.py", "b.py"))
        assertEquals("A", s.read(p, "app/b.py"))
        assertEquals("lib", s.renamePath(p, "app", "lib"))
        assertTrue(s.exists(p, "lib/b.py"))
        s.deletePath(p, "lib")
        assertFalse(s.exists(p, "lib"))
        s.delete(p)
        assertTrue(s.list().isEmpty())
    }

    @Test
    fun pathsCannotLeaveTheProject() {
        val s = store()
        val p = s.create("X")
        assertThrows(IllegalArgumentException::class.java) { s.read(p, "../secret.txt") }
        assertThrows(IllegalArgumentException::class.java) { s.createFile(p, "a/../../b.py") }
        assertThrows(IllegalArgumentException::class.java) { s.renamePath(p, "main.py", "../x.py") }
        assertThrows(IllegalArgumentException::class.java) { s.createFile(p, "main.py") }   // exists
        assertEquals("app/x.py", ProjectStore.normalize("/app//x.py"))
        assertEquals("app/x.py", ProjectStore.normalize("app\\x.py"))
    }
}
