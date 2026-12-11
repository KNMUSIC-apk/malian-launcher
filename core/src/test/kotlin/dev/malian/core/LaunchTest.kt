package dev.malian.core

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Trong fixture dùng '#' thay cho '$' để tránh nội suy của Kotlin. */
private fun fixture(text: String): String = text.trimIndent().replace('#', '$')

private val VANILLA = fixture(
    """
    {
      "id": "1.21.4",
      "type": "release",
      "mainClass": "net.minecraft.client.main.Main",
      "assetIndex": {"id": "16", "url": "https://example.invalid/16.json", "sha1": "abc", "size": 1, "totalSize": 1},
      "downloads": {"client": {"url": "https://example.invalid/client.jar", "sha1": "abc", "size": 1}},
      "libraries": [
        {"name": "com.example:plain:1.0", "downloads": {"artifact": {"path": "com/example/plain/1.0/plain-1.0.jar", "url": "https://example.invalid/p", "sha1": "abc", "size": 1}}},
        {"name": "org.ow2.asm:asm:9.6", "downloads": {"artifact": {"path": "org/ow2/asm/asm/9.6/asm-9.6.jar", "url": "https://example.invalid/a", "sha1": "abc", "size": 1}}},
        {"name": "org.lwjgl:lwjgl:3.3.3:natives-linux", "downloads": {"artifact": {"path": "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar", "url": "https://example.invalid/n", "sha1": "abc", "size": 1}}},
        {"name": "com.example:mac-only:1.0", "rules": [{"action": "allow", "os": {"name": "osx"}}], "downloads": {"artifact": {"path": "com/example/mac-only/1.0/mac-only-1.0.jar", "url": "https://example.invalid/m", "sha1": "abc", "size": 1}}}
      ],
      "arguments": {
        "game": ["--username", "#{auth_player_name}", "--version", "#{version_name}", {"rules": [{"action": "allow", "features": {"has_custom_resolution": true}}], "value": ["--width", "#{resolution_width}"]}, "--gameDir", "#{game_directory}", "--assetIndex", "#{assets_index_name}", "--uuid", "#{auth_uuid}"],
        "jvm": ["-Djava.library.path=#{natives_directory}", {"rules": [{"action": "allow", "os": {"name": "osx"}}], "value": "-XstartOnFirstThread"}, "-cp", "#{classpath}"]
      }
    }
    """
)

private const val FABRIC_ID = "fabric-loader-0.16.9-1.21.4"

private val FABRIC = fixture(
    """
    {
      "id": "$FABRIC_ID",
      "inheritsFrom": "1.21.4",
      "mainClass": "net.fabricmc.loader.impl.launch.knot.KnotClient",
      "libraries": [
        {"name": "net.fabricmc:fabric-loader:0.16.9", "url": "https://maven.fabricmc.net/"},
        {"name": "org.ow2.asm:asm:9.7", "url": "https://maven.fabricmc.net/"}
      ],
      "arguments": {"game": [], "jvm": []}
    }
    """
)

private fun newDirs(): Pair<GameDirs, File> {
    val root = Files.createTempDirectory("malian-launch").toFile()
    return GameDirs(root) to root
}

private fun write(file: File, text: String = "x") {
    file.parentFile.mkdirs()
    file.writeText(text)
}

private fun populateVanilla(dirs: GameDirs) {
    val vDir = dirs.versionDir("1.21.4")
    write(File(vDir, "1.21.4.json"), VANILLA)
    write(File(vDir, "1.21.4.jar"))
    write(File(dirs.libraries, "com/example/plain/1.0/plain-1.0.jar"))
    write(File(dirs.libraries, "org/ow2/asm/asm/9.6/asm-9.6.jar"))
}

class LaunchTest {
    private val linux = Platform("linux", "arm64")

