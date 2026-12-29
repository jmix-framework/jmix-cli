package io.jmix.cli.trial

import com.sun.net.httpserver.HttpServer
import io.jmix.generator.FakeServer
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.assertTimeoutPreemptively
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TrialArchiveTest {

    @Test
    fun `unpacking limits the total bytes across entries and cleans staging on failure`() {
        val out = dir.resolve("work")
        val archive = trialZip("$TRIAL_ROOT/part1" to "x".repeat(600), "$TRIAL_ROOT/part2" to "x".repeat(600))
        val error = assertThrows<IOException> { TrialArchive.unpack(archive, out, maxBytes = 1024) }
        assertEquals("the unpacked archive is too large", error.message)
        assertTrue(Files.list(out).use { it.findAny().isEmpty })
        assertEquals(listOf(out.resolve(root)), TrialArchive.unpack(archive, out, maxBytes = 8192))
    }

    @Test
    fun `directory entries cannot bypass the unpacking byte limit`() {
        val archive = trialZip("$TRIAL_ROOT/extra/" to "x".repeat(4096))
        val out = dir.resolve("work")
        val error = assertThrows<IOException> { TrialArchive.unpack(archive, out, maxBytes = 1024) }
        assertEquals("an archive directory entry contains data", error.message)
        assertTrue(Files.list(out).use { it.findAny().isEmpty })
    }

    @Test
    fun `a zip without its directory is rejected before publishing projects`() {
        val archive = trialZip()
        val bytes = Files.readAllBytes(archive)
        val directory = bytes.indices.first { i -> i + 3 < bytes.size && bytes[i] == 0x50.toByte() &&
            bytes[i + 1] == 0x4b.toByte() && bytes[i + 2] == 1.toByte() && bytes[i + 3] == 2.toByte() }
        Files.write(archive, bytes.copyOf(directory))
        val out = dir.resolve("work")
        assertThrows<IOException> { TrialArchive.unpack(archive, out) }
        assertTrue(!Files.exists(out) || Files.list(out).use { it.findAny().isEmpty })
    }

    @TempDir
    lateinit var dir: Path

    private val root = TRIAL_ROOT
    private fun trialZip(vararg extra: Pair<String, String>) = writeTrialZip(dir.resolve("trial.zip"), *extra)

    @Test
    fun `download sends no credentials and keeps the archive`() {
        val bytes = Files.readAllBytes(trialZip())
        FakeServer().use { server ->
            server.on("GET", "/t.zip") { FakeServer.Response(200, bytes, mapOf("Content-Type" to "application/zip")) }
            val target = dir.resolve("download.zip")
            TrialArchive.download("${server.url}/t.zip", target, { _, _ -> })
            assertArrayEquals(bytes, Files.readAllBytes(target))
            assertNull(server.requests.single().headers.getFirst("Authorization"))
        }
    }

    @Test
    fun `downloads follow archive redirects without credentials`() {
        val bytes = Files.readAllBytes(trialZip())
        FakeServer().use { server ->
            server.on("GET", "/redirect") { FakeServer.Response(302, headers = mapOf("Location" to "${server.url}/t.zip")) }
            server.on("GET", "/t.zip") { FakeServer.Response(200, bytes) }
            val target = dir.resolve("download.zip")
            TrialArchive.download("${server.url}/redirect", target, { _, _ -> })
            assertArrayEquals(bytes, Files.readAllBytes(target))
            assertEquals(2, server.requests.size)
            assertTrue(server.requests.all { it.headers.getFirst("Authorization") == null })
        }
    }

    @Test
    fun `unsafe or malformed redirects are refused without exposing the capability link`() {
        FakeServer().use { server ->
            for (destination in listOf("https://dl.example/PRIVATE file.zip", "http://dl.example/PRIVATE")) {
                server.on("GET", "/t.zip") { FakeServer.Response(302, headers = mapOf("Location" to destination)) }
                val error = assertThrows<IOException> { TrialArchive.download("${server.url}/t.zip", dir.resolve("x.zip"), { _, _ -> }) }
                assertEquals("the Jmix Store returned an unusable trial download link", error.message)
            }
        }
    }

    @Test
    fun `a stalled body times out after bytes have started arriving`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val release = CountDownLatch(1)
        server.createContext("/t.zip") { exchange ->
            exchange.use {
                it.sendResponseHeaders(200, 100L)
                it.responseBody.write(byteArrayOf(0x50, 0x4b))
                it.responseBody.flush()
                release.await(10, SECONDS)
            }
        }
        server.start()
        val target = dir.resolve("stalled.zip")
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(5)) {
                val error = assertThrows<IOException> {
                    TrialArchive.download("http://127.0.0.1:${server.address.port}/t.zip", target, { _, _ -> },
                        timeout = Duration.ofSeconds(1))
                }
                assertEquals("the trial download timed out", error.message)
                assertEquals(2L, Files.size(target))
            }
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    @Test
    fun `error pages, failed and oversized downloads are rejected`() {
        FakeServer().use { server ->
            server.on("GET", "/html") { FakeServer.Response(200, "<html>login</html>".toByteArray()) }
            server.on("GET", "/denied") { FakeServer.Response(403) }
            server.on("GET", "/big") { FakeServer.Response(200, ByteArray(2048).also { it[0] = 0x50; it[1] = 0x4B }) }
            val target = dir.resolve("download.zip")
            assertTrue(assertThrows<IOException> { TrialArchive.download("${server.url}/html", target, { _, _ -> }) }.message!!.contains("not a zip"))
            assertTrue(assertThrows<IOException> { TrialArchive.download("${server.url}/denied", target, { _, _ -> }) }.message!!.contains("HTTP 403"))
            assertThrows<IOException> { TrialArchive.download("${server.url}/big", target, { _, _ -> }, maxBytes = 1024) }
        }
        // A capability link must never reach a message: unencoded, plain-http and relative links.
        for (link in listOf("https://dl.example/Jmix demo.zip?sig=SECRET", "http://dl.example/t.zip?sig=SECRET", "/rest/t.zip?sig=SECRET")) {
            val error = assertThrows<IOException> { TrialArchive.download(link, dir.resolve("x.zip"), { _, _ -> }) }
            assertFalse(error.message!!.contains("SECRET"), error.message)
        }
    }

    @Test
    fun `links that are not https with a host are refused with a fixed message`() {
        val links = listOf(
            "https://dl.example/Jmix demo.zip?sig=SECRET", "http://dl.example/t.zip?sig=SECRET", "/rest/t.zip?sig=SECRET",
            "ftp://dl.example/t.zip", "https:///t.zip", "http://localhost.example/t.zip", "",
        )
        for (link in links) {
            val error = assertThrows<IOException>(link) { TrialArchive.download(link, dir.resolve("x.zip"), { _, _ -> }) }
            assertEquals("the Jmix Store returned an unusable trial download link", error.message, link)
        }
    }

    @Test
    fun `other top-level entries are ignored`() {
        val parent = dir.resolve("work")
        assertEquals(listOf(parent.resolve(root)), TrialArchive.unpack(trialZip("__MACOSX/x" to "y"), parent))
        assertEquals(listOf(root), Files.list(parent).use { s -> s.map { it.fileName.toString() }.toList() })
    }

    @Test
    fun `every project folder of an archive is unpacked, by name`() {
        val parent = dir.resolve("work")
        val older = "jmix-commercial-addons-demo-2.8.0"
        val zip = trialZip("$older/settings.gradle.kts" to "", "$older/trial_repository/x" to "x")
        assertEquals(listOf(parent.resolve(older), parent.resolve(root)), TrialArchive.unpack(zip, parent))
    }

    @Test
    fun `unpack keeps the layout and makes every wrapper executable`() {
        val parent = dir.resolve("work")
        val projects = TrialArchive.unpack(trialZip(), parent)
        assertEquals(listOf(parent.resolve(root)), projects)
        assertTrue(Files.isRegularFile(parent.resolve("$root/trial_repository/io/jmix/bpm/jmix-bpm/3.1.0/jmix-bpm-3.1.0.jar")))
        assertTrue(Files.isRegularFile(parent.resolve("$root/demo/bpm/build.gradle")))
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"))
        assertTrue(Files.isExecutable(parent.resolve("$root/gradlew")))
        assertTrue(Files.isExecutable(parent.resolve("$root/demo/bpm/gradlew")))
    }

    @Test
    fun `unpack reports all occupied project paths before publishing any project`() {
        val parent = dir.resolve("work")
        val marker = Files.createDirectories(parent.resolve(root)).resolve("mine.txt").also { Files.writeString(it, "keep") }
        val older = "jmix-commercial-addons-demo-2.8.0"
        val file = Files.writeString(parent.resolve(older), "also keep")
        val zip = trialZip(
            "$older/settings.gradle" to "", "$older/trial_repository/x" to "x",
            "zeta/settings.gradle" to "", "zeta/trial_repository/x" to "x",
        )
        val error = assertThrows<TrialDestinationConflict> { TrialArchive.unpack(zip, parent) }
        assertEquals(listOf(file, parent.resolve(root)), error.paths)
        assertEquals("keep", Files.readString(marker))
        assertEquals("also keep", Files.readString(file))
        assertEquals(setOf(parent.resolve(root), file), Files.list(parent).use { it.toList().toSet() })
    }

    @Test
    fun `a dangling destination link blocks all project moves`() {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"))
        val parent = Files.createDirectories(dir.resolve("work"))
        val link = Files.createSymbolicLink(parent.resolve("zeta"), parent.resolve("missing"))
        val archive = trialZip("zeta/settings.gradle" to "", "zeta/trial_repository/x" to "x")
        assertEquals(listOf(link), assertThrows<TrialDestinationConflict> { TrialArchive.unpack(archive, parent) }.paths)
        assertEquals(listOf(link), Files.list(parent).use { it.toList() })
        assertTrue(Files.isSymbolicLink(link))
    }

    @Test
    fun `a collision after preflight rolls back the projects already moved`() {
        val parent = dir.resolve("work")
        val competitor = parent.resolve("zeta")
        val archive = trialZip("zeta/settings.gradle" to "", "zeta/trial_repository/x" to "x")
        assertThrows<IOException> {
            TrialArchive.unpack(archive, parent) { source, target ->
                if (target == competitor) Files.writeString(Files.createDirectory(target).resolve("mine.txt"), "keep")
                Files.move(source, target)
            }
        }
        assertEquals(listOf(competitor), Files.list(parent).use { it.toList() })
        assertEquals("keep", Files.readString(competitor.resolve("mine.txt")))
        Files.delete(competitor.resolve("mine.txt"))
        Files.delete(competitor)
        val projects = TrialArchive.unpack(archive, parent)
        assertEquals(listOf(parent.resolve(root), competitor), projects)
        assertTrue(projects.all { project -> Files.list(project).use { entries ->
            entries.noneMatch { it.fileName.toString().startsWith(".jmix-trial-") }
        } })
    }

    @Test
    fun `rollback preserves a directory that replaced a published project`() {
        val parent = dir.resolve("work")
        val first = parent.resolve(root)
        val saved = dir.resolve("moved-aside")
        val archive = trialZip("zeta/settings.gradle" to "", "zeta/trial_repository/x" to "x")
        assertThrows<IOException> {
            TrialArchive.unpack(archive, parent) { source, target ->
                if (target != first) {
                    Files.move(first, saved)
                    Files.writeString(Files.createDirectory(first).resolve("mine.txt"), "keep")
                    Files.writeString(Files.createDirectory(target).resolve("mine.txt"), "also keep")
                }
                Files.move(source, target)
            }
        }
        assertEquals("keep", Files.readString(first.resolve("mine.txt")))
        assertEquals("also keep", Files.readString(parent.resolve("zeta/mine.txt")))
        assertTrue(Files.isRegularFile(saved.resolve("settings.gradle")))
    }

    @Test
    fun `archives that are not trial projects or escape the folder are rejected`() {
        val notTrial = dir.resolve("plain.zip").also { zip ->
            ZipOutputStream(Files.newOutputStream(zip)).use { it.putNextEntry(ZipEntry("app/settings.gradle")); it.closeEntry() }
        }
        assertThrows<IOException> { TrialArchive.unpack(notTrial, dir.resolve("a")) }
        assertThrows<IOException> { TrialArchive.unpack(trialZip("../evil.txt" to "x"), dir.resolve("b")) }
        // The staging folder lives inside b/, so an escaping entry would land in b/.
        assertFalse(Files.exists(dir.resolve("b/evil.txt")))
        assertEquals(emptyList<String>(), Files.list(dir.resolve("b")).use { s -> s.map { it.fileName.toString() }.toList() })
        val error = assertThrows<IOException> { TrialArchive.unpack(trialZip("private\ninstruction.txt" to "x"), dir.resolve("c")) }
        assertEquals("Invalid archive entry name", error.message)
    }

    @Test
    fun `jmix version comes from the build files without a trial suffix`() {
        val project = TrialArchive.unpack(trialZip(), dir.resolve("work")).single()
        assertEquals("3.1.0", TrialArchive.jmixVersion(project))
        val legacy = Files.createDirectories(dir.resolve("legacy"))
        Files.writeString(legacy.resolve("build.gradle"), "jmix { bomVersion = '1.4.4.trial' }")
        assertEquals("1.4.4", TrialArchive.jmixVersion(legacy))
        Files.writeString(legacy.resolve("build.gradle"), "jmix { bomVersion = '\$(touch x)' }")
        assertNull(TrialArchive.jmixVersion(legacy))
        Files.writeString(legacy.resolve("build.gradle"), "bomVersion = '1.4.4' " + "x".repeat(1024 * 1024))
        assertNull(TrialArchive.jmixVersion(legacy))
    }

    @Test
    fun `jmix version falls back to the io_jmix plugin version`() {
        val groovy = Files.createDirectories(dir.resolve("groovy"))
        Files.writeString(groovy.resolve("build.gradle"), "plugins {\n    id 'io.jmix' version '3.1.0'\n}\njmix {\n    bomVersion = version\n}\n")
        assertEquals("3.1.0", TrialArchive.jmixVersion(groovy))
        val kotlin = Files.createDirectories(dir.resolve("kotlin"))
        Files.writeString(kotlin.resolve("build.gradle.kts"), "plugins {\n    id(\"io.jmix\") version \"2.8.3\"\n}\n")
        assertEquals("2.8.3", TrialArchive.jmixVersion(kotlin))
        val unsafe = Files.createDirectories(dir.resolve("unsafe"))
        Files.writeString(unsafe.resolve("build.gradle"), "plugins { id 'io.jmix' version '\$(touch x)' }")
        assertNull(TrialArchive.jmixVersion(unsafe))
    }

    @Test
    fun `a value that is not a version is skipped`() {
        val project = Files.createDirectories(dir.resolve("interpolated"))
        Files.writeString(project.resolve("build.gradle"), "plugins {\n    id 'io.jmix' version '3.1.0'\n}\njmix {\n    bomVersion = \"\${jmixVersion}\"\n}\n")
        assertEquals("3.1.0", TrialArchive.jmixVersion(project))
        Files.writeString(project.resolve("build.gradle"), "jmix { bomVersion = \"\${v}\" }\next { bomVersion = '3.2.0' }\n")
        assertEquals("3.2.0", TrialArchive.jmixVersion(project))
        Files.writeString(project.resolve("build.gradle"), "plugins { id 'io.jmix' version '3.1.0.trial' }")
        assertEquals("3.1.0", TrialArchive.jmixVersion(project))
        Files.writeString(project.resolve("build.gradle"), "plugins { rapid 'io.jmix' version '3.1.0' }")
        assertNull(TrialArchive.jmixVersion(project))
    }

    @Test
    fun `version detection is not slowed down by a hostile build file`() {
        val project = Files.createDirectories(dir.resolve("hostile"))
        Files.writeString(project.resolve("build.gradle"), ("id" + " ".repeat(40_000) + "x\n").repeat(20))
        assertNull(assertTimeoutPreemptively(Duration.ofSeconds(2)) { TrialArchive.jmixVersion(project) })
    }

    @Test
    fun `a build file that is not a regular file is not opened`() {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"))
        val project = Files.createDirectories(dir.resolve("pipe"))
        // Opening a pipe for reading waits for a writer that never comes.
        assumeTrue(runCatching { ProcessBuilder("mkfifo", project.resolve("build.gradle").toString()).start().waitFor() == 0 }.getOrDefault(false))
        Files.writeString(project.resolve("build.gradle.kts"), "plugins { id(\"io.jmix\") version \"2.8.3\" }")
        assertEquals("2.8.3", assertTimeoutPreemptively(Duration.ofSeconds(2)) { TrialArchive.jmixVersion(project) })
    }

    @Test
    fun `a literal bomVersion wins over a plugin version, also from a later build file`() {
        val project = Files.createDirectories(dir.resolve("both"))
        Files.writeString(project.resolve("build.gradle"), "plugins { id 'io.jmix' version '3.0.0' }\njmix { bomVersion = '3.1.0' }")
        assertEquals("3.1.0", TrialArchive.jmixVersion(project))
        val composite = TrialArchive.unpack(trialZip(), dir.resolve("work")).single()
        Files.writeString(composite.resolve("build.gradle"), "plugins { id 'io.jmix' version '3.0.0' }")
        assertEquals("3.1.0", TrialArchive.jmixVersion(composite))
    }

    @Test
    fun `runnable apps are the demos, or the project itself without demos`() {
        val project = TrialArchive.unpack(trialZip(), dir.resolve("work")).single()
        assertEquals(listOf(project.resolve("demo/bpm"), project.resolve("demo/webdav")), TrialArchive.runnableApps(project))
        val single = Files.createDirectories(dir.resolve("single"))
        assertEquals(listOf(single), TrialArchive.runnableApps(single))
    }
}
