package io.jmix.generator.repo

import io.jmix.generator.addon.AddonCatalog
import io.jmix.generator.util.Http
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant

/** Studio's public catalog, independent of the selected Maven repository. */
class AddonRepository @JvmOverloads constructor(
    private val sourceUrl: String = DEFAULT_CATALOG_URL,
    cacheDir: Path = Path.of(System.getProperty("user.home"), ".jmix", "addons"),
) {
    internal val cacheFile: Path = cacheDir.resolve(
        MessageDigest.getInstance("SHA-256").digest(sourceUrl.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) } + ".json",
    )

    /**
     * From the cache for 24 hours, then from the source, or from the old cache if that fails. The
     * source can take 20 seconds, so a server calls this from a timer.
     */
    @Throws(IOException::class)
    fun catalog(): AddonCatalog {
        val cached = runCatching { AddonCatalog.parse(Files.readString(cacheFile)) }.getOrNull()
        if (cached != null && Files.getLastModifiedTime(cacheFile).toInstant().isAfter(Instant.now().minus(Duration.ofHours(24)))) {
            return cached
        }
        return try {
            val response = Http.sendBytes(
                http,
                HttpRequest.newBuilder(URI.create(sourceUrl)).timeout(Duration.ofSeconds(20)).GET().build(),
                MAX_CATALOG_BYTES,
            )
            if (response.statusCode() != 200) throw IOException("HTTP ${response.statusCode()}")
            val json = response.body().toString(Charsets.UTF_8)
            val result = AddonCatalog.parse(json)
            Files.createDirectories(cacheFile.parent)
            val tmp = Files.createTempFile(cacheFile.parent, "catalog-", ".tmp")
            try {
                Files.writeString(tmp, json)
                Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                Files.deleteIfExists(tmp)
            }
            result
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Interrupted while fetching the add-on catalog.", e)
        } catch (e: Exception) {
            cached ?: throw IOException("Cannot load the add-on catalog from $sourceUrl and no valid cache is available. ${e.message}", e)
        }
    }

    companion object {
        const val DEFAULT_CATALOG_URL = "https://jmix.io/studio-addons/3.0/AppComponents.json"
        private const val MAX_CATALOG_BYTES = 2 * 1024 * 1024
        private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build()
    }
}
