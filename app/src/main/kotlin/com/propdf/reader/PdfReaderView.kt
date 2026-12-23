
package com.propdf.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.min

class PdfReaderView(context: Context) : View(context) {

    private var bitmap: Bitmap? = null
    private var aspectRatio = 0.707f

    private var zoom = 1f
    private var offsetX = 0f
    private var offsetY = 0f

    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    private var onZoomChanged: ((Float) -> Unit)? = null

    private val paint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
    )

    private val pageRect = RectF()

    private val scaleDetector =
        ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {

                override fun onScale(
                    detector: ScaleGestureDetector
                ): Boolean {

                    val oldZoom = zoom

                    zoom = (zoom * detector.scaleFactor)
                        .coerceIn(1f, 5f)

                    val factor = zoom / oldZoom

                    // Keep the exact pinch focal point stationary.
                    val rect = getPageRect()
                    val centerX = rect.centerX()
                    val centerY = rect.centerY()

                    offsetX =
                        detector.focusX - centerX -
                        (detector.focusX - centerX - offsetX) * factor

                    offsetY =
                        detector.focusY - centerY -
                        (detector.focusY - centerY - offsetY) * factor

                    constrainPosition()

                    invalidate()

                    onZoomChanged?.invoke(zoom)

                    return true
                }
            }
        )

    init {
        setBackgroundColor(Color.rgb(235, 238, 243))
        isFocusable = true
    }

    fun setZoomListener(
        listener: (Float) -> Unit
    ) {
        onZoomChanged = listener
    }

    fun getZoom(): Float = zoom

    fun setZoomLevel(value: Float) {
        zoom = value.coerceIn(1f, 5f)

        constrainPosition()
        invalidate()

        onZoomChanged?.invoke(zoom)
    }

    fun setPageBitmap(
        newBitmap: Bitmap,
        newAspectRatio: Float
    ) {
        val old = bitmap

        bitmap = newBitmap
        aspectRatio = newAspectRatio

        old?.let {
            if (it !== newBitmap && !it.isRecycled) {
                it.recycle()
            }
        }

        invalidate()
    }

    fun resetZoom() {
        zoom = 1f
        offsetX = 0f
        offsetY = 0f

        invalidate()
        onZoomChanged?.invoke(zoom)
    }

    private fun getPageRect(): RectF {
        val availableWidth = width.toFloat()
        val availableHeight = height.toFloat()

        if (availableWidth <= 0f ||
            availableHeight <= 0f
        ) {
            return RectF()
        }

        var pageWidth = availableWidth
        var pageHeight = pageWidth / aspectRatio

        if (pageHeight > availableHeight) {
            pageHeight = availableHeight
            pageWidth = pageHeight * aspectRatio
        }

        val left = (availableWidth - pageWidth) / 2f
        val top = (availableHeight - pageHeight) / 2f

        return RectF(
            left,
            top,
            left + pageWidth,
            top + pageHeight
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val image = bitmap ?: return

        val rect = getPageRect()

        if (rect.isEmpty) return

        pageRect.set(rect)

        canvas.save()

        canvas.translate(offsetX, offsetY)

        val centerX = rect.centerX()
        val centerY = rect.centerY()

        canvas.scale(zoom, zoom, centerX, centerY)

        canvas.drawBitmap(
            image,
            null,
            rect,
            paint
        )

        canvas.restore()
    }

    override fun onTouchEvent(
        event: MotionEvent
    ): Boolean {

        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragging = true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                dragging = false
            }

            MotionEvent.ACTION_MOVE -> {

                if (!scaleDetector.isInProgress &&
                    event.pointerCount == 1 &&
                    dragging &&
                    zoom > 1f
                ) {

                    val dx = event.x - lastX
                    val dy = event.y - lastY

                    offsetX += dx
                    offsetY += dy

                    constrainPosition()

                    invalidate()
                }

                lastX = event.x
                lastY = event.y
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                performClick()
            }
        }

        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun constrainPosition() {
        val rect = getPageRect()

        val extraX = rect.width() * (zoom - 1f) / 2f
        val extraY = rect.height() * (zoom - 1f) / 2f

        offsetX = offsetX.coerceIn(-extraX, extraX)
        offsetY = offsetY.coerceIn(-extraY, extraY)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        bitmap?.let {
            if (!it.isRecycled) {
                it.recycle()
            }
        }

        bitmap = null
    }
}
