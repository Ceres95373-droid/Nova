package com.nova.toolbox.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.nova.toolbox.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nova.toolbox.NovaGraph
import com.nova.toolbox.data.NovaPlugin
import com.nova.toolbox.ui.components.NovaPrimaryButton
import com.nova.toolbox.ui.components.PillButton
import com.nova.toolbox.ui.theme.CaramelDeep
import com.nova.toolbox.ui.theme.CreamBg
import com.nova.toolbox.ui.theme.CreamSurface
import com.nova.toolbox.ui.theme.Espresso
import com.nova.toolbox.ui.theme.Mocha
import com.nova.toolbox.ui.theme.OutlineSoft
import com.nova.toolbox.ui.theme.PeachSoft
import com.nova.toolbox.ui.theme.Rose
import com.nova.toolbox.ui.theme.RoseDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Sandboxed runtime for AI-authored plugins. A plugin is an HTML fragment (style + markup +
 * script). Nova wraps it with the small `Nova` JavaScript SDK and displays it in a dedicated
 * WebView. The plugin has NO direct Android/filesystem/network access: all Nova operations go
 * through [PluginBridge.call], which only allows the ordinary tool list and runs on the bridge
 * thread. External network loading is disabled in WebSettings.
 *
 * Fault isolation:
 *  - window error + unhandledrejection are injected BEFORE the plugin code and report through
 *    the bridge;
 *  - WebView renderer crashes are handled in onRenderProcessGone (returns true) and reported;
 *  - the first reported fault persists enabled=false + lastError (repo.markPluginError) and the
 *    Compose layer replaces the WebView with an error panel, so the next open skips the plugin.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PluginHostDialog(
    plugin: NovaPlugin,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Follow Nova's current in-app theme (which may be dark/ocean independent of the system theme).
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var runtimeError by remember(plugin.id) { mutableStateOf<String?>(null) }
    var webView by remember(plugin.id) { mutableStateOf<WebView?>(null) }

    fun autoDisable(message: String) {
        if (runtimeError != null) return
        runtimeError = message
        runCatching { NovaGraph.repo.markPluginError(plugin.id, message) }
        runCatching { Toast.makeText(context, "插件「${plugin.name}」出错，已自动停用", Toast.LENGTH_LONG).show() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(CreamBg)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(PeachSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(plugin.icon.ifBlank { "🧩" }, fontSize = 21.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = plugin.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = Espresso,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "AI 自造插件 · v${plugin.version} · 沙箱运行",
                            style = MaterialTheme.typography.labelSmall,
                            color = Mocha,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭插件", tint = Espresso)
                    }
                }

                val error = runtimeError
                if (error != null) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(18.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Rose)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = RoseDeep, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("插件已自动停用", style = MaterialTheme.typography.titleMedium, color = RoseDeep, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Espresso,
                        )
                        Text(
                            text = "为避免崩溃，Nova 已把它标记为停用并保存了错误原因。回到 AI 页「我的插件」点这张卡片可查看错误、重新启用或删除；也可以在创造模式对 AI 说：修复插件「${plugin.name}」的报错。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Mocha,
                        )
                    }
                    NovaPrimaryButton(
                        text = "关闭",
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 10.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(CreamSurface)
                            .border(1.dp, OutlineSoft, RoundedCornerShape(22.dp)),
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val wv = WebView(ctx).apply {
                                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.javaScriptCanOpenWindowsAutomatically = false
                                    settings.setSupportMultipleWindows(false)
                                    settings.databaseEnabled = false
                                    settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                                    runCatching { settings.blockNetworkLoads = true }
                                    addJavascriptInterface(
                                        PluginBridge(
                                            context = ctx.applicationContext,
                                            pluginId = plugin.id,
                                            onClose = onDismiss,
                                            onFatal = { msg -> Handler(Looper.getMainLooper()).post { autoDisable(msg) } },
                                        ),
                                        "NovaNative",
                                    )
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                                            // Local HTML fragment only: block real http(s) subresources from the plugin,
                                            // but let the initial data:/about: document through untouched.
                                            val scheme = request?.url?.scheme?.lowercase() ?: return null
                                            return if (scheme == "http" || scheme == "https") {
                                                android.webkit.WebResourceResponse(
                                                    "text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)),
                                                )
                                            } else null
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            view?.evaluateJavascript(
                                                "(function(){try{return JSON.stringify(window.__novaPluginErrors||[])}catch(e){return '[]'}})()",
                                            ) { raw ->
                                                val errors = raw.orEmpty().trim('"')
                                                if (errors.isNotBlank() && errors != "[]") {
                                                    autoDisable("脚本错误：${errors.take(240)}")
                                                }
                                            }
                                        }

                                        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                            Handler(Looper.getMainLooper()).post {
                                                autoDisable("WebView 渲染进程异常退出（didCrash=${detail?.didCrash() ?: "?"}），已拦截崩溃")
                                            }
                                            return true
                                        }
                                    }
                                }
                                webView = wv
                                wv.loadDataWithBaseURL(null, buildPluginHtml(plugin.code, darkTheme), "text/html", "utf-8", null)
                                wv
                            },
                        )
                    }
                }
            }
        }
    }

    DisposableEffect(plugin.id) {
        onDispose {
            runCatching { webView?.stopLoading(); webView?.destroy() }
            webView = null
        }
    }
}

