package dev.malian.core

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class JavaRuntimeTest {
    private fun zipOf(file: File, entries: Map<String, String>) {
        ZipOutputStream(file.outputStream()).use { zos ->
            entries.forEach { (name, text) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(text.toByteArray())
                zos.closeEntry()
            }
        }
    }

    @Test
    fun extractsNestedFilesAndMarksBinExecutable() {
        val dir = createTempDirectory("jre").toFile()
        val zip = File(dir, "jre.zip")
        zipOf(zip, mapOf("jre/bin/java" to "x", "jre/lib/libjli.so" to "y"))
        val out = File(dir, "out")
        extractZip(zip, out)
        assertEquals("y", File(out, "jre/lib/libjli.so").readText())
        assertTrue(File(out, "jre/bin/java").canExecute())
        dir.deleteRecursively()
    }

    @Test
    fun rejectsZipSlip() {
        val dir = createTempDirectory("jre").toFile()
        val zip = File(dir, "evil.zip")
        zipOf(zip, mapOf("../escape.txt" to "bad"))
        assertFailsWith<IOException> { extractZip(zip, File(dir, "out")) }
        assertTrue(!File(dir, "escape.txt").exists())
        dir.deleteRecursively()
    }

    @Test
    fun jvmCommandPutsClasspathBeforeMainClass() {
        val args = JvmCommand.launch(
            mainClass = "net.minecraft.client.main.Main",
            classpath = listOf("a.jar", "b.jar"),
            jvmArgs = listOf("-Xmx2048M"),
            appArgs = listOf("--version", "x"),
        )
        assertEquals(
            listOf("java", "-Xmx2048M", "-cp", "a.jar:b.jar", "net.minecraft.client.main.Main", "--version", "x"),
            args,
        )
        assertEquals(listOf("java", "-version"), JvmCommand.versionCheck())
    }
}