    @Test
    fun vanillaArgumentsFollowRulesAndFillPlaceholders() {
        val (dirs, root) = newDirs()
        populateVanilla(dirs)
        val gameDir = File(root, "instances/abc")
        val args = LaunchPlanner(dirs, linux)
            .buildArguments("1.21.4", gameDir, "Steve", OfflineAccounts.uuidFor("Steve"))

        val classpath = args[args.indexOf("-cp") + 1]
        assertTrue(classpath.contains("plain-1.0.jar"))
        assertTrue(classpath.contains("1.21.4.jar"))
        assertFalse(classpath.contains("lwjgl"), "thư viện native không được nằm trên classpath")
        assertFalse(classpath.contains("mac-only"), "thư viện chỉ cho macOS không được có mặt")
        assertEquals("Steve", args[args.indexOf("--username") + 1])
        assertTrue(args.contains("net.minecraft.client.main.Main"))
        assertFalse(args.any { it.contains("#{") || it.contains("\${") }, "còn placeholder chưa thay")
        assertFalse(args.contains("-XstartOnFirstThread"))
        assertFalse(args.contains("--width"), "tham số cần tính năng tắt phải bị bỏ")
        assertTrue(args.contains("-Djava.library.path=" + File(dirs.versionDir("1.21.4"), "natives").absolutePath))
        root.deleteRecursively()
    }

    @Test
    fun missingLibraryFailsWithClearError() {
        val (dirs, root) = newDirs()
        populateVanilla(dirs)
        File(dirs.libraries, "com/example/plain/1.0/plain-1.0.jar").delete()
        assertFailsWith<IllegalStateException> {
            LaunchPlanner(dirs, linux).buildArguments("1.21.4", File(root, "g"), "Steve", "u")
        }
        root.deleteRecursively()
    }

    @Test
    fun fabricProfileInheritsAndReplacesDuplicateLibraries() {
        val (dirs, root) = newDirs()
        populateVanilla(dirs)
        write(File(dirs.versionDir(FABRIC_ID), "$FABRIC_ID.json"), FABRIC)
        write(File(dirs.libraries, "net/fabricmc/fabric-loader/0.16.9/fabric-loader-0.16.9.jar"))
        write(File(dirs.libraries, "org/ow2/asm/asm/9.7/asm-9.7.jar"))

        val resolved = VersionResolver(dirs).resolve(FABRIC_ID)
        assertEquals("net.fabricmc.loader.impl.launch.knot.KnotClient", resolved.meta.mainClass)

        val args = LaunchPlanner(dirs, linux).buildArguments(FABRIC_ID, File(root, "g"), "Steve", "u")
        val classpath = args[args.indexOf("-cp") + 1]
        assertTrue(classpath.contains("fabric-loader-0.16.9.jar"))
        assertTrue(classpath.contains("asm-9.7.jar"))
        assertFalse(classpath.contains("asm-9.6.jar"), "thư viện trùng phải lấy bản của loader")
        assertTrue(classpath.contains("1.21.4.jar"), "client gốc phải nằm trên classpath")
        root.deleteRecursively()
    }

    @Test
    fun nativeExtractorKeepsOnlySharedLibraries() {
        val root = Files.createTempDirectory("natives").toFile()
        val jar = File(root, "natives.jar")
        ZipOutputStream(jar.outputStream()).use { zip ->
            val files = listOf(
                "META-INF/MANIFEST.MF" to "m",
                "liblwjgl.so" to "a",
                "readme.txt" to "r",
                "sub/libglfw.so" to "b",
            )
            for ((name, body) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        val out = File(root, "out")
        NativeExtractor.extract(jar, out)
        assertEquals(setOf("liblwjgl.so", "libglfw.so"), out.list()!!.toSet())
        root.deleteRecursively()
    }

    @Test
    fun offlineAccountRulesAndUuid() {
        assertTrue(OfflineAccounts.isValidName("Steve_01"))
        assertFalse(OfflineAccounts.isValidName("ab"))
        assertFalse(OfflineAccounts.isValidName("bad name"))
        assertFalse(OfflineAccounts.isValidName("a".repeat(17)))
        val uuid = OfflineAccounts.uuidFor("Steve")
        assertEquals(uuid, OfflineAccounts.uuidFor("Steve"))
        assertEquals('3', uuid[14], "UUID offline là phiên bản 3")
    }

    @Test
    fun loaderPicksStableThenNewest() {
        val items = listOf(
            LoaderListItem(LoaderInfo("0.17.0", stable = false)),
            LoaderListItem(LoaderInfo("0.16.9", stable = true)),
        )
        assertEquals("0.16.9", pickLoaderVersion(items))
        assertEquals("0.17.0", pickLoaderVersion(listOf(LoaderListItem(LoaderInfo("0.17.0")))))
        assertNotNull(pickLoaderVersion(items))
    }
}
