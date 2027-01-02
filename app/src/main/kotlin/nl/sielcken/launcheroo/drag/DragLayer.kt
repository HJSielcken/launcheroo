package nl.sielcken.launcheroo.drag

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.hypot

/**
 * The root of the launcher. After a long press it takes over the finger from whatever view is
 * below it, so an icon can be dragged from the drawer, search or a folder to the home screen.
 */
@SuppressLint("ViewConstructor")
class DragLayer(context: Context) : FrameLayout(context) {

    /** One long press. It becomes a drag once the finger moves. */
    interface Session {
        /** What follows the finger, if anything. */
        val image: Bitmap?

        /** The finger started moving. */
        fun onDragStart()
        fun onDragMove(x: Float, y: Float)

        /** The finger was lifted after moving. */
        fun onDrop(x: Float, y: Float)

        /** The finger was lifted without moving: show a menu instead. */
        fun onReleasedInPlace()
        fun onCancel()
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 220 }
    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * resources.displayMetrics.density
        color = 0xCCFFFFFF.toInt()
    }
    private var session: Session? = null
    private var moving = false
    private var startX = 0f
    private var startY = 0f

    /** Where the last touch was. */
    var touchX = 0f
        private set
    var touchY = 0f
        private set

    /** Outline of the place where the item would land, in this view's coordinates. */
    var dropOutline: RectF? = null
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    fun startSession(newSession: Session) {
        session?.onCancel()
        session = newSession
        moving = false
        startX = touchX
        startY = touchY
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        touchX = event.x
        touchY = event.y
        val active = session ?: return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!moving && hypot(touchX - startX, touchY - startY) > touchSlop) {
                    moving = true
                    cancelChildren(event)
                    active.onDragStart()
                }
                if (moving) active.onDragMove(touchX, touchY)
                invalidate()
            }

            MotionEvent.ACTION_UP -> {
                end()
                if (moving) {
                    active.onDrop(touchX, touchY)
                } else {
                    cancelChildren(event)
                    active.onReleasedInPlace()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                end()
                cancelChildren(event)
                active.onCancel()
            }
        }
        return true
    }

    private fun end() {
        session = null
        dropOutline = null
        invalidate()
    }

    /** The view that received the long press should not also see a tap. */
    private fun cancelChildren(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val image = session?.image?.takeIf { moving } ?: return
        dropOutline?.let {
            val radius = 16 * resources.displayMetrics.density
            canvas.drawRoundRect(it, radius, radius, targetPaint)
        }
        canvas.drawBitmap(image, touchX - image.width / 2f, touchY - image.height / 2f, imagePaint)
    }

    override fun onDescendantInvalidated(child: View, target: View) {
        super.onDescendantInvalidated(child, target)
        if (moving && session != null) invalidate()
    }
}
