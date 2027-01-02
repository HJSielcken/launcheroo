package nl.sielcken.launcheroo.folder

import android.graphics.Bitmap
import android.graphics.RectF
import nl.sielcken.launcheroo.apps.App
import nl.sielcken.launcheroo.drag.DragLayer

/** Dragging inside a folder changes the order; leaving the window continues as [outside] over home. */
class FolderDrag(
    private val overlay: FolderOverlay,
    private val app: App,
    private val outside: DragLayer.Session,
    private val onMoving: () -> Unit,
) : DragLayer.Session {
    private var left = false

    override val image: Bitmap? get() = outside.image

    override val from: RectF? get() = outside.from

    override val fades get() = left && outside.fades

    override fun onHold() = outside.onHold()

    override fun onDragStart() = onMoving()

    override fun onDragMove(x: Float, y: Float) {
        if (!left && overlay.reorder(app, x, y)) return
        if (!left) {
            left = true
            outside.onDragStart()
        }
        outside.onDragMove(x, y)
    }

    override fun onDrop(x: Float, y: Float): RectF? = if (left) outside.onDrop(x, y) else overlay.placeOf(app)

    override fun onLanded(done: () -> Unit) {
        if (left) return outside.onLanded(done)
        overlay.endReorder()
        // The folder draws the icon again in the next frame.
        overlay.postOnAnimation { overlay.postOnAnimation(done) }
    }

    override fun onCancel() = if (left) outside.onCancel() else overlay.endReorder()
}
