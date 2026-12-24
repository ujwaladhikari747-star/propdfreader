
package com.propdf.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicInteger

class PdfPageAdapter(
    private val manager: PdfDocumentManager,
    private val executor: ExecutorService,
    private val pageRatios: List<Float>,
    private val getRenderWidth: () -> Int,
    private val getDisplayWidth: () -> Int
) : RecyclerView.Adapter<PdfPageAdapter.PageHolder>() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val renderSequence = AtomicInteger(0)

    private val bitmapCache = object :
        LruCache<String, Bitmap>(32 * 1024) {

        override fun sizeOf(key: String, bitmap: Bitmap): Int {
            return bitmap.byteCount / 1024
        }
    }

    class PageHolder(
        val container: FrameLayout,
        val imageView: ImageView
    ) : RecyclerView.ViewHolder(container) {

        var boundPosition = -1
        var renderToken = 0
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): PageHolder {

        val container = FrameLayout(parent.context).apply {
            setBackgroundColor(Color.rgb(235, 238, 243))
        }

        val pageBackground = GradientDrawable().apply {
            setColor(Color.WHITE)
            setStroke(
                (1 * parent.resources.displayMetrics.density).toInt(),
                Color.rgb(220, 220, 220)
            )
        }

        val imageView = ImageView(parent.context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            background = pageBackground
        }

        container.addView(
            imageView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        return PageHolder(container, imageView)
    }

    override fun getItemCount(): Int {
        return pageRatios.size
    }

    override fun onBindViewHolder(
        holder: PageHolder,
        position: Int
    ) {

        val ratio = pageRatios[position]

        val displayWidth = getDisplayWidth().coerceAtLeast(1)
        val displayHeight = (displayWidth / ratio).toInt()

        val renderWidth = getRenderWidth().coerceIn(600, 4096)

        val spacing = (
            12 * holder.container.resources.displayMetrics.density
        ).toInt()

        holder.itemView.layoutParams =
            (holder.itemView.layoutParams
                ?: RecyclerView.LayoutParams(
                    displayWidth,
                    displayHeight + spacing
                )).apply {
                width = displayWidth
                height = displayHeight + spacing
            }

        holder.imageView.layoutParams =
            FrameLayout.LayoutParams(
                displayWidth,
                displayHeight
            )

        holder.boundPosition = position
        holder.renderToken = renderSequence.incrementAndGet()

        val token = holder.renderToken
        val cacheKey = "$position-$renderWidth"

        val cachedBitmap = bitmapCache.get(cacheKey)

        if (cachedBitmap != null && !cachedBitmap.isRecycled) {
            holder.imageView.setImageBitmap(cachedBitmap)
            return
        }

        holder.imageView.setImageDrawable(null)

        executor.execute {

            var bitmap: Bitmap? = null

            try {
                bitmap = manager.renderPage(position, renderWidth)

                val result = bitmap

                mainHandler.post {

                    if (
                        holder.boundPosition == position &&
                        holder.renderToken == token &&
                        result != null &&
                        !result.isRecycled
                    ) {

                        bitmapCache.put(cacheKey, result)
                        holder.imageView.setImageBitmap(result)

                    } else {

                        result?.let {
                            if (!it.isRecycled) {
                                it.recycle()
                            }
                        }
                    }
                }

            } catch (_: Exception) {

                bitmap?.let {
                    if (!it.isRecycled) {
                        it.recycle()
                    }
                }
            }
        }
    }

    override fun onViewRecycled(holder: PageHolder) {
        holder.boundPosition = -1
        holder.renderToken = renderSequence.incrementAndGet()
        holder.imageView.setImageDrawable(null)

        super.onViewRecycled(holder)
    }
}
