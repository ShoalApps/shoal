package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.Releases
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadTest {
    @get:Rule val dir = TemporaryFolder()
    private val release = Releases.Release(Catalog.video, 5, "https://example.invalid/file.apk", "https://example.invalid/")

    private fun client(fail: Boolean): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val stream = object : Source {
            var delivered = false
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (delivered) {
                    if (fail) throw IOException("connection lost")
                    return -1
                }
                delivered = true
                sink.writeUtf8("new apk")
                return 7
            }
            override fun timeout(): Timeout = Timeout.NONE
            override fun close() = Unit
        }.buffer()
        val body = object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength(): Long = 7
            override fun source(): BufferedSource = stream
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()
    }.build()

    @Test fun failedTransferPreservesPreviousFileAndRemovesPartial() = runBlocking {
        val existing = dir.root.resolve("${Catalog.video.packageName}-5.apk").apply { writeText("existing apk") }
        try {
            Releases.download(client(true), release, dir.root, allowDownload = { true }, verified = { false }) { }
            fail("Expected a failed transfer")
        } catch (_: IOException) { }
        assertEquals("existing apk", existing.readText())
        assertEquals(listOf(existing.name), dir.root.list()!!.toList())
    }

    @Test fun completeTransferReplacesPreviousFile() = runBlocking {
        val existing = dir.root.resolve("${Catalog.video.packageName}-5.apk").apply { writeText("existing apk") }
        val result = Releases.download(client(false), release, dir.root, allowDownload = { true }, verified = { false }) { }
        assertEquals(existing, result)
        assertEquals("new apk", result.readText())
        assertEquals(listOf(existing.name), dir.root.list()!!.toList())
    }

    @Test fun progressCountsBytesAgainstTheTotal() = runBlocking {
        val seen = mutableListOf<Releases.Progress>()
        Releases.download(client(false), release, dir.root, allowDownload = { true }, verified = { false }) { seen += it }
        assertEquals(listOf(Releases.Progress(7, 7)), seen)
        assertEquals(1f, seen.last().fraction)
        assertEquals(0f, Releases.Progress(7, null).fraction)
    }

    @Test fun cancellingStopsTheTransferAndLeavesNothingBehind() = runBlocking {
        val job = launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val self = coroutineContext.job
            Releases.download(client(false), release, dir.root, allowDownload = { true }, verified = { false }) { self.cancel() }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(emptyList<String>(), dir.root.list()!!.toList())
    }

    @Test fun aReleaseWithOnlyTheNewFileNameStillDownloads() = runBlocking {
        val asked = mutableListOf<String>()
        val http = client(false).newBuilder().apply { interceptors().add(0) { chain ->
            asked += chain.request().url.toString()
            val answer = chain.proceed(chain.request())
            if (!asked.last().endsWith("/CuttleTube.apk")) answer.newBuilder().code(404).build() else answer
        } }.build()
        val old = release.copy(apkUrl = "https://example.invalid/build-5/Angelfish.apk")
        assertEquals("new apk", Releases.download(http, old, dir.root, allowDownload = { true }, abi = "arm64-v8a", verified = { false }) { }.readText())
        assertEquals(Releases.downloadUrls(old, "arm64-v8a"), asked)
    }

    @Test fun theSmallDownloadForThisProcessorComesFirst() {
        val folder = "https://example.invalid/build-5"
        val old = release.copy(apkUrl = "$folder/Angelfish.apk")
        assertEquals(
            listOf("$folder/CuttleTube-arm64-v8a.apk", "$folder/Angelfish-arm64-v8a.apk", "$folder/Angelfish.apk", "$folder/CuttleTube.apk"),
            Releases.downloadUrls(old, "arm64-v8a"),
        )
        assertEquals(listOf("$folder/Angelfish.apk", "$folder/CuttleTube.apk"), Releases.downloadUrls(old, null))
        // A release found by Beta or Stable may already be under the new name.
        assertEquals(listOf("$folder/CuttleTube.apk"), Releases.downloadUrls(old.copy(apkUrl = "$folder/CuttleTube.apk"), ""))
    }

    @Test fun onlyAMissingFileMovesOnToTheNextName() = runBlocking {
        val asked = mutableListOf<String>()
        val http = client(false).newBuilder().apply { interceptors().add(0) { chain ->
            asked += chain.request().url.toString()
            chain.proceed(chain.request()).newBuilder().code(503).build()
        } }.build()
        try {
            Releases.download(http, release, dir.root, allowDownload = { true }, abi = "x86_64", verified = { false }) { }
            fail("Expected the download to fail")
        } catch (_: IllegalStateException) { }
        assertEquals(1, asked.size)
    }

    @Test fun cleaningUpKeepsWhatIsStillNeeded() {
        val now = System.currentTimeMillis()
        val pkg = Catalog.video.packageName
        val names = listOf("$pkg-4.apk", "$pkg-5.apk", "$pkg-6.apk", "${Catalog.social.packageName}-3.apk", "old.part", "new.part", "other.txt")
        names.forEach { dir.root.resolve(it).writeText("x") }
        dir.root.resolve("old.part").setLastModified(now - 2 * 24 * 60 * 60 * 1000L)
        Releases.cleanUp(dir.root, mapOf(pkg to 5), now)
        assertEquals(setOf("$pkg-6.apk", "${Catalog.social.packageName}-3.apk", "new.part", "other.txt"), dir.root.list()!!.toSet())
    }

    private val apk = "0123456789".repeat(30_000)

    /** Serves [apk] as GitHub does, parts included. Answers listed in [cuts] stop after that many bytes. */
    private fun server(asked: MutableList<String?>, cuts: MutableList<Int>, tag: () -> String = { "\"one\"" }) = OkHttpClient.Builder().addInterceptor { chain ->
        val range = chain.request().header("Range")
        asked += range
        val from = range?.removePrefix("bytes=")?.substringBefore('-')?.toInt() ?: 0
        val cut = cuts.removeFirstOrNull()
        val sent = Buffer().writeUtf8(apk.substring(from, if (cut == null) apk.length else from + cut))
        val stream = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                val n = sent.read(sink, byteCount)
                if (n < 0 && cut != null) throw IOException("connection lost")
                return n
            }
            override fun timeout(): Timeout = Timeout.NONE
            override fun close() = Unit
        }.buffer()
        val body = object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength(): Long = (apk.length - from).toLong()
            override fun source(): BufferedSource = stream
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("OK").body(body)
            .code(if (range == null) 200 else 206).header("ETag", tag()).header("Accept-Ranges", "bytes")
            .apply { if (range != null) header("Content-Range", "bytes $from-${apk.length - 1}/${apk.length}") }.build()
    }.build()

    private suspend fun fetch(http: OkHttpClient, onProgress: (Releases.Progress) -> Unit = {}) =
        Releases.download(http, release, dir.root, allowDownload = { true }, abi = null, verified = { false }, retryDelay = 0, onProgress = onProgress)

    @Test fun aDroppedConnectionCarriesOnByItself() = runBlocking {
        val asked = mutableListOf<String?>()
        val seen = mutableListOf<Releases.Progress>()
        val result = fetch(server(asked, mutableListOf(100_000, 50_000))) { seen += it }
        assertEquals(apk, result.readText())
        assertEquals(listOf(null, "bytes=100000-", "bytes=150000-"), asked)
        assertEquals(seen.sortedBy { it.done }, seen)
        assertTrue(seen.all { it.total == apk.length.toLong() })
        assertEquals(listOf(result.name), dir.root.list()!!.toList())
    }

    @Test fun aLaterTryCarriesOnFromWhatWasKept() = runBlocking {
        val asked = mutableListOf<String?>()
        try {
            fetch(server(asked, mutableListOf(100_000, 0, 0, 0, 0, 0, 0)))
            fail("Expected it to give up")
        } catch (_: IOException) { }
        asked.clear()
        assertEquals(apk, fetch(server(asked, mutableListOf())).readText())
        assertEquals(listOf<String?>("bytes=100000-"), asked)
    }

    @Test fun aFileThatChangedStartsAgain() = runBlocking {
        val asked = mutableListOf<String?>()
        var tag = "\"one\""
        val http = server(asked, mutableListOf(100_000)) { tag.also { tag = "\"two\"" } }
        assertEquals(apk, fetch(http).readText())
        assertEquals(listOf(null, "bytes=100000-", null), asked)
    }

    @Test fun aCancelledDownloadCanBeForgotten() = runBlocking {
        val job = launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val self = coroutineContext.job
            fetch(server(mutableListOf(), mutableListOf())) { self.cancel() }
        }
        job.join()
        assertEquals(2, dir.root.list()!!.size)
        Releases.forgetPart(dir.root, Catalog.video)
        assertEquals(emptyList<String>(), dir.root.list()!!.toList())
    }

    @Test fun theSizeComesFromTheFirstByte() = runBlocking {
        val asked = mutableListOf<String?>()
        val real = server(asked, mutableListOf())
        val http = real.newBuilder().apply { interceptors().add(0) { chain ->
            val answer = chain.proceed(chain.request())
            if (chain.request().url.toString().endsWith("-x86_64.apk")) answer.newBuilder().code(404).build()
            else answer.newBuilder().header("Content-Range", "bytes 0-0/12345").build()
        } }.build()
        assertEquals(12345L, Releases.size(http, release, "x86_64"))
        assertEquals(setOf<String?>("bytes=0-0"), asked.toSet())
    }

    @Test fun verifiedCachedInstallerWorksWithNetworkDisallowed() = runBlocking {
        val existing = dir.root.resolve(Catalog.video.packageName + "-5.apk").apply { writeText("verified apk") }
        val noNetwork = OkHttpClient.Builder().addInterceptor { error("Offline installation accessed the network") }.build()
        assertEquals(existing, Releases.download(noNetwork, release, dir.root, allowDownload = { false }, verified = { true }) {})
        assertEquals("verified apk", existing.readText())
    }

    @Test fun aNetworkRestrictionStopsTheTransferAndKeepsThePreviousFile() = runBlocking {
        val existing = dir.root.resolve(Catalog.video.packageName + "-5.apk").apply { writeText("old apk") }
        var checks = 0
        try {
            Releases.download(client(false), release, dir.root, allowDownload = { ++checks <= 2 }, verified = { false }) {}
            fail("Expected the transfer to pause")
        } catch (_: IllegalStateException) { }
        assertEquals("old apk", existing.readText())
        assertEquals(listOf(existing.name), dir.root.list()!!.toList())
    }

    @Test fun aTapBetweenTwoNetworksWaitsForTheNextOne() = runBlocking {
        var looks = 0
        val saved = Releases.download(client(false), release, dir.root, allowDownload = { ++looks > 3 }, online = { false }, verified = { false }, retryDelay = 0) {}
        assertEquals(true, saved.isFile)
    }

    @Test fun mobileDataIsAskedAboutWithoutWaiting() = runBlocking {
        try {
            Releases.download(client(false), release, dir.root, allowDownload = { false }, online = { true }, verified = { false }, retryDelay = 60_000) {}
            fail("Expected the download to stop")
        } catch (_: Releases.Paused) { }
    }
}
