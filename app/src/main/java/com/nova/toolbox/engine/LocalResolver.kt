package com.nova.toolbox.engine

import android.net.DnsResolver
import android.os.Build
import android.os.CancellationSignal
import android.system.ErrnoException
import android.util.Log
import io.nekohasekai.libbox.ExchangeContext
import io.nekohasekai.libbox.Func
import io.nekohasekai.libbox.LocalDNSTransport
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local DNS transport backed by Android's [DnsResolver] on the default network
 * (the system resolver in front of the VPN). Adapted from the reference app's
 * LocalResolver.kt for libbox 1.14.9's blocking ExchangeContext API.
 */
object LocalResolver : LocalDNSTransport {
    private const val TAG = "NovaEngine"
    private const val RCODE_SERVFAIL = 2
    private const val RCODE_NXDOMAIN = 3
    private const val TIMEOUT_SECONDS = 30L

    /** Only used on API 29+; DnsResolver delivers its callbacks on this executor. */
    private val queryExecutor: Executor by lazy {
        Executors.newCachedThreadPool { r -> Thread(r, "NovaDns").apply { isDaemon = true } }
    }

    override fun raw(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    override fun exchange(ctx: ExchangeContext, message: ByteArray) {
        val network = NetworkMonitor.defaultNetwork
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || network == null) {
            safeErrorCode(ctx, RCODE_SERVFAIL)
            return
        }
        val done = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        val signal = CancellationSignal()
        ctx.onCancel(Func {
            if (done.compareAndSet(false, true)) {
                runCatching { signal.cancel() }
                latch.countDown()
            }
        })
        if (done.get()) return
        val callback = object : DnsResolver.Callback<ByteArray> {
            override fun onAnswer(answer: ByteArray, rcode: Int) {
                if (done.compareAndSet(false, true)) {
                    runCatching {
                        if (rcode == 0) ctx.rawSuccess(answer) else ctx.errorCode(rcode)
                    }.onFailure { Log.w(TAG, "deliver dns answer failed", it) }
                    latch.countDown()
                }
            }

            override fun onError(error: DnsResolver.DnsException) {
                if (done.compareAndSet(false, true)) {
                    runCatching {
                        val cause = error.cause
                        if (cause is ErrnoException) ctx.errnoCode(cause.errno) else ctx.errorCode(RCODE_SERVFAIL)
                    }.onFailure { Log.w(TAG, "deliver dns error failed", it) }
                    latch.countDown()
                }
            }
        }
        try {
            DnsResolver.getInstance().rawQuery(
                network,
                message,
                DnsResolver.FLAG_NO_RETRY,
                queryExecutor,
                signal,
                callback,
            )
        } catch (t: Throwable) {
            Log.w(TAG, "dns rawQuery failed", t)
            if (done.compareAndSet(false, true)) safeErrorCode(ctx, RCODE_SERVFAIL)
            return
        }
        awaitResult(latch, done, ctx)
    }

    override fun lookup(ctx: ExchangeContext, network: String, domain: String) {
        val defaultNetwork = NetworkMonitor.defaultNetwork
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Pre-Android 10 fallback: resolve through the underlying network.
            try {
                val answer = if (defaultNetwork != null) {
                    defaultNetwork.getAllByName(domain)
                } else {
                    InetAddress.getAllByName(domain)
                }
                ctx.success(answer.mapNotNull { it.hostAddress }.joinToString("\n"))
            } catch (e: UnknownHostException) {
                ctx.errorCode(RCODE_NXDOMAIN)
            } catch (t: Throwable) {
                Log.w(TAG, "dns lookup failed", t)
                safeErrorCode(ctx, RCODE_SERVFAIL)
            }
            return
        }
        if (defaultNetwork == null) {
            safeErrorCode(ctx, RCODE_SERVFAIL)
            return
        }
        val done = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        val signal = CancellationSignal()
        ctx.onCancel(Func {
            if (done.compareAndSet(false, true)) {
                runCatching { signal.cancel() }
                latch.countDown()
            }
        })
        if (done.get()) return
        val callback = object : DnsResolver.Callback<Collection<InetAddress>> {
            override fun onAnswer(answer: Collection<InetAddress>, rcode: Int) {
                if (done.compareAndSet(false, true)) {
                    runCatching {
                        if (rcode == 0) {
                            ctx.success(answer.mapNotNull { it.hostAddress }.joinToString("\n"))
                        } else {
                            ctx.errorCode(rcode)
                        }
                    }.onFailure { Log.w(TAG, "deliver dns lookup failed", it) }
                    latch.countDown()
                }
            }

            override fun onError(error: DnsResolver.DnsException) {
                if (done.compareAndSet(false, true)) {
                    runCatching {
                        val cause = error.cause
                        if (cause is ErrnoException) ctx.errnoCode(cause.errno) else ctx.errorCode(RCODE_SERVFAIL)
                    }.onFailure { Log.w(TAG, "deliver dns lookup error failed", it) }
                    latch.countDown()
                }
            }
        }
        try {
            val type = when {
                network.endsWith("4") -> DnsResolver.TYPE_A
                network.endsWith("6") -> DnsResolver.TYPE_AAAA
                else -> null
            }
            if (type != null) {
                DnsResolver.getInstance().query(
                    defaultNetwork,
                    domain,
                    type,
                    DnsResolver.FLAG_NO_RETRY,
                    queryExecutor,
                    signal,
                    callback,
                )
            } else {
                DnsResolver.getInstance().query(
                    defaultNetwork,
                    domain,
                    DnsResolver.FLAG_NO_RETRY,
                    queryExecutor,
                    signal,
                    callback,
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "dns query failed", t)
            if (done.compareAndSet(false, true)) safeErrorCode(ctx, RCODE_SERVFAIL)
            return
        }
        awaitResult(latch, done, ctx)
    }

    private fun awaitResult(latch: CountDownLatch, done: AtomicBoolean, ctx: ExchangeContext) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) && done.compareAndSet(false, true)) {
                safeErrorCode(ctx, RCODE_SERVFAIL)
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            if (done.compareAndSet(false, true)) safeErrorCode(ctx, RCODE_SERVFAIL)
        }
    }

    private fun safeErrorCode(ctx: ExchangeContext, code: Int) {
        runCatching { ctx.errorCode(code) }.onFailure { Log.w(TAG, "deliver dns error code failed", it) }
    }
}
