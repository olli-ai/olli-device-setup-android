package ai.olli.devicesetup.sample.ui

import android.app.Activity
import android.graphics.Rect
import android.view.View
import android.widget.ScrollView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Edge-to-edge form screens (Login, Organization, Onboarding): pads this ScrollView with the system
 * bars, display cutout and keyboard (the layout sets clipToPadding=false), so its viewport ends above
 * the keyboard and the whole form can be scrolled; the focused field is scrolled into view when the
 * keyboard opens and when the focus moves (Next).
 */
fun ScrollView.fitAboveKeyboard(activity: Activity) {
    val scroll = this
    val base = Rect(paddingLeft, paddingTop, paddingRight, paddingBottom)
    ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        v.setPadding(base.left + bars.left, base.top + bars.top, base.right + bars.right, base.bottom + maxOf(bars.bottom, ime.bottom))
        if (insets.isVisible(WindowInsetsCompat.Type.ime())) v.post { scrollToFocused(activity) }
        insets
    }
    viewTreeObserver.addOnGlobalFocusChangeListener { _, _ -> post { scrollToFocused(activity) } }
}

/** Scrolls so the focused field and the line under it (hint / error) sit inside the viewport. */
private fun ScrollView.scrollToFocused(activity: Activity) {
    val focused = activity.currentFocus ?: return
    if (!isDescendant(focused)) return
    val r = Rect()
    focused.getDrawingRect(r)
    offsetDescendantRectToMyCoords(focused, r)
    val margin = (48 * resources.displayMetrics.density).toInt()
    val visibleTop = scrollY + paddingTop
    val visibleBottom = scrollY + height - paddingBottom
    val dy = when {
        r.bottom + margin > visibleBottom -> r.bottom + margin - visibleBottom
        r.top < visibleTop -> r.top - visibleTop
        else -> 0
    }
    if (dy != 0) smoothScrollBy(0, dy)
}

private fun ScrollView.isDescendant(view: View): Boolean {
    var p = view.parent
    while (p != null) {
        if (p === this) return true
        p = p.parent
    }
    return false
}
