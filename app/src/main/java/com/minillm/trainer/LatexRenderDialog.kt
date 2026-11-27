package com.minillm.trainer

import android.app.Dialog
import android.content.Context
import android.view.Window
import android.webkit.WebView
import org.json.JSONObject

/** 用本地离线 KaTeX 在 WebView 里渲染 LaTeX（不联网）。 */
class LatexRenderDialog(context: Context, latex: String) : Dialog(context) {

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val web = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            settings.blockNetworkLoads = true
        }
        setContentView(web)

        // 生成安全的 JS 字符串字面量（含引号，自动转义特殊字符）
        val latexJson = JSONObject.quote(latex)
        val html = """
            <!DOCTYPE html><html><head>
            <meta charset="utf-8">
            <link rel="stylesheet" href="katex.min.css">
            <script src="katex.min.js"></script>
            </head>
            <body style="margin:0;padding:16px;background:#ffffff;">
            <div id="out"></div>
            <script>
            try {
              katex.render($latexJson, document.getElementById("out"),
                {throwOnError:false, displayMode:true});
            } catch(e) { document.getElementById("out").textContent = e.toString(); }
            </script>
            </body></html>
        """.trimIndent()
        web.loadDataWithBaseURL(
            "file:///android_asset/katex/", html, "text/html", "UTF-8", null
        )
    }
}
