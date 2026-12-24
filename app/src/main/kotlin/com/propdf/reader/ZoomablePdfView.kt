
package com.propdf.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.LruCache
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class ZoomablePdfView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private lateinit var manager: PdfDocumentManager
    private lateinit var executor: ExecutorService

    private var pageRatios: List<Float> = emptyList()
    private var pageTops = FloatArray(0)

    private var basePageWidth = 1f
    private var documentHeight = 0f

    private var zoom = 1f
    private var renderZoom = 1f

    private val minZoom = 1f
    private val maxZoom = 4f

    private val transform = Matrix()

    private var translateX = 0f
    private var translateY = 0f

    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private var activePointerId =
        MotionEvent.INVALID_POINTER_ID

    private var scaling = false
    private var wasMultiTouch = false

    // Native Android fling physics
    private val scroller = OverScroller(context)

    private var velocityTracker: VelocityTracker? = null

    private val maximumVelocity =
        ViewConfiguration.get(context).scaledMaximumFlingVelocity

    private val minimumVelocity =
        ViewConfiguration.get(context).scaledMinimumFlingVelocity

    private val pagePaint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
    )

    private val whitePaint = Paint().apply {
        color = Color.WHITE
    }

    private val borderPaint = Paint(
        Paint.ANTI_ALIAS_FLAG
    ).apply {
        color = Color.rgb(215, 219, 225)
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }

    private val pageSpacing =
        12f * resources.displayMetrics.density

    private val bitmapCache = object :
        LruCache<String, Bitmap>(48 * 1024) {

        override fun sizeOf(
            key: String,
            bitmap: Bitmap
        ): Int {
            return bitmap.byteCount / 1024
        }
    }

    private val pendingRenders =
        ConcurrentHashMap.newKeySet<String>()

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {

            override fun onScaleBegin(
                detector: ScaleGestureDetector
            ): Boolean {

                scaling = true
                wasMultiTouch = true

                scroller.forceFinished(true)

                return true
            }

            override fun onScale(
                detector: ScaleGestureDetector
            ): Boolean {

                val oldZoom = zoom

                val newZoom = (
                    oldZoom * detector.scaleFactor
                ).coerceIn(minZoom, maxZoom)

                if (newZoom == oldZoom) return true

                // Document point currently beneath the fingers.
                val documentX = (
                    detector.focusX - translateX
                ) / oldZoom

                val documentY = (
                    detector.focusY - translateY
                ) / oldZoom

                zoom = newZoom

                // Keep the same document point under the fingers.
                translateX = (
                    detector.focusX - documentX * newZoom
                )

                translateY = (
                    detector.focusY - documentY * newZoom
                )

                clampTranslation()
                updateMatrix()
                invalidate()

                return true
            }

            override fun onScaleEnd(
                detector: ScaleGestureDetector
            ) {

                scaling = false

                renderZoom = zoom

                invalidate()
            }
        }
    )

    fun setDocument(
        documentManager: PdfDocumentManager,
        backgroundExecutor: ExecutorService,
        ratios: List<Float>
    ) {

        scroller.forceFinished(true)

        manager = documentManager
        executor = backgroundExecutor
        pageRatios = ratios

        zoom = 1f
        renderZoom = 1f

        translateX = 0f
        translateY = 0f

        bitmapCache.evictAll()
        pendingRenders.clear()

        calculateDocumentLayout()

        updateMatrix()
        invalidate()
    }

    private fun calculateDocumentLayout() {

        basePageWidth = (
            width.takeIf { it > 0 }
                ?: resources.displayMetrics.widthPixels
        ).toFloat().coerceAtLeast(1f)

        pageTops = FloatArray(pageRatios.size)

        var top = 0f

        for (i in pageRatios.indices) {

            pageTops[i] = top

            val ratio = pageRatios[i].coerceAtLeast(0.01f)

            val pageHeight = basePageWidth / ratio

            top += pageHeight + pageSpacing
        }

        documentHeight = max(0f, top - pageSpacing)
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int
    ) {

        super.onSizeChanged(w, h, oldw, oldh)

        if (pageRatios.isEmpty()) return

        calculateDocumentLayout()
        clampTranslation()
        updateMatrix()
    }

    private fun updateMatrix() {

        transform.setValues(
            floatArrayOf(
                zoom, 0f, translateX,
                0f, zoom, translateY,
                0f, 0f, 1f
            )
        )
    }

    private fun clampTranslation() {

        val scaledWidth = basePageWidth * zoom
        val scaledHeight = documentHeight * zoom

        translateX = if (scaledWidth <= width) {

            (width - scaledWidth) / 2f

        } else {

            translateX.coerceIn(
                width - scaledWidth,
                0f
            )
        }

        translateY = if (scaledHeight <= height) {

            (height - scaledHeight) / 2f

        } else {

            translateY.coerceIn(
                height - scaledHeight,
                0f
            )
        }
    }

    override fun onDraw(canvas: Canvas) {

        super.onDraw(canvas)

        canvas.drawColor(Color.rgb(235, 238, 243))

        if (pageRatios.isEmpty()) return

        val visibleDocument = RectF(
            -translateX / zoom,
            -translateY / zoom,
            (width - translateX) / zoom,
            (height - translateY) / zoom
        )

        canvas.save()
        canvas.concat(transform)

        for (i in pageRatios.indices) {

            val pageTop = pageTops[i]

            val pageHeight = (
                basePageWidth /
                    pageRatios[i].coerceAtLeast(0.01f)
            )

            val pageRect = RectF(
                0f,
                pageTop,
                basePageWidth,
                pageTop + pageHeight
            )

            if (
                pageRect.bottom < visibleDocument.top ||
                pageRect.top > visibleDocument.bottom
            ) {
                continue
            }

            canvas.drawRect(pageRect, whitePaint)
            canvas.drawRect(pageRect, borderPaint)

            val renderWidth = getTargetRenderWidth()

            val bitmap = findBitmap(i, renderWidth)

            if (bitmap != null && !bitmap.isRecycled) {

                canvas.drawBitmap(
                    bitmap,
                    null,
                    pageRect,
                    pagePaint
                )

            } else {

                requestPageRender(i, renderWidth)
            }
        }

        canvas.restore()
    }

    private fun getTargetRenderWidth(): Int {

        return (
            basePageWidth * renderZoom * 1.5f
        ).roundToInt().coerceIn(600, 4096)
    }

    private fun findBitmap(
        page: Int,
        requestedWidth: Int
    ): Bitmap? {

        val exactKey = "$page-$requestedWidth"

        bitmapCache.get(exactKey)?.let {
            if (!it.isRecycled) return it
        }

        val entries = bitmapCache.snapshot()

        var bestBitmap: Bitmap? = null
        var bestWidth = 0

        for ((key, bitmap) in entries) {

            if (bitmap.isRecycled) continue

            val parts = key.split("-")
            if (parts.size != 2) continue

            val cachedPage = parts[0].toIntOrNull() ?: continue
            val cachedWidth = parts[1].toIntOrNull() ?: continue

            if (
                cachedPage == page &&
                cachedWidth > bestWidth &&
                cachedWidth <= requestedWidth
            ) {

                bestWidth = cachedWidth
                bestBitmap = bitmap
            }
        }

        return bestBitmap
    }

    private fun requestPageRender(
        page: Int,
        renderWidth: Int
    ) {

        val key = "$page-$renderWidth"

        if (bitmapCache.get(key) != null) return
        if (!pendingRenders.add(key)) return

        executor.execute {

            var bitmap: Bitmap? = null

            try {

                bitmap = manager.renderPage(
                    page,
                    renderWidth
                )

                val result = bitmap

                post {

                    pendingRenders.remove(key)

                    if (
                        result != null &&
                        !result.isRecycled &&
                        isAttachedToWindow
                    ) {

                        bitmapCache.put(key, result)
                        invalidate()

                    } else {

                        result?.let {
                            if (!it.isRecycled) it.recycle()
                        }
                    }
                }

            } catch (_: Exception) {

                pendingRenders.remove(key)

                bitmap?.let {
                    if (!it.isRecycled) it.recycle()
                }
            }
        }
    }

    // TOUCH AND SCROLL

    override fun onTouchEvent(event: MotionEvent): Boolean {

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {

                scroller.forceFinished(true)

                wasMultiTouch = false
                scaling = false

                activePointerId = event.getPointerId(0)

                lastTouchX = event.x
                lastTouchY = event.y

                velocityTracker?.recycle()

                velocityTracker = VelocityTracker.obtain()

                velocityTracker?.addMovement(event)

                parent?.requestDisallowInterceptTouchEvent(true)

                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {

                wasMultiTouch = true
                scaling = true

                velocityTracker?.addMovement(event)

                scaleDetector.onTouchEvent(event)

                return true
            }
        }

        // Handle scale gestures.
        scaleDetector.onTouchEvent(event)

        velocityTracker?.addMovement(event)

        when (event.actionMasked) {

            MotionEvent.ACTION_MOVE -> {

                if (
                    !scaleDetector.isInProgress &&
                    !scaling &&
                    !wasMultiTouch &&
                    event.pointerCount == 1
                ) {

                    val index = event.findPointerIndex(
                        activePointerId
                    )

                    if (index >= 0) {

                        val x = event.getX(index)
                        val y = event.getY(index)

                        translateX += x - lastTouchX
                        translateY += y - lastTouchY

                        lastTouchX = x
                        lastTouchY = y

                        clampTranslation()
                        updateMatrix()
                        invalidate()
                    }
                }

                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {

                val pointerIndex = event.actionIndex

                val pointerId = event.getPointerId(
                    pointerIndex
                )

                if (pointerId == activePointerId) {

                    val replacementIndex =
                        if (pointerIndex == 0) 1 else 0

                    if (replacementIndex < event.pointerCount) {

                        activePointerId =
                            event.getPointerId(replacementIndex)

                        lastTouchX =
                            event.getX(replacementIndex)

                        lastTouchY =
                            event.getY(replacementIndex)
                    }
                }

                return true
            }

            MotionEvent.ACTION_UP -> {

                if (
                    !wasMultiTouch &&
                    !scaleDetector.isInProgress
                ) {

                    velocityTracker?.computeCurrentVelocity(
                        1000,
                        maximumVelocity.toFloat()
                    )

                    val velocityX =
                        velocityTracker?.xVelocity ?: 0f

                    val velocityY =
                        velocityTracker?.yVelocity ?: 0f

                    startFling(
                        velocityX,
                        velocityY
                    )
                }

                finishTouch()

                performClick()

                return true
            }

            MotionEvent.ACTION_CANCEL -> {

                finishTouch()
                return true
            }
        }

        return true
    }

    // INERTIAL SCROLLING

    private fun startFling(
        velocityX: Float,
        velocityY: Float
    ) {

        val scaledWidth = basePageWidth * zoom
        val scaledHeight = documentHeight * zoom

        val minX = if (scaledWidth > width) {
            (width - scaledWidth).roundToInt()
        } else {
            translateX.roundToInt()
        }

        val minY = if (scaledHeight > height) {
            (height - scaledHeight).roundToInt()
        } else {
            translateY.roundToInt()
        }

        if (
            abs(velocityX) < minimumVelocity &&
            abs(velocityY) < minimumVelocity
        ) {
            return
        }

        scroller.fling(
            translateX.roundToInt(),
            translateY.roundToInt(),
            velocityX.roundToInt(),
            velocityY.roundToInt(),
            minX,
            0,
            minY,
            0
        )

        postInvalidateOnAnimation()
    }

    override fun computeScroll() {

        super.computeScroll()

        if (scroller.computeScrollOffset()) {

            translateX = scroller.currX.toFloat()
            translateY = scroller.currY.toFloat()

            clampTranslation()
            updateMatrix()

            postInvalidateOnAnimation()
        }
    }

    private fun finishTouch() {

        activePointerId = MotionEvent.INVALID_POINTER_ID

        scaling = false

        velocityTracker?.recycle()
        velocityTracker = null

        parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {

        scroller.forceFinished(true)

        velocityTracker?.recycle()
        velocityTracker = null

        super.onDetachedFromWindow()
    }
}
