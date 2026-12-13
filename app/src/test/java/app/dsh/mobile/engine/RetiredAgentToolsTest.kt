package app.dsh.mobile.engine

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class RetiredAgentToolsTest {
    private fun withRoot(test: (File, File) -> Unit) {
        val root = Files.createTempDirectory("retired-agent-tools-").toFile()
        try {
            test(File(root, "usr").apply { mkdirs() }, File(root, "home").apply { mkdirs() })
        } finally { root.deleteRecursively() }
    }

    @Test fun `known deployed gate is removed and cleanup is repeatable`() = withRoot { prefix, home ->
        val legacy = RetiredAgentToolsTest::class.java.getResource("/retired/say.fixture")!!.readText()
        val say = File(prefix, "bin/say").apply {
            parentFile!!.mkdirs()
            writeText(legacy.replace("@DSH_BASH@", "${prefix.absolutePath}/bin/bash")
                .replace("@DSH_LIBDIR@", "${prefix.absolutePath}/lib"))
        }
        RetiredAgentTools.removeOwnedFiles(prefix, home)
        assertFalse(say.exists())
        RetiredAgentTools.removeOwnedFiles(prefix, home)
        assertFalse(say.exists())
    }

    @Test fun `unrelated replacements and neighboring files survive cleanup`() = withRoot { prefix, home ->
        val say = File(prefix, "bin/say").apply { parentFile!!.mkdirs(); writeText("user speech tool") }
        val proxy = File(home, "tools/lan-web-proxy.mjs").apply { parentFile!!.mkdirs(); writeText("user proxy") }
        val note = File(home, "docs/notes.md").apply { parentFile!!.mkdirs(); writeText("keep") }
        RetiredAgentTools.removeOwnedFiles(prefix, home)
        assertEquals("user speech tool", say.readText())
        assertEquals("user proxy", proxy.readText())
        assertEquals("keep", note.readText())
    }

    @Test fun `direct and parent symlinks are preserved`() = withRoot { prefix, home ->
        val external = Files.createTempDirectory("retired-tools-external-").toFile()
        try {
            val file = File(external, "lan-web-proxy.mjs").apply { writeText(RetiredAgentToolsTest::class.java.getResource("/retired/say.fixture")!!.readText()) }
            val original = file.readText()
            Files.createSymbolicLink(File(home, "tools").toPath(), external.toPath())
            File(prefix, "bin").mkdirs()
            val say = File(prefix, "bin/say")
            Files.createSymbolicLink(say.toPath(), file.toPath())
            RetiredAgentTools.removeOwnedFiles(prefix, home)
            assertTrue(Files.isSymbolicLink(say.toPath()))
            assertTrue(Files.isSymbolicLink(File(home, "tools").toPath()))
            assertEquals(original, file.readText())
        } finally { external.deleteRecursively() }
    }
}
