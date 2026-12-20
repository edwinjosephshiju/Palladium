package com.example.ui.webview

import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject

class AniSugeJsBridge(
    private val onEditableFocusedChanged: (Boolean) -> Unit,
    private val onSnapshotCaptured: (String) -> Unit,
    private val onGoogleAccountDetected: (name: String?, email: String?, avatarUrl: String?) -> Unit = { _, _, _ -> }
) {
    @JavascriptInterface
    fun setEditableFocused(focused: Boolean) {
        onEditableFocusedChanged(focused)
    }

    @JavascriptInterface
    fun deliverHtmlSnapshot(html: String) {
        if (html.isNotBlank()) {
            onSnapshotCaptured(html)
        }
    }

    @JavascriptInterface
    fun reportGoogleAccount(name: String?, email: String?, avatarUrl: String?) {
        onGoogleAccountDetected(name, email, avatarUrl)
    }
}

object AppShellInjector {

    private const val UX_STYLE_CSS = """
html, body, body *:not(input):not(textarea):not(select):not([contenteditable="true"]):not([contenteditable="true"] *):not([role="textbox"]) {
  -webkit-user-select: none !important;
  user-select: none !important;
  -webkit-touch-callout: none !important;
  -webkit-tap-highlight-color: transparent !important;
}
img, a, video, svg {
  -webkit-user-drag: none !important;
  user-drag: none !important;
}
input, textarea, [contenteditable="true"], [contenteditable="true"] *, [role="textbox"], select {
  -webkit-user-select: text !important;
  user-select: text !important;
  -webkit-touch-callout: default !important;
}
"""

    fun injectHardening(
        webView: WebView,
        textLockEnabled: Boolean,
        cosmeticCss: String
    ) {
        val uxCssQuoted = JSONObject.quote(if (textLockEnabled) UX_STYLE_CSS else "")
        val cosmeticQuoted = JSONObject.quote(cosmeticCss)
        val lockFlag = if (textLockEnabled) "true" else "false"

        val script = """
(function() {
  window.__anisugeTextLockEnabled = $lockFlag;

  function ensureStyle(id, cssText) {
    var existing = document.getElementById(id);
    if (!cssText) {
      if (existing) existing.remove();
      return;
    }
    if (!existing) {
      existing = document.createElement('style');
      existing.id = id;
      (document.head || document.documentElement).appendChild(existing);
    }
    if (existing.textContent !== cssText) {
      existing.textContent = cssText;
    }
  }

  var uxCss = $uxCssQuoted;
  var cosmeticCss = $cosmeticQuoted;
  window.__anisugeUxCss = uxCss;
  window.__anisugeCosmeticCss = cosmeticCss;
  ensureStyle('anisuge-native-ux', uxCss);
  ensureStyle('ubol-cosmetic', cosmeticCss);

  if (window.__anisugeUxLocked) return;
  window.__anisugeUxLocked = true;

  var isEditable = function(el) {
    return el && el.closest && el.closest('input, textarea, [contenteditable="true"], [role="textbox"], select');
  };

  document.addEventListener('contextmenu', function(e) {
    if (window.__anisugeTextLockEnabled && !isEditable(e.target)) {
      e.preventDefault();
      e.stopPropagation();
    }
  }, true);

  document.addEventListener('selectstart', function(e) {
    if (window.__anisugeTextLockEnabled && !isEditable(e.target)) {
      e.preventDefault();
    }
  }, true);

  document.addEventListener('dragstart', function(e) {
    if (window.__anisugeTextLockEnabled && !isEditable(e.target)) {
      e.preventDefault();
    }
  }, true);

  document.addEventListener('focusin', function(e) {
    if (window.AniSugeBridge) {
      window.AniSugeBridge.setEditableFocused(!!isEditable(e.target));
    }
  }, true);

  document.addEventListener('focusout', function() {
    if (window.AniSugeBridge) {
      window.AniSugeBridge.setEditableFocused(false);
    }
  }, true);

  if (!window.__anisugeObserver && document.documentElement) {
    window.__anisugeObserver = new MutationObserver(function() {
      if (window.__anisugeTextLockEnabled && window.__anisugeUxCss && !document.getElementById('anisuge-native-ux')) {
        ensureStyle('anisuge-native-ux', window.__anisugeUxCss);
      }
      if (window.__anisugeCosmeticCss && !document.getElementById('ubol-cosmetic')) {
        ensureStyle('ubol-cosmetic', window.__anisugeCosmeticCss);
      }
    });
    window.__anisugeObserver.observe(document.documentElement, { childList: true, subtree: true });
  }
})();
""".trimIndent()

        webView.evaluateJavascript(script, null)
    }

    fun requestVideoFullscreenJs(webView: WebView) {
        val js = """
(function() {
  var v = document.querySelector('video');
  if (v && v.requestFullscreen && !document.fullscreenElement) {
    v.requestFullscreen().catch(function(){});
  } else {
    var fsBtn = document.querySelector('[aria-label*="Fullscreen" i], .jw-icon-fullscreen, .plyr__control[data-plyr="fullscreen"], .vjs-fullscreen-control');
    if (fsBtn) fsBtn.click();
  }
})();
""".trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun captureHomeSnapshot(webView: WebView) {
        val js = """
(function() {
  try {
    var clone = document.documentElement.cloneNode(true);
    var removeSelectors = [
      'script',
      'noscript',
      'iframe',
      'style#anisuge-native-ux',
      'style#ubol-cosmetic'
    ];
    removeSelectors.forEach(function(sel) {
      clone.querySelectorAll(sel).forEach(function(el) { el.remove(); });
    });
    var html = '<!DOCTYPE html>\n' + clone.outerHTML;
    if (window.AniSugeBridge) {
      window.AniSugeBridge.deliverHtmlSnapshot(html);
    }
  } catch (e) {}
})();
""".trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun extractGoogleAccountProfile(webView: WebView) {
        val js = """
(function() {
  try {
    var avatar = null;
    var imgs = document.querySelectorAll('img');
    for (var i = 0; i < imgs.length; i++) {
      var src = imgs[i].getAttribute('src') || '';
      if (src.indexOf('googleusercontent.com/') !== -1 &&
          (src.indexOf('/a/') !== -1 || src.indexOf('/a-/') !== -1 || src.indexOf('=s') !== -1)) {
        avatar = src.indexOf('//') === 0 ? ('https:' + src) : src;
        break;
      }
    }
    var email = null;
    var emailEl = document.querySelector('[data-email], [data-identifier]');
    if (emailEl) {
      email = emailEl.getAttribute('data-email') || emailEl.getAttribute('data-identifier');
    }
    var name = null;
    var h1 = document.querySelector('h1');
    if (h1 && h1.textContent) {
      var t = h1.textContent.trim();
      if (t.indexOf('Welcome, ') === 0) name = t.substring(9).trim();
    }
    if (!email && document.body && document.body.innerText) {
      var m = document.body.innerText.match(/[A-Za-z0-9._%+-]+@gmail\.com/);
      if (m) email = m[0];
    }
    if (window.AniSugeBridge && (avatar || email || name)) {
      window.AniSugeBridge.reportGoogleAccount(name || '', email || '', avatar || '');
    }
  } catch (e) {}
})();
""".trimIndent()
        webView.evaluateJavascript(js, null)
    }
}
