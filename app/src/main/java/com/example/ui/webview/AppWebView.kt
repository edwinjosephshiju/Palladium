package com.example.ui.webview

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.ActionMode
import android.view.ContextMenu
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import kotlin.math.abs

class AppWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.webViewStyle
) : WebView(context, attrs, defStyleAttr) {

    @Volatile
    var isEditableInputFocused: Boolean = false

    @Volatile
    var textSelectionLockEnabled: Boolean = true
        set(value) {
            field = value
            isLongClickable = !value
            isHapticFeedbackEnabled = !value
        }

    var onTwoFingerTap: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var twoFingerStartTimeMs = 0L
    private var twoFingerCandidate = false
    private var twoFingerMoved = false
    private var p0StartX = 0f
    private var p0StartY = 0f
    private var p1StartX = 0f
    private var p1StartY = 0f

    init {
        setBackgroundColor(0xFF161616.toInt())
        isFocusable = true
        isFocusableInTouchMode = true
        isLongClickable = false
        isHapticFeedbackEnabled = false
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        setOnLongClickListener { textSelectionLockEnabled }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureDefaults(userAgentSuffix: String = "") {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = true
            cacheMode = WebSettings.LOAD_DEFAULT
            val cleanUa = userAgentString
                .replace("; wv)", ")")
                .replace("; wv;", ";")
            userAgentString = if (userAgentSuffix.isNotBlank()) {
                "$cleanUa $userAgentSuffix"
            } else {
                cleanUa
            }
        }
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(this, true)
    }

    override fun onCreateContextMenu(menu: ContextMenu?) {
        if (!textSelectionLockEnabled) {
            super.onCreateContextMenu(menu)
        }
    }

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? {
        if (textSelectionLockEnabled && !isEditableInputFocused) {
            return null
        }
        return super.startActionMode(callback)
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        if (textSelectionLockEnabled && !isEditableInputFocused) {
            return null
        }
        return super.startActionMode(callback, type)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                twoFingerCandidate = false
                twoFingerMoved = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount == 2) {
                    twoFingerCandidate = true
                    twoFingerMoved = false
                    twoFingerStartTimeMs = System.currentTimeMillis()
                    p0StartX = event.getX(0)
                    p0StartY = event.getY(0)
                    p1StartX = event.getX(1)
                    p1StartY = event.getY(1)
                } else {
                    twoFingerCandidate = false
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (twoFingerCandidate && event.pointerCount >= 2) {
                    val d0 = maxOf(abs(event.getX(0) - p0StartX), abs(event.getY(0) - p0StartY))
                    val d1 = maxOf(abs(event.getX(1) - p1StartX), abs(event.getY(1) - p1StartY))
                    if (d0 > touchSlop * 1.75f || d1 > touchSlop * 1.75f) {
                        twoFingerMoved = true
                        twoFingerCandidate = false
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (twoFingerCandidate && !twoFingerMoved && event.pointerCount == 2) {
                    val elapsed = System.currentTimeMillis() - twoFingerStartTimeMs
                    if (elapsed in 10..380) {
                        twoFingerCandidate = false
                        onTwoFingerTap?.invoke()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                twoFingerCandidate = false
            }
        }
        return super.onTouchEvent(event)
    }
}
