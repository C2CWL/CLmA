package com.clma.app.ui.components.richtext

import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.JavascriptInterface
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dokar.sonner.ToastType
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Download01
import me.rerere.hugeicons.stroke.View
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.components.webview.WEB_VIEW_ASSET_URL
import com.clma.app.ui.components.webview.WEB_VIEW_BASE_URL
import com.clma.app.ui.components.webview.WebView
import com.clma.app.ui.components.webview.WebViewContentCache
import com.clma.app.ui.components.webview.rememberWebViewState
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.utils.escapeHtml
import com.clma.app.utils.exportImage
import com.clma.app.utils.toCssHex
import android.app.Activity
import android.content.Context

@Composable
fun Mermaid(
    code: String,
    modifier: Modifier = Modifier,
) {
    val palette = MaterialTheme.colorScheme
    val dark = LocalDarkMode.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val messages = LocalToaster.current
    val navigation = LocalNavController.current

    val bridge = remember {
        MermaidInterface { encoded ->
            runCatching {
                if (activity != null) context.saveDiagram(activity, encoded)
                messages.show(context.getString(R.string.mermaid_export_success), type = ToastType.Success)
            }.onFailure { failure ->
                failure.printStackTrace()
                messages.show(context.getString(R.string.mermaid_export_failed), type = ToastType.Error)
            }
        }
    }
    val document = remember(code, palette, dark) { palette.diagramDocument(code) }
    val browser = rememberWebViewState(
        data = document,
        baseUrl = WEB_VIEW_BASE_URL,
        mimeType = "text/html",
        encoding = "UTF-8",
        interfaces = mapOf("AndroidInterface" to bridge),
        settings = {
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        },
    )

    Column(modifier) {
        WebView(state = browser, modifier = Modifier.clip(RoundedCornerShape(4.dp)).height(200.dp))
        if (activity != null) {
            DiagramActions(
                modifier = Modifier.align(Alignment.End).padding(4.dp),
                preview = {
                    val id = WebViewContentCache.store(context.cacheDir, document)
                    navigation.navigate(Screen.WebView(contentId = id))
                },
                download = { browser.webView?.evaluateJavascript("exportSvgToPng();", null) },
            )
        }
    }
}

@Composable
private fun DiagramActions(modifier: Modifier, preview: () -> Unit, download: () -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        IconButton(onClick = preview) {
            Icon(HugeIcons.View, stringResource(R.string.code_block_preview))
        }
        IconButton(onClick = download) {
            Icon(HugeIcons.Download01, stringResource(R.string.mermaid_export))
        }
    }
}

private class MermaidInterface(private val receive: (String) -> Unit) {
    @JavascriptInterface
    fun exportImage(base64Image: String) {
        receive(base64Image)
    }
}

private fun Context.saveDiagram(activity: Activity, encoded: String) {
    try {
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        exportImage(activity, image, "mermaid_${System.currentTimeMillis()}.png")
    } catch (failure: Exception) {
        failure.printStackTrace()
    }
}

private fun ColorScheme.diagramDocument(source: String): String {
    val paper = background.toCssHex()
    val ink = onBackground.toCssHex()
    val main = primaryContainer.toCssHex()
    val second = secondaryContainer.toCssHex()
    val third = tertiaryContainer.toCssHex()
    val node = surface.toCssHex()
    val contrast = onPrimaryContainer.toCssHex()

    return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta charset="UTF-8">
            <meta name="viewport" content="width=1024">
            <script src="$WEB_VIEW_ASSET_URL/html/mermaid.min.js"></script>
            <style>
                body { margin: 0; padding: 0; display: flex; justify-content: center; background-color: $paper; }
                .mermaid { padding: 8px; width: fit-content; min-width: 100%; }
                .mermaid svg { background: transparent !important; }
            </style>
        </head>
        <body>
            <pre class="mermaid">
                ${source.escapeHtml()}
            </pre>
            <script>
                mermaid.initialize({
                    startOnLoad: true,
                    theme: 'base',
                    themeVariables: {
                        primaryColor: '$main', primaryTextColor: '$contrast', primaryBorderColor: '$main',
                        secondaryColor: '$second', secondaryTextColor: '${onSecondaryContainer.toCssHex()}',
                        secondaryBorderColor: '$second',
                        tertiaryColor: '$third', tertiaryTextColor: '${onTertiaryContainer.toCssHex()}',
                        tertiaryBorderColor: '$third',
                        background: '$paper', mainBkg: '$main', secondBkg: '$second',
                        lineColor: '$ink', textColor: '$ink',
                        nodeBkg: '$node', nodeBorder: '$main', clusterBkg: '$node', clusterBorder: '$main',
                        actorBorder: '$main', actorBkg: '$node', actorTextColor: '$ink', actorLineColor: '$main',
                        taskBorderColor: '$main', taskBkgColor: '$main',
                        taskTextLightColor: '$contrast', taskTextDarkColor: '$ink',
                        labelColor: '$ink', errorBkgColor: '${error.toCssHex()}', errorTextColor: '${onError.toCssHex()}'
                    }
                });

                window.exportSvgToPng = function() {
                    function failed() {
                        AndroidInterface.exportImage('');
                    }
                    try {
                        const diagram = document.querySelector('.mermaid svg');
                        if (!diagram) return failed();

                        const output = document.createElement('canvas');
                        const brush = output.getContext('2d');
                        const bounds = diagram.getBoundingClientRect();
                        const ratio = window.devicePixelRatio * 2;
                        output.width = bounds.width * ratio;
                        output.height = bounds.height * ratio;

                        const markup = new XMLSerializer().serializeToString(diagram);
                        const encoded = btoa(unescape(encodeURIComponent(markup)));
                        const raster = new Image();
                        raster.onload = function() {
                            brush.fillStyle = '$paper';
                            brush.fillRect(0, 0, output.width, output.height);
                            brush.drawImage(raster, 0, 0, output.width, output.height);
                            brush.font = '14px Arial';
                            brush.fillStyle = '$ink';
                            brush.fillText('CLmA', 20, output.height - 10);
                            AndroidInterface.exportImage(output.toDataURL('image/png').split(',')[1]);
                        };
                        raster.onerror = failed;
                        raster.src = 'data:image/svg+xml;base64,' + encoded;
                    } catch (failure) {
                        failed();
                    }
                };
            </script>
        </body>
        </html>
    """.trimIndent()
}
