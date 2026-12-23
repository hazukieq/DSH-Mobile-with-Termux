package app.dsh.mobile.engine

import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReasoningPatchTest {
    @Test fun bundledReasoningPatchesApplyOnce() {
        val zip = File("src/main/assets/engine-dsh-aarch64.zip")
        assumeTrue("requires packaged engine", zip.isFile)
        val root = File("build/tmp/reasoning-test")
        val modules = mapOf("dsh-agent-loop" to "androidFastMode", "dsh-llm-deepseek" to
            """connection.defaults.reasoningEffort === undefined && model === "deepseek-flash"""")
        ZipFile(zip).use { archive ->
            val files = modules.map { (module, marker) ->
                val path = "lib/node_modules/@deepseek-ai/$module/lib/index.js"
                val file = File(root, path)
                requireNotNull(file.parentFile).mkdirs()
                archive.getInputStream(archive.getEntry(path)).use { file.writeBytes(it.readBytes()) }
                file to marker
            }
            AndroidOverlay.patchReasoning(root)
            val patched = files.map { (file, marker) ->
                file.readText().also { assertTrue("missing $marker", marker in it) }
            }
            AndroidOverlay.patchReasoning(root)
            assertEquals(patched, files.map { it.first.readText() })
        }
    }
}
