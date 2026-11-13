package com.subtube.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The full-screen "Keep your promise" cover, drawn straight over the blocked app or page by the
 * accessibility service. It needs no extra permission and does not depend on starting an activity
 * from the background, which several phone makers silently refuse.
 */
class BlockOverlay(private val service: AccessibilityService) {
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    internal var view: View? = null
        private set
    var current: Verdict? = null
        private set

    val isShown get() = view != null

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), service.resources.displayMetrics).toInt()

    fun show(verdict: Verdict, onPrimary: () -> Unit, onOpenSubTube: (() -> Unit)?) {
        if (current == verdict && view != null) return
        hide()
        val built = build(verdict, onPrimary, onOpenSubTube)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Not focusable: the app underneath stays the "current" one, so we can tell when it is gone.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        )
        if (Build.VERSION.SDK_INT >= 28) params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        try {
            wm.addView(built, params)
            view = built
            current = verdict
        } catch (_: Exception) {
            view = null
            current = null
        }
    }

    fun hide() {
        view?.let { runCatching { wm.removeViewImmediate(it) } }
        view = null
        current = null
    }

    private fun text(s: String, sizeSp: Float, color: Int, bold: Boolean = false) = TextView(service).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun build(v: Verdict, onPrimary: () -> Unit, onOpenSubTube: (() -> Unit)?): View {
        val root = FrameLayout(service).apply {
            // Opaque, so nothing of the blocked page shows through; every touch stops here.
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF1A1508.toInt(), 0xFF070707.toInt(), 0xFF070707.toInt()))
            isClickable = true
            setPadding(dp(28), dp(64), dp(28), dp(56))
        }

        val center = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val danger = v.kind != Kind.TEST
        val tint = if (danger) 0xFFDDBD72.toInt() else 0xFF86C7A0.toInt()
        center.addView(ImageView(service).apply {
            setImageResource(R.drawable.ic_lock)
            setColorFilter(tint)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor((tint and 0x00FFFFFF) or 0x24000000) }
            setPadding(dp(22), dp(22), dp(22), dp(22))
        }, LinearLayout.LayoutParams(dp(84), dp(84)))
        center.addView(text(if (danger) "Keep your promise" else "The blocker is working", 28f, 0xFFF6F1E7.toInt()).apply { setPadding(0, dp(28), 0, 0); typeface = Typeface.SERIF })
        center.addView(text(if (danger) "${v.what} is blocked" else v.what, 17f, 0xFFF6F1E7.toInt()).apply { setPadding(0, dp(12), 0, 0) })
        center.addView(text(v.reason, 15f, 0xFF9C968B.toInt()).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(dp(3).toFloat(), 1f) })
        root.addView(center, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        val bottom = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        bottom.addView(text(primaryLabel(v.kind), 16f, 0xFF1A1305.toInt(), bold = true).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFFEFD794.toInt(), 0xFFC9A24B.toInt())).apply { cornerRadius = dp(16).toFloat() }
            setPadding(0, dp(16), 0, dp(16))
            setOnClickListener { onPrimary() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (onOpenSubTube != null) bottom.addView(text("Open SubTube instead", 15f, 0xFF9C968B.toInt()).apply {
            setPadding(0, dp(16), 0, dp(8))
            setOnClickListener { onOpenSubTube() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        return root
    }

    companion object {
        fun primaryLabel(kind: Kind) = when (kind) {
            Kind.APP -> "Close app"
            Kind.SITE -> "Close tab"
            Kind.FEED -> "Go back"
            Kind.SYSTEM -> "Close"
            Kind.TEST -> "Got it"
        }
    }
}
