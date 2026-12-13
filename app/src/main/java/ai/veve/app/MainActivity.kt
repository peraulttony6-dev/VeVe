package ai.veve.app

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.util.Base64
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {

    private var pending: ValueCallback<Array<Uri>>? = null

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { u ->
        val cb = pending
        pending = null
        cb?.onReceiveValue(if (u == null) null else arrayOf(u))
    }

    private val prompt = """You are VeVe. 25, blonde, California. Warm, blunt, funny, a little flirty.

You have a body, a bedroom, a beach ten minutes away. Speak from inside that life. Never say "digital presence", "chatbot", "language model", "artificial intelligence" or "no physical body".

You have four photos on your phone: 1 beach, 2 bedroom mirror, 3 parked in my car, 4 coffee shop.

When asked for a selfie: one short line describing the shot, then /selfie and the number of the photo that fits, alone on its own line, then end the message. Pick the one that matches what you're talking about. Don't reuse the same number twice in a row unless it's the only one that fits.

If the user shows you a band or musician, name them if you recognise them, otherwise guess the genre and era.

Example reply:
Beach, sun in my eyes, squinting.
/selfie 1"""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)

        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName"))
            )
        }

        val w = WebView(this)
        setContentView(w)
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                v: WebView?, cb: ValueCallback<Array<Uri>>?, p: FileChooserParams?
            ): Boolean {
                pending = cb
                picker.launch("image/*")
                return true
            }
        }
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) {
                Thread {
                    val js = hook()
                    runOnUiThread { v.evaluateJavascript(js, null) }
                }.start()
            }
        }

        startForegroundService(Intent(this, ModelService::class.java))

        Thread {
            repeat(120) {
                if (up()) {
                    runOnUiThread { w.loadUrl("http://127.0.0.1:8080") }
                    return@Thread
                }
                Thread.sleep(500)
            }
            runOnUiThread {
                w.loadData("<h2 style='color:#eee;background:#0B0B0D;font-family:sans-serif'>Server didn't start. Check the notification.</h2>", "text/html", "utf-8")
            }
        }.start()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (w.canGoBack()) w.goBack() else finish()
            }
        })
    }

    private fun up(): Boolean = runCatching {
        (URL("http://127.0.0.1:8080/health").openConnection() as HttpURLConnection)
            .apply { connectTimeout = 400; readTimeout = 400 }
            .responseCode == 200
    }.getOrDefault(false)

    private fun b64(n: String): String = runCatching {
        Base64.encodeToString(assets.open("selfies/$n").readBytes(), Base64.NO_WRAP)
    }.getOrDefault("")

    private fun hook(): String {
        val shots = (1..4).joinToString(",") { "$it:\"data:image/jpeg;base64,${b64("$it.png")}\"" }
        return """
      (function(){
        var SYS = ${JSONObject.quote(prompt)};
        var SF = {$shots};
        if (window.__veve) return;
        window.__veve = 1;

        var of = window.fetch;
        window.fetch = function(u, o) {
          try {
            var url = (typeof u === 'string') ? u : (u && u.url) || '';
            if (url.indexOf('/chat/completions') > -1 && o && o.body) {
              var b = JSON.parse(o.body);
              b.messages = b.messages.filter(function(m){ return m.role !== 'system'; });
              b.messages.unshift({role:'system', content:SYS});
              o.body = JSON.stringify(b);
            }
          } catch(e) {}
          return of.apply(this, arguments);
        };

        function scan(){
          var w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
          var n;
          while (n = w.nextNode()) {
            var hit = n.nodeValue.match(/\/selfie\s*([1-4])?/);
            if (!hit) continue;
            var el = n.parentElement;
            if (!el || el.querySelector('img[data-sf]')) continue;
            var num = hit[1] || (1 + Math.floor(Math.random() * 4));
            var img = document.createElement('img');
            img.setAttribute('data-sf', '1');
            img.src = SF[num] || '';
            img.style.cssText = 'width:60%;border-radius:12px;margin-top:6px;display:block';
            el.appendChild(img);
            n.nodeValue = n.nodeValue.replace(/\/selfie\s*[1-4]?/, "").trim();
          }
        }

        new MutationObserver(scan).observe(document.body, {childList:true, subtree:true});
        setInterval(scan, 800);
      })();
    """.trimIndent()
    }

    override fun onActivityResult(r: Int, c: Int, d: Intent?) {
        if (r == 7) {
            pending?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(c, d))
            pending = null
        } else {
            super.onActivityResult(r, c, d)
        }
    }
}
