
package com.propdf.reader

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.content.res.ColorStateList
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray

class MainActivity : Activity() {

    companion object {
        private const val PICK_PDF = 1001
        private const val PREFS_NAME = "propdf_preferences"
        private const val RECENT_KEY = "recent_documents"
        private const val MAX_RECENT = 30
    }

    private val manager = PdfDocumentManager()
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val renderVersion = AtomicInteger(0)

    private lateinit var readerView: PdfReaderView
    private lateinit var pageLabel: TextView
    private lateinit var zoomLabel: TextView
    private lateinit var previousButton: Button
    private lateinit var nextButton: Button

    private var currentPage = 0
    private var totalPages = 0
    private var currentUri: Uri? = null
    private var renderRunnable: Runnable? = null
    private var isReaderScreen = false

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

        buildHomeInterface()
    }

    // HOME SCREEN

    private fun buildHomeInterface() {

        isReaderScreen = false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }

        val title = TextView(this).apply {
            text = "PRO PDF"
            textSize = 24f
            setTextColor(textColor)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
        }

        root.addView(
            title,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(60)
            )
        )

        val openButton = makeButton("Open a new document").apply {
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }

        root.addView(
            openButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(56)
            ).apply {
                topMargin = dp(16)
            }
        )

        openButton.setOnClickListener {
            openPdfPicker()
        }

        val recentHeading = TextView(this).apply {
            text = "Recently opened documents"
            textSize = 18f
            setTextColor(textColor)
            typeface = Typeface.DEFAULT_BOLD
        }

        root.addView(
            recentHeading,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(52)
            ).apply {
                topMargin = dp(20)
            }
        )

        val recentDocuments = getRecentDocuments()

        if (recentDocuments.isEmpty()) {

            val emptyText = TextView(this).apply {
                text = "No recently opened documents"
                textSize = 14f
                setTextColor(Color.GRAY)
                gravity = Gravity.CENTER
            }

            root.addView(
                emptyText,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(100)
                )
            )

        } else {

            val recentList = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            for (uri in recentDocuments) {

                val documentName = getDocumentName(uri)

                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    setBackgroundColor(Color.WHITE)
                }

                val icon = TextView(this).apply {
                    text = "PDF"
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.rgb(220, 38, 38))
                    gravity = Gravity.CENTER
                    setBackgroundColor(Color.rgb(254, 226, 226))
                }

                item.addView(
                    icon,
                    LinearLayout.LayoutParams(dp(44), dp(44))
                )

                val name = TextView(this).apply {
                    text = documentName
                    textSize = 14f
                    setTextColor(textColor)
                    maxLines = 2
                    gravity = Gravity.CENTER_VERTICAL
                }

                item.addView(
                    name,
                    LinearLayout.LayoutParams(
                        0,
                        dp(56),
                        1f
                    ).apply {
                        leftMargin = dp(12)
                    }
                )

                val arrow = TextView(this).apply {
                    text = "›"
                    textSize = 28f
                    setTextColor(Color.GRAY)
                }

                item.addView(arrow)

                item.setOnClickListener {
                    loadPdf(uri)
                }

                recentList.addView(
                    item,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(64)
                    )
                )

                val divider = View(this).apply {
                    setBackgroundColor(Color.rgb(230, 233, 238))
                }

                recentList.addView(
                    divider,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(1)
                    )
                )
            }

            root.addView(recentList)
        }

        setContentView(root)
    }

    // READER SCREEN

    private fun buildReaderInterface() {

        isReaderScreen = true

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }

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

        // ZOOM INDICATOR ONLY

        val zoomControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(12))
        }

        zoomLabel = TextView(this).apply {
            text = "100%"
            textSize = 14f
            setTextColor(textColor)
            gravity = Gravity.CENTER
        }

        zoomControls.addView(
            zoomLabel,
            LinearLayout.LayoutParams(dp(75), dp(44))
        )

        root.addView(zoomControls)

        setContentView(root)

        updateNavigation()
    }

    // PDF PICKER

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

    // LOAD PDF

    private fun loadPdf(uri: Uri) {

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

                saveRecentDocument(uri)

                runOnUiThread {

                    if (version != renderVersion.get()) {
                        return@runOnUiThread
                    }

                    currentUri = uri
                    totalPages = count
                    currentPage = 0

                    buildReaderInterface()


                    updateNavigation()

                    readerView.resetZoom()
                    showPage()
                }

            } catch (e: Exception) {

                runOnUiThread {

                    if (version == renderVersion.get()) {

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

    // RECENT DOCUMENT STORAGE

    private fun getRecentDocuments(): List<Uri> {

        val preferences = getSharedPreferences(
            PREFS_NAME,
            MODE_PRIVATE
        )

        val json = preferences.getString(RECENT_KEY, "[]")

        val result = mutableListOf<Uri>()

        try {
            val array = JSONArray(json)

            for (i in 0 until array.length()) {
                val value = array.optString(i)

                if (value.isNotBlank()) {
                    result.add(Uri.parse(value))
                }
            }
        } catch (_: Exception) {
            // Ignore invalid saved history.
        }

        return result
    }

    private fun saveRecentDocument(uri: Uri) {

        val recent = getRecentDocuments().toMutableList()

        recent.removeAll {
            it.toString() == uri.toString()
        }

        recent.add(0, uri)

        while (recent.size > MAX_RECENT) {
            recent.removeAt(recent.lastIndex)
        }

        val array = JSONArray()

        recent.forEach {
            array.put(it.toString())
        }

        getSharedPreferences(
            PREFS_NAME,
            MODE_PRIVATE
        ).edit()
        .putString(RECENT_KEY, array.toString())
        .apply()
    }

    private fun getDocumentName(uri: Uri): String {

        var name: String? = null
        var cursor: Cursor? = null

        try {
            cursor = contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )

            if (cursor != null && cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )

                if (index >= 0) {
                    name = cursor.getString(index)
                }
            }

        } catch (_: Exception) {
            // The document may no longer be available.
        } finally {
            cursor?.close()
        }

        return name ?: "PDF document"
    }

    // PAGE RENDERING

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

    // BUTTONS AND LAYOUT

    private fun makeButton(label: String): Button {

        return Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(primaryColor)
            setPadding(dp(8), 0, dp(8), 0)
            minWidth = dp(48)
            minHeight = dp(44)
            backgroundTintList = ColorStateList.valueOf(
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

    // BACK BUTTON

    @Deprecated("Use OnBackPressedDispatcher in a future version")
    override fun onBackPressed() {

        if (isReaderScreen) {
            renderVersion.incrementAndGet()
            buildHomeInterface()
        } else {
            super.onBackPressed()
        }
    }

    // CLEANUP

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
