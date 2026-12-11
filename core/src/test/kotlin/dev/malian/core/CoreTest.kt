package dev.malian.core

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val linuxArm = Platform("linux", "arm64")

class RulesTest {
    @Test
    fun missingRulesAllow() {
        assertTrue(Rules.allowed(null, linuxArm))
    }

    @Test
    fun osRuleMatchesLinuxOnly() {
        assertTrue(Rules.allowed(listOf(Rule("allow", OsRule(name = "linux"))), linuxArm))
        assertFalse(Rules.allowed(listOf(Rule("allow", OsRule(name = "osx"))), linuxArm))
    }

    @Test
    fun laterRuleOverridesEarlier() {
        val rules = listOf(Rule("allow"), Rule("disallow", OsRule(name = "linux")))
        assertFalse(Rules.allowed(rules, linuxArm))
    }

    @Test
    fun archRuleIsChecked() {
        assertFalse(Rules.allowed(listOf(Rule("allow", OsRule(name = "linux", arch = "x86"))), linuxArm))
    }

    @Test
    fun featureRuleNeverApplies() {
        assertFalse(Rules.allowed(listOf(Rule("allow", features = mapOf("is_demo_user" to true))), linuxArm))
    }
}

class NetTest {
    @Test
    fun sha1MatchesKnownVector() {
        val f = File.createTempFile("sha", ".txt")
        f.writeText("abc")
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", Net.sha1(f))
        f.delete()
    }
}

class MavenPathTest {
    @Test
    fun classifierIsAppendedToFileName() {
        assertEquals(
            "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar",
            mavenPath("org.lwjgl:lwjgl:3.3.3:natives-linux"),
        )
    }
}

class MalianCoreTest {
    private fun newRoot(): File = Files.createTempDirectory("malian-test").toFile()

    private fun fakeInstall(core: MalianCore, id: String) {
        val dir = core.dirs.versionDir(id)
        dir.mkdirs()
        File(dir, ".complete").writeText(id)
    }

    @Test
    fun instanceLifecycleWorks() {
        val root = newRoot()
        runBlocking {
            val core = MalianCore(GameDirs(root), linuxArm)
            fakeInstall(core, "1.21.4")

            val created = core.createInstance("  Survival  ", "1.21.4")
            assertEquals("Survival", created.name)
            assertEquals(1, core.listInstances().size)
            assertTrue(core.dirs.instanceDir(created.id).isDirectory)

            core.renameInstance(created.id, "Creative")
            assertEquals("Creative", core.listInstances().single().name)

            core.deleteInstance(created.id)
            assertTrue(core.listInstances().isEmpty())
            assertFalse(core.dirs.instanceDir(created.id).exists())
        }
        root.deleteRecursively()
    }

    @Test
    fun instancesAndSettingsPersistAcrossCoreInstances() {
        val root = newRoot()
        runBlocking {
            val first = MalianCore(GameDirs(root), linuxArm)
            fakeInstall(first, "1.20.1")
            first.createInstance("Main", "1.20.1")
            first.setShowSnapshots(true)

            val second = MalianCore(GameDirs(root), linuxArm)
            assertEquals(listOf("Main"), second.listInstances().map { it.name })
            assertTrue(second.settings().showSnapshots)
        }
        root.deleteRecursively()
    }

    @Test
    fun cannotCreateInstanceFromUninstalledVersion() {
        val root = newRoot()
        runBlocking {
            val core = MalianCore(GameDirs(root), linuxArm)
            assertFailsWith<IllegalArgumentException> { core.createInstance("A", "1.0") }
        }
        root.deleteRecursively()
    }

    @Test
    fun blankNameIsRejected() {
        val root = newRoot()
        runBlocking {
            val core = MalianCore(GameDirs(root), linuxArm)
            fakeInstall(core, "1.21.4")
            assertFailsWith<IllegalArgumentException> { core.createInstance("   ", "1.21.4") }
        }
        root.deleteRecursively()
    }

    @Test
    fun installedVersionsAreListedOnlyWhenComplete() {
        val root = newRoot()
        val core = MalianCore(GameDirs(root), linuxArm)
        fakeInstall(core, "1.21.4")
        core.dirs.versionDir("1.21.5").mkdirs() // thư mục dở dang, chưa có marker
        assertEquals(listOf("1.21.4"), core.installedVersionIds())
        root.deleteRecursively()
    }
}