@Composable
fun PluginDisabledDialog(plugin: NovaPlugin, onDismiss: () -> Unit, onReenableAndOpen: () -> Unit) {
    com.nova.toolbox.ui.components.NovaDialog(
        title = "插件已自动停用",
        onDismiss = onDismiss,
        confirmText = "重新启用并打开",
        onConfirm = onReenableAndOpen,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("「${plugin.icon} ${plugin.name}」上次运行出错，已被自动停用以免崩溃。", style = MaterialTheme.typography.bodyMedium, color = Espresso)
            Text(
                text = plugin.lastError ?: "未知错误",
                style = MaterialTheme.typography.bodySmall,
                color = RoseDeep,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Rose).padding(10.dp),
            )
            Text(
                "可以在创造模式对 AI 说：修复插件「${plugin.name}」，AI 会读取源码与报错并用 update_plugin 修复；修复后会自动重新启用。",
                style = MaterialTheme.typography.bodySmall,
                color = Mocha,
            )
            PillButton(
                text = "删除插件",
                selected = false,
                onClick = {
                    NovaGraph.repo.deletePlugin(plugin.id)
                    onDismiss()
                },
                containerColor = Rose,
            )
        }
    }
}

/** WebView JS bridge. Runs on the JavaBridge thread, so blocking tool calls do not block the UI. */
private class PluginBridge(
    private val context: Context,
    private val pluginId: String,
    private val onClose: () -> Unit,
    private val onFatal: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun call(tool: String, argsJson: String): String {
        val baseTools = NovaGraph.tools.tools.map { it.name }.toSet()
        if (tool !in baseTools) {
            return "错误：插件只能调用 Nova 已有的普通工具，不能调用「$tool」"
        }
        return try {
            runBlocking(Dispatchers.IO) { NovaGraph.tools.execute(tool, argsJson.ifBlank { "{}" }) }
        } catch (t: Throwable) {
            "错误：调用工具 $tool 失败：${t.message ?: t.javaClass.simpleName}"
        }
    }

    @JavascriptInterface
    fun toast(text: String) {
        main.post { runCatching { Toast.makeText(context, text.take(300), Toast.LENGTH_SHORT).show() } }
    }

    @JavascriptInterface
    fun close() {
        main.post { onClose() }
    }

    @JavascriptInterface
    fun reportError(message: String) {
        onFatal(message.take(300))
    }
}

private fun buildPluginHtml(code: String, dark: Boolean): String {
    val bg = if (dark) "#17130F" else "#FBF5EC"
    val surface = if (dark) "#241D17" else "#FFFDF9"
    val text = if (dark) "#F8EEE1" else "#2B211B"
    val muted = if (dark) "#B8A797" else "#7A6A5E"
    val accent = if (dark) "#E0A370" else "#B9642F"
    val border = if (dark) "#40352C" else "#E8D9C7"
    return """<!doctype html>
<html lang="zh-CN"><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<style>
:root{--bg:$bg;--surface:$surface;--text:$text;--muted:$muted;--accent:$accent;--border:$border;}
html,body{margin:0;padding:0;background:var(--bg);color:var(--text);font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Noto Sans SC',sans-serif;font-size:15px;line-height:1.55;-webkit-text-size-adjust:100%;}
body{padding:16px 16px 28px;box-sizing:border-box;}
h1,h2,h3{color:var(--text);margin:0 0 8px;}h1{font-size:22px;}h2{font-size:18px;}h3{font-size:16px;}
p{margin:0 0 10px;color:var(--muted);}
button{font:inherit;border:1px solid var(--border);background:var(--surface);color:var(--text);border-radius:999px;padding:10px 16px;margin:4px 4px 4px 0;cursor:pointer;font-weight:600;}
button.primary{background:var(--accent);color:#fff;border-color:transparent;}
button:disabled{opacity:.5;}
input,textarea,select{font:inherit;background:var(--surface);color:var(--text);border:1px solid var(--border);border-radius:12px;padding:9px 11px;box-sizing:border-box;max-width:100%;}
.card{background:var(--surface);border:1px solid var(--border);border-radius:18px;padding:14px;margin:10px 0;}
.row{display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap;}
.muted{color:var(--muted);font-size:13px;}
.err{color:#ff9c8f;font-size:13px;white-space:pre-wrap;}
.badge{display:inline-block;background:var(--surface);border:1px solid var(--border);border-radius:999px;padding:2px 9px;font-size:12px;color:var(--muted);margin-right:5px;}
pre{white-space:pre-wrap;word-break:break-word;font-size:12px;background:var(--surface);border:1px solid var(--border);border-radius:12px;padding:10px;overflow:auto;max-height:240px;}
</style>
<script>
window.__novaPluginErrors = [];
window.__novaPluginFail = function(msg){
  try{ msg = String(msg||'未知脚本错误').slice(0,280); window.__novaPluginErrors.push(msg); if(window.NovaNative){ NovaNative.reportError(msg); } }catch(e){}
};
window.addEventListener('error', function(e){ window.__novaPluginFail(e && (e.message || (e.error && e.error.message) || '脚本错误')); }, true);
window.addEventListener('unhandledrejection', function(e){ var r=e && e.reason; window.__novaPluginFail('未处理的 Promise 拒绝: ' + ((r && (r.message || r)) || '未知原因')); });
window.Nova = {
  call: function(tool, args){
    try { return Promise.resolve(NovaNative.call(String(tool), JSON.stringify(args || {}))); }
    catch(e){ return Promise.reject(e); }
  },
  toast: function(text){ try { NovaNative.toast(String(text)); } catch(e){} },
  close: function(){ try { NovaNative.close(); } catch(e){} }
};
</script>
</head><body>
$code
</body></html>"""
}
