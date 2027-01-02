package nl.sielcken.launcheroo.drag

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.core.animation.doOnEnd
import nl.sielcken.launcheroo.ui.PopupMenuView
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

        /** Where the image is in this view when it is picked up. */
        val from: RectF?

        /** The long press itself: the moment to show a menu. */
        fun onHold()

        /** The finger started moving. */
        fun onDragStart()
        fun onDragMove(x: Float, y: Float)

        /** The finger was lifted after moving. Returns where the image goes, or null when it has no place. */
        fun onDrop(x: Float, y: Float): RectF?

        /** After [onDrop]: the image fades on its way, because something else shows it there. */
        val fades: Boolean get() = false

        /** The image arrived. It stays visible until [done] is called. */
        fun onLanded(done: () -> Unit)
        fun onCancel()
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * resources.displayMetrics.density
        color = 0xCCFFFFFF.toInt()
    }
    private var session: Session? = null
    private var moving = false
    private var touching = false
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

    // The picked up image, which goes on moving for a moment after the finger is gone.
    private var image: Bitmap? = null
    private var centerX = 0f
    private var centerY = 0f
    private var size = 1f

    /** From the middle of the image to the finger. */
    private var grabX = 0f
    private var grabY = 0f
    private var lift: ValueAnimator? = null
    private var grab: ValueAnimator? = null
    private var landing: Landing? = null

    fun startSession(newSession: Session) {
        session?.onCancel()
        landing?.finish()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        // A screen reader can long press without a finger on the screen.
        if (!touching) return newSession.onHold()
        session = newSession
        moving = false
        startX = touchX
        startY = touchY
        image = newSession.image
        newSession.from?.let {
            centerX = it.centerX()
            centerY = it.centerY()
        } ?: run {
            centerX = touchX
            centerY = touchY
        }
        grabX = touchX - centerX
        grabY = touchY - centerY
        size = 1f
        image?.let { picture ->
            // A widget is large enough to see that it is loose.
            val lifted = if (picture.width > width / 3) LIFTED_WIDGET_SIZE else LIFTED_SIZE
            lift = animate(LIFT_MS) { size = 1 + (lifted - 1) * it }
        }
        newSession.onHold()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        touchX = event.x
        touchY = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> touching = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = false
        }
        val active = session ?: return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!moving && hypot(touchX - startX, touchY - startY) > touchSlop) {
                    moving = true
                    cancelChildren(event)
                    active.onDragStart()
                    centreOnFinger()
                }
                if (moving) {
                    centerX = touchX - grabX
                    centerY = touchY - grabY
                    active.onDragMove(touchX, touchY)
                }
                invalidate()
            }

            MotionEvent.ACTION_UP -> {
                end()
                if (moving) {
                    land(active, active.onDrop(touchX, touchY))
                } else {
                    cancelChildren(event)
                    putDown()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                end()
                cancelChildren(event)
                active.onCancel()
                putDown()
            }
        }
        return true
    }

    private fun end() {
        session = null
        dropOutline = null
        lift?.cancel()
        grab?.cancel()
        invalidate()
    }

    /** The image was picked up by an edge, and moves until the finger is in its middle. */
    private fun centreOnFinger() {
        val x = grabX
        val y = grabY
        grab = animate(GRAB_MS) {
            grabX = x * (1 - it)
            grabY = y * (1 - it)
            centerX = touchX - grabX
            centerY = touchY - grabY
        }
    }

    /** The image never left its place. */
    private fun putDown() {
        if (image == null) return
        val lifted = size
        landing = Landing(null).also { now ->
            now.animator = animate(PUT_DOWN_MS) { size = lifted + (1 - lifted) * it }
            now.animator?.doOnEnd { now.finish() }
        }
    }

    private fun land(from: Session, place: RectF?) {
        val picture = image ?: return
        val startX = centerX
        val startY = centerY
        val startSize = size
        landing = Landing(from).also { now ->
            now.animator = animate(if (place == null) PUT_DOWN_MS else LAND_MS) {
                if (place == null) {
                    size = startSize * (1 - 0.4f * it)
                    imagePaint.alpha = (255 * (1 - it)).toInt()
                } else {
                    centerX = startX + (place.centerX() - startX) * it
                    centerY = startY + (place.centerY() - startY) * it
                    size = startSize + (place.width() / picture.width - startSize) * it
                    if (from.fades) imagePaint.alpha = (255 * (1 - it)).toInt()
                }
            }
            now.animator?.doOnEnd { now.arrive() }
        }
    }

    private inner class Landing(private val of: Session?) {
        var animator: ValueAnimator? = null
        private var arrived = false

        fun arrive() {
            if (arrived) return
            arrived = true
            if (of == null) finish() else of.onLanded(::finish)
        }

        fun finish() {
            if (landing !== this) return
            landing = null
            animator?.cancel()
            image = null
            imagePaint.alpha = 255
            invalidate()
            if (!arrived) {
                arrived = true
                of?.onLanded {}
            }
        }
    }

    private fun animate(time: Long, onStep: (Float) -> Unit) = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = time
        interpolator = SETTLE
        addUpdateListener {
            onStep(it.animatedValue as Float)
            invalidate()
        }
        start()
    }

    /** The view that received the long press should not also see a tap. */
    private fun cancelChildren(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    /** Where [bounds], counted from the top left of [view], are in this view. */
    fun placeOf(view: View, bounds: Rect): RectF {
        val there = IntArray(2).also(view::getLocationOnScreen)
        val here = IntArray(2).also(::getLocationOnScreen)
        return RectF(bounds).apply { offset((there[0] - here[0]).toFloat(), (there[1] - here[1]).toFloat()) }
    }

    private var imageDrawn = false

    override fun dispatchDraw(canvas: Canvas) {
        imageDrawn = false
        super.dispatchDraw(canvas)
        if (!imageDrawn) drawImage(canvas)
    }

    /** The menu of what was picked up goes over its image. */
    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child is PopupMenuView) {
            drawImage(canvas)
            imageDrawn = true
        }
        return super.drawChild(canvas, child, drawingTime)
    }

    private fun drawImage(canvas: Canvas) {
        val image = image ?: return
        dropOutline?.let {
            val radius = 16 * resources.displayMetrics.density
            canvas.drawRoundRect(it, radius, radius, targetPaint)
        }
        canvas.save()
        canvas.translate(centerX, centerY)
        canvas.scale(size, size)
        canvas.drawBitmap(image, -image.width / 2f, -image.height / 2f, imagePaint)
        canvas.restore()
    }

    private companion object {
        const val LIFTED_SIZE = 1.12f
        const val LIFTED_WIDGET_SIZE = 1.03f
        const val LIFT_MS = 150L
        const val GRAB_MS = 150L
        const val PUT_DOWN_MS = 150L
        const val LAND_MS = 260L

        /** Fast at first, then slowing down for long. */
        val SETTLE = PathInterpolator(0.2f, 0.7f, 0.1f, 1f)
    }
}
