package com.nova.toolbox.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * 订阅下载器：只负责用 OkHttp 拉取订阅文本，链接解析交给 [ShareLinkParser]。
 *
 * 失败时统一抛出 [FetchException]，其 message 是可直接展示给用户的中文说明；
 * [FetchException] 继承自 [IllegalStateException]，所以按 `IllegalStateException` 捕获的调用方也能接住。
 */
class SubscriptionFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build(),
) {

    /** 订阅下载失败（地址无效、网络错误、HTTP 非 2xx、内容过大等）。 */
    class FetchException(message: String) : IllegalStateException(message)

    /**
     * GET [url]（自动跟随重定向），返回响应体文本，最大 4 MB。
     *
     * @param url 仅支持 http:// 或 https://
     * @param userAgent 请求头 User-Agent；为空或含非法字符时回退为 `Nova/1.0`
     * @throws FetchException 下载失败时抛出，message 为中文说明
     */
    @Throws(FetchException::class)
    suspend fun fetch(url: String, userAgent: String = "Nova/1.0"): String = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) throw FetchException("订阅地址为空，请先填写 http:// 或 https:// 开头的订阅链接")
        val httpUrl = trimmed.toHttpUrlOrNull()
            ?: throw FetchException("订阅地址无效：仅支持 http:// 或 https:// 开头的链接")
        val request = Request.Builder()
            .url(httpUrl)
            .header("User-Agent", sanitizeUserAgent(userAgent))
            .header("Accept", "*/*")
            .build()
        // 默认客户端已跟随重定向；这里对注入的自定义客户端也强制开启，行为保持一致。
        val callClient = client.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
        val response = try {
            callClient.newCall(request).execute()
        } catch (e: IOException) {
            throw FetchException("订阅下载失败：${describeIoError(e)}")
        }
        response.use { resp ->
            if (!resp.isSuccessful) {
                val reason = resp.message.trim()
                throw FetchException("订阅下载失败：服务器返回 HTTP ${resp.code}${if (reason.isNotEmpty()) " $reason" else ""}")
            }
            val body = resp.body ?: throw FetchException("订阅下载失败：服务器没有返回任何内容")
            val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val source = body.source()
            // 最多读入 limit+1 个字节：超限就能立刻判断，不会把超大响应全部读进内存。
            val reached = try {
                source.request(MAX_BODY_BYTES + 1)
            } catch (e: IOException) {
                throw FetchException("订阅下载中断：${describeIoError(e)}")
            }
            if (reached || source.buffer.size > MAX_BODY_BYTES) {
                throw FetchException("订阅内容过大（超过 4MB），已停止下载")
            }
            val bytes = try {
                source.readByteArray()
            } catch (e: IOException) {
                throw FetchException("订阅下载中断：${describeIoError(e)}")
            }
            bytes.toString(charset)
        }
    }

    /** OkHttp 的 header 只接受可见 ASCII 与空格/制表符，清洗后再写入，避免构造请求时直接抛异常。 */
    private fun sanitizeUserAgent(raw: String): String {
        val cleaned = raw.trim().filter { it == '\t' || it in '\u0020'..'\u007E' }.trim()
        return cleaned.ifEmpty { DEFAULT_USER_AGENT }
    }

    private fun describeIoError(e: IOException): String = when (e) {
        is UnknownHostException -> {
            val host = e.message?.trim().orEmpty()
            if (host.isEmpty()) "无法解析订阅地址的域名" else "无法解析域名 $host"
        }
        is SocketTimeoutException -> "连接超时，请检查网络后重试"
        is ConnectException -> "无法连接到服务器，请检查网络或订阅地址"
        is SSLException -> "安全连接（TLS）失败：${e.message?.takeIf { it.isNotBlank() } ?: "证书校验未通过"}"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "网络错误（${e.javaClass.simpleName}）"
    }

    companion object {
        /** 订阅内容大小上限：4 MB。 */
        private const val MAX_BODY_BYTES = 4L * 1024 * 1024
        private const val DEFAULT_USER_AGENT = "Nova/1.0"
    }
}
