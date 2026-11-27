package com.shunnoscan.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Small view toolkit for the Cupertino style UI: platform Views only, no layout inflation, no
 * AndroidX. Sizes follow the iOS type ramp (large title 34, headline 17, subhead 15, footnote 13).
 */
internal object Ui {

    val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

    fun Context.dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    fun Context.dp(v: Int): Int = dp(v.toFloat())

    fun Context.color(id: Int): Int = getColor(id)

    fun Context.rounded(fill: Int, radiusDp: Float, stroke: Int = 0, strokeDp: Float = 0f): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(radiusDp).toFloat()
            setColor(fill)
            if (strokeDp > 0f) setStroke(dp(strokeDp), stroke)
        }

    /** Rounded background with a bounded press ripple. */
    fun Context.pressable(fill: Int, radiusDp: Float, stroke: Int = 0, strokeDp: Float = 0f): Drawable {
        val shape = rounded(fill, radiusDp, stroke, strokeDp)
        val mask = rounded(0xFFFFFFFF.toInt(), radiusDp)
        return RippleDrawable(ColorStateList.valueOf(0x33808080), shape, mask)
    }

    fun Context.label(sizeSp: Float, colorRes: Int = R.color.label, face: Typeface = Typeface.DEFAULT): TextView =
        TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color(colorRes))
            typeface = face
            includeFontPadding = true
        }

    /** Capsule button: filled (accent background) or tinted (accent text on a gray fill). */
    fun Context.capsule(text: CharSequence, filled: Boolean, sizeSp: Float = 15f, textColorRes: Int = R.color.accent): TextView =
        label(sizeSp, if (filled) R.color.on_accent else textColorRes, MEDIUM).apply {
            this.text = text
            gravity = Gravity.CENTER
            maxLines = 1
            minHeight = dp(36)
            setPadding(dp(14), dp(7), dp(14), dp(7))
            background = pressable(if (filled) color(R.color.accent) else color(R.color.fill), 50f)
            isClickable = true
            isFocusable = true
        }

    fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight)

    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun View.margins(l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): View {
        (layoutParams as? ViewGroup.MarginLayoutParams)?.setMargins(l, t, r, b)
        return this
    }

    fun Context.vertical(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun Context.horizontal(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
}
