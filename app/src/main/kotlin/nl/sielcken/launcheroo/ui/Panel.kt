package nl.sielcken.launcheroo.ui

import android.view.View
import android.view.ViewGroup

/** Something that opens over the home screen. */
interface Panel {
    val isOpen: Boolean
}

/** Screen readers should only reach the panel that is on top. Call this after a panel opens or closes. */
fun View.panelChanged() {
    val parent = parent as? ViewGroup ?: return
    val children = (0 until parent.childCount).map(parent::getChildAt)
    val top = children.indexOfLast { it is Panel && it.isOpen }
    children.forEachIndexed { index, child ->
        child.importantForAccessibility =
            if (index < top) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }
}
