package app.dsh.mobile.engine

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** Remove known app-owned legacy files without following links or deleting user replacements. */
internal object RetiredAgentTools {
    private val hashes = mapOf(
        "tools/lan-web-proxy.mjs" to "fdb3c4f3be5576c991eeca4b32bccd67cd6ba635dab45683598e44fece31d7f1",
        "docs/LAN_WEBUI.md" to "3c44b05679e96ea7404a1fbfa257e39ff8b9dd2cd4e33a47fc8e3685adece407",
        "docs/LAN_WEBUI.en.md" to "256663d97b5a2c189f35a985366b1eb3dc6bafd3a1e596c889b0405591e8251c",
    )
    private const val SAY_SHA = "2d8c323ea43232af339d2b28436928563bb2f853b60449ac8d766cdf8c46b60c"

    fun removeOwnedFiles(prefix: File, home: File) {
        hashes.forEach { (relative, sha) -> removeIfOwned(home, relative, sha) }
        removeIfOwned(prefix, "bin/say", SAY_SHA) { text ->
            listOf(prefix.absolutePath, "/data/data/com.termux/files/usr", "/data/user/0/com.termux/files/usr")
                .fold(text) { value, root -> value.replace("$root/bin/bash", "@DSH_BASH@")
                    .replace("$root/lib", "@DSH_LIBDIR@") }
        }
    }

    private fun removeIfOwned(root: File, relative: String, expected: String, normalize: (String) -> String = { it }) {
        runCatching {
            var file = root
            if (Files.isSymbolicLink(file.toPath())) return
            relative.split('/').forEach { part ->
                file = File(file, part)
                if (Files.isSymbolicLink(file.toPath())) return
            }
            if (!file.isFile || file.length() > 128 * 1024) return
            val bytes = normalize(file.readText()).toByteArray(Charsets.UTF_8)
            val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            if (actual == expected) file.delete()
        }
    }
}
