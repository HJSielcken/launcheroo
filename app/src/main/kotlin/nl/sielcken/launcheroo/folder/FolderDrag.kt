package nl.sielcken.launcheroo.folder

import android.graphics.Bitmap
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.drag.DragLayer

/** Dragging inside a folder changes the order; leaving the window continues as [outside] over home. */
class FolderDrag(
    private val overlay: FolderOverlay,
    private val app: App,
    private val outside: DragLayer.Session,
) : DragLayer.Session {
    private var left = false

    override val image: Bitmap? get() = outside.image

    override fun onDragStart() = Unit

    override fun onDragMove(x: Float, y: Float) {
        if (!left && overlay.reorder(app, x, y)) return
        if (!left) {
            left = true
            outside.onDragStart()
        }
        outside.onDragMove(x, y)
    }

    override fun onDrop(x: Float, y: Float) = if (left) outside.onDrop(x, y) else overlay.endReorder()

    override fun onReleasedInPlace() = outside.onReleasedInPlace()

    override fun onCancel() = if (left) outside.onCancel() else overlay.endReorder()
}
