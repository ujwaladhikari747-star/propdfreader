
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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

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

    private var zoomableView: ZoomablePdfView? = null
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
        handleIncomingIntent(intent)
    }

    // HANDLE PDF FROM OTHER APPS

    private fun handleIncomingIntent(incomingIntent: Intent?) {
        if (incomingIntent?.action != Intent.ACTION_VIEW) return

        val uri = incomingIntent.data ?: return
        loadPdf(uri)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    // HOME SCREEN

    private fun buildHomeInterface() {

        isReaderScreen = false
        zoomableView = null

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }

        val title = TextView(this).apply {
            text = "USUAL PDF"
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

            val emptyText = createEmptyText()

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

                // CARD CONTAINER

                val container = FrameLayout(this).apply {
                    setBackgroundColor(Color.WHITE)
                }

                // RED BACKGROUND

                val deleteArea = FrameLayout(this).apply {
                    setBackgroundColor(Color.rgb(220, 38, 38))
                }

                val deleteButton = FrameLayout(this).apply {
                    setBackgroundColor(Color.rgb(220, 38, 38))
                    isClickable = true
                    isFocusable = true
                }

                val deleteIcon = ImageView(this).apply {
                    setImageResource(android.R.drawable.ic_menu_delete)
                    setColorFilter(Color.WHITE)
                    contentDescription = "Delete recent document"
                }

                deleteButton.addView(
                    deleteIcon,
                    FrameLayout.LayoutParams(
                        dp(28),
                        dp(28),
                        Gravity.CENTER
                    )
                )

                deleteArea.addView(
                    deleteButton,
                    FrameLayout.LayoutParams(
                        dp(88),
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        Gravity.END
                    )
                )

                container.addView(
                    deleteArea,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )

                // DOCUMENT CARD

                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    setBackgroundColor(Color.WHITE)
                    elevation = dp(2).toFloat()
                    isClickable = true
                }

                val pdfIcon = TextView(this).apply {
                    text = "PDF"
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.rgb(220, 38, 38))
                    gravity = Gravity.CENTER
                    setBackgroundColor(Color.rgb(254, 226, 226))
                }

                item.addView(
                    pdfIcon,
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

                container.addView(
                    item,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )

                // DIVIDER

                val divider = View(this).apply {
                    setBackgroundColor(Color.rgb(230, 233, 238))
                }

                // SWIPE LEFT / RIGHT

                val revealWidth = dp(88).toFloat()

                var startX = 0f
                var startY = 0f
                var initialTranslation = 0f
                var dragging = false

                item.setOnTouchListener { view, event ->

                    when (event.action) {

                        MotionEvent.ACTION_DOWN -> {

                            startX = event.rawX
                            startY = event.rawY
                            initialTranslation = view.translationX
                            dragging = false

                            true
                        }

                        MotionEvent.ACTION_MOVE -> {

                            val dx = event.rawX - startX
                            val dy = event.rawY - startY

                            if (
                                !dragging &&
                                abs(dx) > dp(8) &&
                                abs(dx) > abs(dy)
                            ) {
                                dragging = true
                                view.parent.requestDisallowInterceptTouchEvent(true)
                            }

                            if (dragging) {

                                val translation =
                                (initialTranslation + dx).coerceIn(
                                    -revealWidth,
                                    0f
                                )

                                view.translationX = translation
                            }

                            true
                        }

                        MotionEvent.ACTION_UP -> {

                            if (dragging) {

                                if (item.translationX < -revealWidth * 0.5f) {

                                    // Automatically delete after a sufficient swipe.

                                    item.animate()
                                    .translationX(-container.width.toFloat())
                                    .alpha(0f)
                                    .setDuration(220)
                                    .withEndAction {

                                        removeRecentDocument(uri)

                                        recentList.removeView(container)
                                        recentList.removeView(divider)

                                        if (recentList.childCount == 0) {
                                            recentList.addView(
                                                createEmptyText(),
                                                LinearLayout.LayoutParams(
                                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                                    dp(100)
                                                )
                                            )
                                        }
                                    }
                                    .start()

                                } else {

                                    // Return card if swipe was too short.

                                    item.animate()
                                    .translationX(0f)
                                    .setDuration(180)
                                    .start()
                                }

                            } else {

                                val dx = event.rawX - startX
                                val dy = event.rawY - startY

                                if (
                                    abs(dx) < dp(10) &&
                                    abs(dy) < dp(10)
                                ) {

                                    if (item.translationX < -dp(5)) {

                                        item.animate()
                                        .translationX(0f)
                                        .setDuration(180)
                                        .start()

                                    } else {
                                        item.performClick()
                                    }
                                }
                            }

                            view.parent.requestDisallowInterceptTouchEvent(false)
                            true
                        }

                        MotionEvent.ACTION_CANCEL -> {

                            view.animate()
                            .translationX(
                                if (view.translationX < -revealWidth * 0.35f)
                                -revealWidth
                                else
                                0f
                            )
                            .setDuration(180)
                            .start()

                            view.parent.requestDisallowInterceptTouchEvent(false)
                            true
                        }

                        else -> true
                    }
                }

                item.setOnClickListener {
                    if (item.translationX > -dp(5)) {
                        loadPdf(uri)
                    }
                }

                // DELETE ACTION

                deleteButton.setOnClickListener {

                    item.animate()
                    .translationX(-container.width.toFloat())
                    .alpha(0f)
                    .setDuration(220)
                    .withEndAction {

                        removeRecentDocument(uri)

                        recentList.removeView(container)
                        recentList.removeView(divider)

                        if (recentList.childCount == 0) {

                            recentList.addView(
                                createEmptyText(),
                                LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    dp(100)
                                )
                            )
                        }
                    }
                    .start()
                }

                // ADD CARD AND DIVIDER

                recentList.addView(
                    container,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(64)
                    )
                )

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

    // EMPTY RECENT LIST MESSAGE

    private fun createEmptyText(): TextView {
        return TextView(this).apply {
            text = "No recently opened documents"
            textSize = 14f
            setTextColor(Color.GRAY)
            gravity = Gravity.CENTER
        }
    }

    // PDF READER

    private fun buildReaderInterface(ratios: List<Float>) {

        isReaderScreen = true

        val reader = ZoomablePdfView(this)
        zoomableView = reader

        setContentView(
            reader,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        reader.setDocument(
            manager,
            executor,
            ratios
        )
    }

    // PDF PICKER

    private fun openPdfPicker() {

        val intent = Intent(
            Intent.ACTION_OPEN_DOCUMENT
        ).apply {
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

        if (
            requestCode == PICK_PDF &&
            resultCode == RESULT_OK
        ) {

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

                    buildReaderInterface(ratios)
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

        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        .edit()
        .putString(RECENT_KEY, array.toString())
        .apply()
    }

    private fun removeRecentDocument(uri: Uri) {

        val recent = getRecentDocuments().toMutableList()

        recent.removeAll {
            it.toString() == uri.toString()
        }

        val array = JSONArray()

        recent.forEach {
            array.put(it.toString())
        }

        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        .edit()
        .putString(RECENT_KEY, array.toString())
        .apply()
    }

    // DOCUMENT NAME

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

    /// BUTTON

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
            ColorStateList.valueOf(
                Color.rgb(239, 244, 255)
            )
        }
    }

    // DP CONVERSION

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
            zoomableView = null
            buildHomeInterface()

        } else {

            super.onBackPressed()
        }
    }

    // CLEANUP

    override fun onDestroy() {

        renderVersion.incrementAndGet()
        zoomableView = null

        executor.shutdownNow()
        manager.close()

        super.onDestroy()
    }
}
