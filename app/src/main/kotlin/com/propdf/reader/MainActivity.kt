
package com.propdf.reader

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.content.res.ColorStateList
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.ScaleGestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

class MainActivity : Activity() {

    companion object {
        private const val PICK_PDF = 1001
        private const val PREFS_NAME = "propdf_preferences"
        private const val RECENT_KEY = "recent_documents"
        private const val MAX_RECENT = 30
    }

    private val manager = PdfDocumentManager()
    private val executor = Executors.newFixedThreadPool(2)
    private val renderVersion = AtomicInteger(0)

    private lateinit var recyclerView: RecyclerView
    private lateinit var readerScroller: HorizontalScrollView
    private lateinit var readerContent: FrameLayout
    private lateinit var scaleDetector: ScaleGestureDetector

    private var totalPages = 0
    private var currentUri: Uri? = null
    private var pageAdapter: PdfPageAdapter? = null
    private var isReaderScreen = false

    private var pageRatios: List<Float> = emptyList()

    private var zoomScale = 1f
    private val minimumZoom = 1f
    private val maximumZoom = 4f

    private var baseDisplayWidth = 0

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
                    text = getDocumentName(uri)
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

    // PDF READER

    private fun buildReaderInterface() {

        isReaderScreen = true

        zoomScale = 1f

        baseDisplayWidth = resources.displayMetrics.widthPixels
            .coerceAtLeast(1)

        recyclerView = RecyclerView(this).apply {
            setBackgroundColor(Color.rgb(235, 238, 243))
            layoutManager = LinearLayoutManager(this@MainActivity)
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isNestedScrollingEnabled = true
        }

        readerContent = FrameLayout(this).apply {
            addView(
                recyclerView,
                FrameLayout.LayoutParams(
                    baseDisplayWidth,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        readerScroller = HorizontalScrollView(this).apply {
            setBackgroundColor(Color.rgb(235, 238, 243))
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER

            addView(
                readerContent,
                HorizontalScrollView.LayoutParams(
                    baseDisplayWidth,
                    HorizontalScrollView.LayoutParams.MATCH_PARENT
                )
            )
        }

        scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {

                override fun onScale(
                    detector: ScaleGestureDetector
                ): Boolean {

                    changeZoom(
                        detector.scaleFactor,
                        detector.focusX,
                        detector.focusY
                    )

                    return true
                }
            }
        )

        recyclerView.setOnTouchListener { _, event ->

            scaleDetector.onTouchEvent(event)

            false
        }

        setContentView(readerScroller)
    }

    // FOCAL POINT ZOOM

    private fun changeZoom(
        scaleFactor: Float,
        focusX: Float,
        focusY: Float
    ) {

        val oldZoom = zoomScale

        val newZoom = (oldZoom * scaleFactor).coerceIn(
            minimumZoom,
            maximumZoom
        )

        if (newZoom == oldZoom) return

        // Preserve the horizontal point beneath the fingers.
        val oldScrollX = readerScroller.scrollX
        val focalContentX = oldScrollX + focusX

        val newScrollX = (
            focalContentX * (newZoom / oldZoom) - focusX
        ).roundToInt()

        // Find the page beneath the vertical focal point.
        val layoutManager =
            recyclerView.layoutManager as LinearLayoutManager

        val anchorView = recyclerView.findChildViewUnder(
            focusX.coerceIn(0f, recyclerView.width.toFloat()),
            focusY
        )

        var anchorPosition = RecyclerView.NO_POSITION
        var anchorFraction = 0f

        if (anchorView != null) {

            val holder = recyclerView.getChildViewHolder(anchorView)

            anchorPosition = holder.bindingAdapterPosition

            if (
                anchorPosition != RecyclerView.NO_POSITION &&
                anchorPosition < pageRatios.size
            ) {

                val pageHeight = anchorView.height -
                    dp(12)

                if (pageHeight > 0) {

                    val pageTop = anchorView.top

                    anchorFraction = (
                        (focusY - pageTop).toFloat() / pageHeight
                    ).coerceIn(0f, 1f)
                }
            }
        }

        zoomScale = newZoom

        val newWidth = (baseDisplayWidth * zoomScale).roundToInt()

        // Update the horizontal content width.
        readerContent.layoutParams =
            readerContent.layoutParams.apply {
                width = newWidth
            }

        // Update the RecyclerView width.
        recyclerView.layoutParams =
            recyclerView.layoutParams.apply {
                width = newWidth
            }

        // Recalculate page dimensions.
        pageAdapter?.notifyDataSetChanged()

        // Restore the horizontal focal position after layout.
        readerContent.post {

            val maximumScrollX = (
                readerContent.width - readerScroller.width
            ).coerceAtLeast(0)

            readerScroller.scrollTo(
                newScrollX.coerceIn(0, maximumScrollX),
                0
            )

            // Restore the vertical focal position.
            if (
                anchorPosition != RecyclerView.NO_POSITION &&
                anchorPosition < pageRatios.size
            ) {

                val newPageHeight = (
                    newWidth / pageRatios[anchorPosition]
                ).toInt()

                val spacing = dp(12)

                val desiredOffset = (
                    focusY - anchorFraction * newPageHeight
                ).roundToInt()

                layoutManager.scrollToPositionWithOffset(
                    anchorPosition,
                    desiredOffset
                )
            }
        }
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

        if (requestCode == PICK_PDF && resultCode == RESULT_OK) {

            val uri = data?.data ?: return

            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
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

                val ratios = (0 until count).map { page ->
                    manager.getPageAspectRatio(page)
                }

                saveRecentDocument(uri)

                runOnUiThread {

                    if (version != renderVersion.get()) {
                        return@runOnUiThread
                    }

                    currentUri = uri
                    totalPages = count
                    pageRatios = ratios

                    buildReaderInterface()

                    pageAdapter = PdfPageAdapter(
                        manager,
                        executor,
                        ratios,
                        {
                            (baseDisplayWidth * 1.5f)
                                .roundToInt()
                                .coerceIn(600, 4096)
                        },
                        {
                            (baseDisplayWidth * zoomScale)
                                .roundToInt()
                        }
                    )

                    recyclerView.adapter = pageAdapter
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
        } finally {
            cursor?.close()
        }

        return name ?: "PDF document"
    }

    // BUTTON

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

            pageAdapter = null
            recyclerView.adapter = null

            buildHomeInterface()

        } else {

            super.onBackPressed()
        }
    }

    // CLEANUP

    override fun onDestroy() {

        renderVersion.incrementAndGet()

        pageAdapter = null

        executor.shutdownNow()
        manager.close()

        super.onDestroy()
    }
}
