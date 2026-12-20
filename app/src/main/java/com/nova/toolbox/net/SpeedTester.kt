package com.nova.toolbox.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class SpeedTestProgress(
    val stage: String,
    val label: String,
    val pingMs: Int? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
)

data class SpeedTestResult(
    val pingMs: Int,
    val jitterMs: Int,
    val downloadMbps: Double,
    val uploadMbps: Double,
    val downloadBytes: Long,
    val uploadBytes: Long,
    val pingUrl: String,
    val downloadSource: String,
    val uploadSource: String,
)

class SpeedTestException(message: String) : Exception(message)

/**
 * Real end-to-end connection speed test. Uses its own plain OkHttp client ON PURPOSE:
 * the sockets are NOT protected from Nova's VPN, so when the VPN is running every request
 * really travels through the active node. (AI chat uses the protected ControlPlaneNetwork.)
 *
 * Public speed-test endpoints are not reachable from every proxy node, so download/upload
 * each keep a list of mirrors. The last successful mirror is remembered in memory and tried
 * first next time; every attempt is capped by a per-call timeout so one dead mirror cannot
 * stall the whole test.
 */
object SpeedTester {
    private const val DOWNLOAD_CAP = 3_000_000L
    private val DOWNLOAD_SOURCES: List<Pair<String, Long>> = listOf(
        "https://speed.cloudflare.com/__down?bytes=3000000" to DOWNLOAD_CAP,
        "https://cachefly.cachefly.net/5mb.test" to DOWNLOAD_CAP,
        "https://ash-speed.hetzner.com/10MB.bin" to DOWNLOAD_CAP,
        "https://proof.ovh.net/files/10Mb.dat" to DOWNLOAD_CAP,
    )
    // (URL, payload size). Cloudflare accepts larger uploads; httpbingo/httpbin reject very
    // large bodies, so their payloads are smaller (still long enough to measure).
    private val UPLOAD_TARGETS: List<Pair<String, Int>> = listOf(
        "https://speed.cloudflare.com/__up" to 1_000_000,
        "https://httpbingo.org/post" to 400_000,
        "https://httpbin.org/post" to 500_000,
        "https://jsonplaceholder.typicode.com/posts" to 500_000,
    )
    private val downloadOrder = DOWNLOAD_SOURCES.toMutableList()
    private val uploadOrder = UPLOAD_TARGETS.toMutableList()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(18, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun fmt(value: Double): String = String.format(Locale.US, "%.2f", value)

    /**
     * Fast real HTTP latency test through the active VPN: a single GET to the test URL.
     * Used by the per-node quick test (latency only, no download/upload payload).
     */
    suspend fun pingOnly(pingUrl: String): Int = withContext(Dispatchers.IO) {
        val url = pingUrl.trim().ifBlank { "https://www.gstatic.com/generate_204" }
        val started = System.nanoTime()
        val call = client.newCall(Request.Builder().url(url).header("User-Agent", "Nova-SpeedTest/1.0").get().build())
            .timeoutAfter(8)
        val response = try {
            call.await()
        } catch (e: IOException) {
            throw SpeedTestException("延迟测试失败：${e.message ?: e.javaClass.simpleName}")
        }
        response.use { resp ->
            if (resp.code !in 200..399) throw SpeedTestException("延迟测试返回 HTTP ${resp.code}（$url）")
        }
        ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
    }

    suspend fun run(
        pingUrl: String,
        onProgress: (SpeedTestProgress) -> Unit,
    ): SpeedTestResult = withContext(Dispatchers.IO) {
        val url = pingUrl.trim().ifBlank { "https://www.gstatic.com/generate_204" }
        onProgress(SpeedTestProgress("ping", "正在测试延迟…"))

        // 1) HTTP latency: two quick GETs keep the test short while still exposing jitter.
        val samples = ArrayList<Int>()
        repeat(2) { attempt ->
            onProgress(SpeedTestProgress("ping", "正在测试延迟（${attempt + 1}/2）…"))
            val started = System.nanoTime()
            val call = client.newCall(Request.Builder().url(url).header("User-Agent", "Nova-SpeedTest/1.0").get().build())
                .timeoutAfter(8)
            val response = try {
                call.await()
            } catch (e: IOException) {
                throw SpeedTestException("延迟测试失败：${e.message ?: e.javaClass.simpleName}")
            }
            response.use { resp ->
                if (resp.code !in 200..399) throw SpeedTestException("延迟测试返回 HTTP ${resp.code}（$url）")
            }
            val ms = ((System.nanoTime() - started) / 1_000_000L).toInt().coerceAtLeast(1)
            samples.add(ms)
            onProgress(SpeedTestProgress("ping", "延迟样本 ${samples.joinToString(" / ")} ms", pingMs = samples.minOrNull()))
        }
        val pingMs = samples.minOrNull() ?: 0
        val jitterMs = ((samples.maxOrNull() ?: 0) - pingMs).coerceAtLeast(0)
        onProgress(SpeedTestProgress("download", "延迟 $pingMs ms · 正在测试下载…", pingMs = pingMs))

        // 2) Download: read up to 3 MB from the first working mirror and time the transfer.
        var downloadMbps = 0.0
        var downloadBytes = 0L
        var downloadSource = ""
        var downloadError: String? = null
        val sources = synchronized(downloadOrder) { downloadOrder.toList() }
        for ((index, source) in sources.withIndex()) {
            val (sourceUrl, capBytes) = source
            val started = System.nanoTime()
            var total = 0L
            try {
                val request = Request.Builder().url(sourceUrl).header("User-Agent", "Nova-SpeedTest/1.0").get().build()
                client.newCall(request).timeoutAfter(16).await().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val body = resp.body ?: throw IOException("空响应")
                    val buffered = body.source()
                    val buffer = ByteArray(32 * 1024)
                    var lastReport = 0L
                    while (total < capBytes) {
                        val want = minOf(buffer.size.toLong(), capBytes - total).toInt()
                        val read = buffered.read(buffer, 0, want)
                        if (read == -1) break
                        total += read
                        val now = System.nanoTime()
                        if (now - lastReport > 250_000_000L) {
                            val mbps = total * 8.0 / ((now - started) / 1_000_000_000.0) / 1_000_000.0
                            onProgress(
                                SpeedTestProgress(
                                    "download",
                                    "正在测试下载… 已下载 ${fmt(total / 1_000_000.0)} MB（源 ${index + 1}/${sources.size}）",
                                    pingMs = pingMs,
                                    downloadMbps = mbps,
                                ),
                            )
                            lastReport = now
                        }
                    }
                }
                val elapsedSeconds = (System.nanoTime() - started) / 1_000_000_000.0
                if (total <= 0L || elapsedSeconds <= 0.0) throw IOException("没有收到数据")
                downloadBytes = total
                downloadMbps = total * 8.0 / elapsedSeconds / 1_000_000.0
                downloadSource = sourceUrl
                downloadError = null
                synchronized(downloadOrder) {
                    downloadOrder.remove(source)
                    downloadOrder.add(0, source)
                }
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                downloadError = e.message ?: e.javaClass.simpleName
                if (index < sources.lastIndex) {
                    onProgress(SpeedTestProgress("download", "下载源 ${index + 1} 不可用（${e.message ?: "连接失败"}），自动切换备用源…", pingMs = pingMs))
                }
            }
        }
        if (downloadError != null || downloadSource.isBlank()) {
            throw SpeedTestException("下载测速失败：${downloadError ?: "所有测速源均不可用"}")
        }
        onProgress(
            SpeedTestProgress(
                "upload",
                "下载 ${fmt(downloadMbps)} Mbps · 正在测试上传…",
                pingMs = pingMs,
                downloadMbps = downloadMbps,
            ),
        )

        // 3) Upload: POST payload and time the round trip; smaller payloads keep it fast.
        var uploadMbps = 0.0
        var uploadSource = ""
        var uploadedBytes = 0L
        var uploadError: String? = null
        val uploadErrors = ArrayList<String>()
        val uploadMediaType = "text/plain; charset=utf-8".toMediaType()
        val targets = synchronized(uploadOrder) { uploadOrder.toList() }
        for ((index, spec) in targets.withIndex()) {
            val (target, uploadSize) = spec
            val payload = ByteArray(uploadSize) { i -> (33 + (i * 31 + 17) % 90).toByte() }
            try {
                val request = Request.Builder()
                    .url(target)
                    .header("User-Agent", "Nova-SpeedTest/1.0")
                    .post(payload.toRequestBody(uploadMediaType))
                    .build()
                val started = System.nanoTime()
                client.newCall(request).timeoutAfter(16).await().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val elapsedSeconds = (System.nanoTime() - started) / 1_000_000_000.0
                    if (elapsedSeconds <= 0.0) throw IOException("耗时异常")
                    uploadMbps = uploadSize * 8.0 / elapsedSeconds / 1_000_000.0
                    uploadedBytes = uploadSize.toLong()
                    uploadSource = target
                    uploadError = null
                }
                if (uploadError == null) {
                    synchronized(uploadOrder) {
                        uploadOrder.remove(spec)
                        uploadOrder.add(0, spec)
                    }
                    break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uploadError = e.message ?: e.javaClass.simpleName
                uploadErrors.add("${target.substringAfter("://").substringBefore("/")}: $uploadError")
                if (index < targets.lastIndex) {
                    onProgress(SpeedTestProgress("upload", "上传源 ${index + 1} 不可用（${e.message ?: "连接失败"}），自动切换备用源…", pingMs = pingMs, downloadMbps = downloadMbps))
                }
            }
        }
        if (uploadError != null || uploadSource.isBlank()) {
            throw SpeedTestException("下载 ${fmt(downloadMbps)} Mbps 成功；上传测速失败（各上传源：${uploadErrors.joinToString("；")}）")
        }

        onProgress(SpeedTestProgress("done", "测速完成", pingMs = pingMs, downloadMbps = downloadMbps, uploadMbps = uploadMbps))
        SpeedTestResult(
            pingMs = pingMs,
            jitterMs = jitterMs,
            downloadMbps = downloadMbps,
            uploadMbps = uploadMbps,
            downloadBytes = downloadBytes,
            uploadBytes = uploadedBytes,
            pingUrl = url,
            downloadSource = downloadSource,
            uploadSource = uploadSource,
        )
    }

    private fun Call.timeoutAfter(seconds: Long): Call {
        runCatching { timeout().timeout(seconds, TimeUnit.SECONDS) }
        return this
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else runCatching { response.close() }
            }
        })
    }
}
