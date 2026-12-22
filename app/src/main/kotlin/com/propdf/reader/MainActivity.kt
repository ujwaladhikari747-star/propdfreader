
package com.propdf.reader

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : Activity() {

    companion object {
        private const val PICK_PDF = 1001
    }

    private val manager = PdfDocumentManager()

    private val executor =
        Executors.newSingleThreadExecutor()

    private val handler = Handler(Looper.getMainLooper())

    private val renderVersion = AtomicInteger(0)

    private lateinit var readerView: PdfReaderView
    private lateinit var titleView: TextView
    private lateinit var pageLabel: TextView
    private lateinit var zoomLabel: TextView
    private lateinit var previousButton: Button
    private lateinit var nextButton: Button

    private var currentPage = 0
    private var totalPages = 0
    private var currentUri: Uri? = null

    private var renderRunnable: Runnable? = null

    private val backgroundColor = Color.WHITE
    private val primaryColor = Color.rgb(37, 99, 235)
    private val textColor = Color.rgb(25, 35, 50)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        buildInterface()
    }

    private fun buildInterface() {

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }

        // TOP TOOLBAR

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setBackgroundColor(Color.WHITE)
        }

        titleView = TextView(this).apply {
            text = "PRO PDF"
            textSize = 20f
            setTextColor(textColor)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }

        val openButton = makeButton("Open PDF")

        toolbar.addView(
            titleView,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        toolbar.addView(openButton)

        openButton.setOnClickListener {
            openPdfPicker()
        }

        root.addView(toolbar)

        addDivider(root)

        // READING AREA

        readerView = PdfReaderView(this)

        readerView.setZoomListener { zoom ->
            zoomLabel.text = "${(zoom * 100).toInt()}%"

            scheduleHighResolutionRender()
        }

        root.addView(
            readerView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        // BOTTOM PAGE CONTROLS

        addDivider(root)

        val pageControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        previousButton = makeButton("‹")

        pageLabel = TextView(this).apply {
            text = "No document"
            textSize = 14f
            setTextColor(textColor)
            gravity = Gravity.CENTER
        }

        nextButton = makeButton("›")

        pageControls.addView(previousButton)
        pageControls.addView(
            pageLabel,
            LinearLayout.LayoutParams(0, dp(44), 1f)
        )
        pageControls.addView(nextButton)

        previousButton.setOnClickListener {
            if (currentPage > 0) {
                currentPage--
                showPage()
            }
        }

        nextButton.setOnClickListener {
            if (currentPage < totalPages - 1) {
                currentPage++
                showPage()
            }
        }

        root.addView(pageControls)

        // ZOOM CONTROLS

        val zoomControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(12))
        }

        val zoomOutButton = makeButton("−")
        val zoomInButton = makeButton("+")
        val fitButton = makeButton("Fit page")

        zoomLabel = TextView(this).apply {
            text = "100%"
            textSize = 14f
            setTextColor(textColor)
            gravity = Gravity.CENTER
        }

        zoomControls.addView(zoomOutButton)

        zoomControls.addView(
            zoomLabel,
            LinearLayout.LayoutParams(dp(75), dp(44))
        )

        zoomControls.addView(zoomInButton)
        zoomControls.addView(fitButton)

        zoomOutButton.setOnClickListener {
            readerView.setZoomLevel(
                readerView.getZoom() / 1.25f
            )
        }

        zoomInButton.setOnClickListener {
            readerView.setZoomLevel(
                readerView.getZoom() * 1.25f
            )
        }

        fitButton.setOnClickListener {
            readerView.resetZoom()
        }

        root.addView(zoomControls)

        setContentView(root)

        updateNavigation()
    }

    private fun openPdfPicker() {

        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }

        startActivityForResult(intent, PICK_PDF)
    }

    @Deprecated("Use Activity Result APIs in a future version")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == PICK_PDF &&
            resultCode == RESULT_OK
        ) {

            val uri = data?.data ?: return

            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // The current read grant may still be usable.
            }

            loadPdf(uri)
        }
    }

    private fun loadPdf(uri: Uri) {

        titleView.text = "Opening PDF..."
        currentUri = uri

        val version = renderVersion.incrementAndGet()

        executor.execute {

            try {
                manager.open(contentResolver, uri)

                val count = manager.pageCount

                if (count <= 0) {
                    throw IllegalStateException(
                        "This PDF has no readable pages"
                    )
                }

                runOnUiThread {

                    if (version != renderVersion.get()) return@runOnUiThread

                    totalPages = count
                    currentPage = 0

                    titleView.text = "PRO PDF"
                    updateNavigation()

                    readerView.resetZoom()
                    showPage()
                }

            } catch (e: Exception) {

                runOnUiThread {
                    if (version == renderVersion.get()) {
                        titleView.text = "PRO PDF"

                        Toast.makeText(
                            this,
                            "Could not open PDF: ${e.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    private fun showPage() {

        if (!manager.isOpen ||
            currentPage !in 0 until totalPages
        ) return

        updateNavigation()

        val version = renderVersion.incrementAndGet()

        val page = currentPage

        readerView.post {

            val viewWidth = readerView.width

            if (viewWidth <= 0) return@post

            val zoom = readerView.getZoom()

            val requestedWidth = (
                viewWidth * zoom * 1.5f
            ).toInt().coerceAtMost(4096)

            executor.execute {

                try {
                    val ratio =
                        manager.getPageAspectRatio(page)

                    val bitmap = manager.renderPage(
                        page,
                        requestedWidth
                    )

                    runOnUiThread {

                        if (version != renderVersion.get()) {
                            if (!bitmap.isRecycled) {
                                bitmap.recycle()
                            }
                            return@runOnUiThread
                        }

                        readerView.setPageBitmap(
                            bitmap,
                            ratio
                        )
                    }

                } catch (e: Exception) {

                    runOnUiThread {
                        if (version == renderVersion.get()) {
                            Toast.makeText(
                                this,
                                "Page rendering failed: ${e.message}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        }
    }

    private fun scheduleHighResolutionRender() {

        if (!manager.isOpen) return

        renderRunnable?.let {
            handler.removeCallbacks(it)
        }

        val task = Runnable {
            showPage()
        }

        renderRunnable = task

        handler.postDelayed(task, 250)
    }

    private fun updateNavigation() {

        pageLabel.text =
            if (totalPages > 0) {
                "Page ${currentPage + 1} of $totalPages"
            } else {
                "No document"
            }

        previousButton.isEnabled =
            totalPages > 0 && currentPage > 0

        nextButton.isEnabled =
            totalPages > 0 && currentPage < totalPages - 1

        previousButton.alpha =
            if (previousButton.isEnabled) 1f else 0.4f

        nextButton.alpha =
            if (nextButton.isEnabled) 1f else 0.4f
    }

    private fun makeButton(label: String): Button {

        return Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(primaryColor)
            setPadding(dp(8), 0, dp(8), 0)
            minWidth = dp(48)
            minHeight = dp(44)
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    Color.rgb(239, 244, 255)
                )
        }
    }

    private fun addDivider(parent: LinearLayout) {

        val divider = View(this).apply {
            setBackgroundColor(Color.rgb(230, 233, 238))
        }

        parent.addView(
            divider,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            )
        )
    }

    private fun dp(value: Int): Int {

        return (
            value * resources.displayMetrics.density
        ).toInt()
    }

    override fun onDestroy() {

        renderVersion.incrementAndGet()

        renderRunnable?.let {
            handler.removeCallbacks(it)
        }

        executor.execute {
            manager.close()
        }

        executor.shutdown()

        super.onDestroy()
    }
}
