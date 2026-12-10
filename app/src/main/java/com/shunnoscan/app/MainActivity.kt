package com.shunnoscan.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ext.SdkExtensions
import android.provider.ContactsContract
import android.provider.MediaStore
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.vision.documentscanner.GmsDocumentScanner
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.shunnoscan.app.Ui.BOLD
import com.shunnoscan.app.Ui.MATCH
import com.shunnoscan.app.Ui.MEDIUM
import com.shunnoscan.app.Ui.WRAP
import com.shunnoscan.app.Ui.capsule
import com.shunnoscan.app.Ui.color
import com.shunnoscan.app.Ui.dp
import com.shunnoscan.app.Ui.horizontal
import com.shunnoscan.app.Ui.label
import com.shunnoscan.app.Ui.lp
import com.shunnoscan.app.Ui.pressable
import com.shunnoscan.app.Ui.rounded
import com.shunnoscan.app.Ui.vertical
import com.shunnoscan.app.core.OcrScript

class MainActivity : Activity(), ScanEngine.Listener {

    private val engine = ScanEngine
    private lateinit var languageRow: LinearLayout
    private lateinit var ocrChip: TextView
    private lateinit var stitchChip: TextView
    private lateinit var redactChip: TextView
    private lateinit var search: EditText
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private lateinit var bottomBar: LinearLayout
    private val adapter = DocAdapter()
    private var query = ""
    private var languageSignature = ""
    private var languageSheet: LanguageSheet? = null

    // Created on first tap, not at screen creation, and guarded: building the client throws
    // (for example IllegalStateException when ML Kit is not initialised) instead of failing its task.
    private var scanner: GmsDocumentScanner? = null

    private fun scannerClient(): GmsDocumentScanner = scanner ?: GmsDocumentScanning.getClient(
        GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(100)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build(),
    ).also { scanner = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildLayout())
        applyEdgeToEdge()
        CrashLog.pending(this)?.let(::showCrashReport)
    }

    private fun showCrashReport(report: String) {
        AlertDialog.Builder(this)
            .setTitle("Shunno Scan stopped last time")
            .setMessage("A report was saved on this device. Share it with the developer to help fix the problem. It contains the error and device model, no scans or text.")
            .setPositiveButton("Share Report") { _, _ ->
                CrashLog.clear(this)
                shareText(report, "Share Crash Report")
            }
            .setNegativeButton("Dismiss") { _, _ -> CrashLog.clear(this) }
            .setCancelable(false)
            .show()
    }

    override fun onStart() {
        super.onStart()
        engine.addListener(this)
        engine.onMessage = { toast(it) }
        engine.onScanned = { promptRename(it, justScanned = true) }
        onChanged()
    }

    override fun onStop() {
        engine.removeListener(this)
        engine.onMessage = null
        engine.onScanned = null
        super.onStop()
    }

    override fun onChanged() {
        refreshLanguages()
        val ocr = engine.ocrEnabled
        ocrChip.isSelected = ocr
        ocrChip.text = if (ocr) "OCR On" else "OCR Off"
        ocrChip.contentDescription = if (ocr) "OCR text shown on scans" else "OCR text hidden, PDFs stay searchable"
        stitchChip.isSelected = engine.stitchId
        redactChip.isSelected = engine.redactPii
        styleToggle(ocrChip, R.color.green)
        styleToggle(stitchChip, R.color.orange)
        styleToggle(redactChip, R.color.label)
        adapter.refresh()
        languageSheet?.refresh()
    }

    // Layout

    private fun buildLayout(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(color(R.color.bg)) }
        val column = vertical().apply { id = R.id.content_column }
        root.addView(column, FrameLayout.LayoutParams(MATCH, MATCH))

        val header = vertical().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val titleRow = horizontal()
        titleRow.addView(View(this).apply { setBackgroundResource(R.drawable.logo) }, lp(dp(40), dp(40)))
        val titles = vertical().apply { setPadding(dp(12), 0, 0, 0) }
        titles.addView(label(30f, face = BOLD).apply { text = getString(R.string.app_name) })
        titles.addView(label(12f, R.color.label2).apply { text = "Zero-Cloud Offline Scanner • Searchable PDF • OCR" })
        titleRow.addView(titles, lp(0, WRAP, 1f))
        header.addView(titleRow, lp(MATCH, WRAP))

        search = EditText(this).apply {
            hint = "Search scans and OCR text"
            setHintTextColor(color(R.color.label2))
            setTextColor(color(R.color.label))
            textSize = 16f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = rounded(color(R.color.fill), 10f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0)
            compoundDrawablePadding = dp(6)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim().orEmpty()
                    adapter.refresh()
                }
            })
        }
        header.addView(search, lp(MATCH, dp(38)).apply { topMargin = dp(14) })

        languageRow = horizontal()
        header.addView(scrollRow(languageRow), lp(MATCH, WRAP).apply { topMargin = dp(12) })

        val toggles = horizontal()
        ocrChip = capsule("OCR On", filled = false, sizeSp = 13f).apply {
            setOnClickListener {
                engine.ocrEnabled = !engine.ocrEnabled
                onChanged()
                toast(if (engine.ocrEnabled) "OCR text shown" else "OCR text hidden. PDFs stay searchable.")
            }
        }
        stitchChip = capsule("ID Card 2-in-1 Page", filled = false, sizeSp = 13f).apply {
            setOnClickListener { engine.stitchId = !engine.stitchId; onChanged() }
            contentDescription = "ID card two in one page"
        }
        redactChip = capsule("Auto-Redact PII", filled = false, sizeSp = 13f).apply {
            setOnClickListener { engine.redactPii = !engine.redactPii; onChanged() }
            contentDescription = "Automatically redact personal information"
        }
        toggles.addView(ocrChip, lp(WRAP, WRAP))
        toggles.addView(stitchChip, lp(WRAP, WRAP).apply { marginStart = dp(8) })
        toggles.addView(redactChip, lp(WRAP, WRAP).apply { marginStart = dp(8) })
        header.addView(scrollRow(toggles), lp(MATCH, WRAP).apply { topMargin = dp(8) })
        column.addView(header, lp(MATCH, WRAP))

        val listFrame = FrameLayout(this)
        list = ListView(this).apply {
            divider = null
            dividerHeight = 0
            selector = rounded(0, 0f)
            clipToPadding = false
            setPadding(dp(16), dp(12), dp(16), dp(96))
            itemsCanFocus = true
            adapter = this@MainActivity.adapter
        }
        empty = label(15f, R.color.label2).apply {
            gravity = Gravity.CENTER
            setPadding(dp(40), 0, dp(40), dp(96))
        }
        listFrame.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        listFrame.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
        list.emptyView = empty
        column.addView(listFrame, lp(MATCH, 0, 1f))

        bottomBar = horizontal().apply {
            setBackgroundColor(color(R.color.bar))
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        val gallery = capsule("Import Gallery", filled = false, sizeSp = 16f).apply {
            minHeight = dp(50)
            setOnClickListener { pickImages() }
        }
        val camera = capsule("Camera Scan", filled = true, sizeSp = 16f).apply {
            minHeight = dp(50)
            typeface = BOLD
            setOnClickListener { startScan() }
        }
        bottomBar.addView(gallery, lp(0, WRAP, 1f))
        bottomBar.addView(camera, lp(0, WRAP, 1.3f).apply { marginStart = dp(10) })
        val barFrame = vertical().apply {
            addView(View(this@MainActivity).apply { setBackgroundColor(color(R.color.separator)) }, lp(MATCH, 1))
            addView(bottomBar, lp(MATCH, WRAP))
        }
        root.addView(barFrame, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        return root
    }

    private fun scrollRow(row: LinearLayout): HorizontalScrollView = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(row)
    }

    private fun styleToggle(chip: TextView, onColor: Int) {
        val on = chip.isSelected
        chip.background = pressable(if (on) color(onColor) else color(R.color.fill), 50f)
        chip.setTextColor(if (on) color(if (onColor == R.color.label) R.color.bg else R.color.on_accent) else color(R.color.label))
    }

    @Suppress("DEPRECATION")
    private fun applyEdgeToEdge() {
        val content = findViewById<View>(R.id.content_column)
        val root = content.parent as View
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            val flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            root.systemUiVisibility = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                flags or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            } else {
                flags
            }
        }
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bottom: Int
            val left: Int
            val right: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                top = bars.top
                bottom = maxOf(bars.bottom, ime.bottom)
                left = bars.left
                right = bars.right
            } else {
                top = insets.systemWindowInsetTop
                bottom = insets.systemWindowInsetBottom
                left = insets.systemWindowInsetLeft
                right = insets.systemWindowInsetRight
            }
            content.setPadding(left, top, right, 0)
            bottomBar.setPadding(dp(16) + left, dp(10), dp(16) + right, dp(10) + bottom)
            list.setPadding(dp(16), dp(12), dp(16), dp(86) + bottom)
            insets
        }
    }

    private fun refreshLanguages() {
        val sig = engine.installed.joinToString { it.name } + "|" + engine.selected.name + "|" + engine.downloading?.name
        if (sig == languageSignature) return
        languageSignature = sig
        languageRow.removeAllViews()
        for (script in OcrScript.entries.filter { it in engine.installed }) {
            val selected = script == engine.selected
            val chip = capsule(script.label, filled = selected, sizeSp = 13f, textColorRes = R.color.label).apply {
                isSelected = selected
                contentDescription = script.label + if (selected) ", selected" else ""
                setOnClickListener { engine.selected = script; onChanged() }
                setOnLongClickListener {
                    if (script.isBuiltIn) toast("${script.label} is a built-in default language.") else confirmRemove(script)
                    true
                }
            }
            languageRow.addView(chip, lp(WRAP, WRAP).apply { marginEnd = dp(8) })
        }
        val more = capsule("+ Languages", filled = false, sizeSp = 13f).apply {
            background = pressable(0, 50f, color(R.color.accent), 1f)
            setOnClickListener { showLanguages() }
        }
        languageRow.addView(more, lp(WRAP, WRAP))
    }

    // Actions

    private fun startScan() {
        val task = try {
            scannerClient().getStartScanIntent(this)
        } catch (e: Throwable) {
            showScannerError(e)
            return
        }
        task.addOnSuccessListener { sender ->
            try {
                startIntentSenderForResult(sender, REQ_SCAN, null, 0, 0, 0)
            } catch (e: Throwable) {
                showScannerError(e)
            }
        }.addOnFailureListener { e ->
            // ML Kit refuses devices under about 1.7 GB RAM and devices without Play services.
            toast("Camera scanner unavailable on this phone: ${e.localizedMessage}. Use Import Gallery.")
        }
    }

    /** Unexpected scanner failure: explain, offer Import Gallery, and let the user share the details. */
    private fun showScannerError(e: Throwable) {
        val details = CrashLog.describe(this, "Camera Scan failed", e)
        AlertDialog.Builder(this)
            .setTitle("Camera scanner could not start")
            .setMessage("${e.javaClass.simpleName}${e.message?.let { ": $it" }.orEmpty()}\n\n" +
                "You can still use Import Gallery. Sharing the details helps fix this.")
            .setPositiveButton("Share Details") { _, _ -> shareText(details, "Share Error Details") }
            .setNeutralButton("Import Gallery") { _, _ -> pickImages() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun pickImages() {
        val photoPicker = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2)
        val intent = if (photoPicker) {
            Intent(MediaStore.ACTION_PICK_IMAGES).putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MAX_IMPORT)
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(intent, REQ_PICK)
        } catch (e: ActivityNotFoundException) {
            toast("No photo picker available")
        }
    }

    @Deprecated("Platform Activity result API; this app uses no AndroidX.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_SCAN -> {
                val pages = runCatching {
                    GmsDocumentScanningResult.fromActivityResultIntent(data)?.pages.orEmpty().map { it.imageUri }
                }.getOrDefault(emptyList())
                engine.submit(pages)
            }
            REQ_PICK -> {
                val uris = ArrayList<Uri>()
                val clip = data?.clipData
                if (clip != null) {
                    for (i in 0 until minOf(clip.itemCount, MAX_IMPORT)) uris.add(clip.getItemAt(i).uri)
                } else {
                    data?.data?.let(uris::add)
                }
                if (clip != null && clip.itemCount > MAX_IMPORT) toast("Imported the first $MAX_IMPORT images")
                // Keep read access while the scan waits in the queue, even if this screen closes.
                for (u in uris) runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                engine.submit(uris)
            }
        }
    }

    private fun sharePdf(doc: DocRecord) {
        val uri = doc.pdfUri
        val readable = uri != null && runCatching { contentResolver.openFileDescriptor(uri, "r")?.close() }.isSuccess
        if (!readable) {
            toast("This PDF is no longer available on the device")
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(doc.title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launch(Intent.createChooser(send, "Share Searchable PDF"))
    }

    private fun shareText(text: String, title: String) {
        launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title))
    }

    private fun copy(text: String) {
        val cm = getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("Shunno Scan OCR", text))
        // Android 13+ shows its own clipboard confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toast("OCR text copied to clipboard")
    }

    private fun saveContact(doc: DocRecord) {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.NAME, doc.title.removeSuffix(".pdf"))
            doc.phone?.let { putExtra(ContactsContract.Intents.Insert.PHONE, it) }
            doc.email?.let { putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
        }
        launch(intent)
    }

    private fun launch(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast("No app can handle this action")
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    // Dialogs

    private fun showFullText(doc: DocRecord) {
        val body = label(15f).apply {
            text = doc.ocrText
            setTextIsSelectable(true)
            setPadding(dp(22), dp(8), dp(22), dp(8))
        }
        val scroll = ScrollView(this).apply { addView(body) }
        AlertDialog.Builder(this)
            .setTitle(doc.title)
            .setView(scroll)
            .setPositiveButton("Copy All") { _, _ -> copy(doc.ocrText) }
            .setNeutralButton("Share Text") { _, _ -> shareText(doc.ocrText, "Share Extracted OCR Text") }
            .setNegativeButton("Close", null)
            .show()
    }

    /** Rename dialog; after a new scan it is the "name this document" step, otherwise an edit. */
    private fun promptRename(doc: DocRecord, justScanned: Boolean = false) {
        if (isFinishing) return
        val input = EditText(this).apply {
            setText(doc.title.removeSuffix(".pdf"))
            setSelectAllOnFocus(true)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(color(R.color.label))
            contentDescription = "Document name"
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(22), dp(4), dp(22), 0)
            addView(input, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (justScanned) "Name this scan" else "Rename")
            .setMessage(".pdf is added automatically. Copies in Downloads/ShunnoScan are renamed too.")
            .setView(box)
            .setPositiveButton(if (justScanned) "Save Name" else "Rename", null)
            .setNegativeButton(if (justScanned) "Keep" else "Cancel", null)
            .create()
        val save = {
            if (engine.rename(doc.id, input.text.toString())) {
                dialog.dismiss()
            } else {
                input.error = "Enter a name with at least one letter or number"
            }
        }
        input.setOnEditorActionListener { _, action, _ -> (action == EditorInfo.IME_ACTION_DONE).also { if (it) save() } }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { save() }
            input.requestFocus()
            dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        dialog.show()
    }

    private fun confirmDelete(doc: DocRecord) {
        val hasCopies = doc.exports.isNotEmpty()
        val builder = AlertDialog.Builder(this)
            .setTitle("Delete ${doc.title}?")
            .setMessage(
                if (hasCopies) {
                    "Removes the scan from Shunno Scan and its copies in Downloads/ShunnoScan (PDF, text, table). This cannot be undone."
                } else {
                    "Removes the scan and its PDF from Shunno Scan. This cannot be undone."
                },
            )
            .setPositiveButton("Delete") { _, _ -> engine.delete(doc.id, withDownloads = true) }
            .setNegativeButton("Cancel", null)
        if (hasCopies) builder.setNeutralButton("Keep Downloads") { _, _ -> engine.delete(doc.id, withDownloads = false) }
        builder.show().getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(color(R.color.red))
    }

    private fun confirmRemove(script: OcrScript) {
        AlertDialog.Builder(this)
            .setTitle("Remove ${script.label}?")
            .setMessage("This deletes the offline ${script.label} model (${script.sizeLabel}) from this device. You can download it again anytime.")
            .setPositiveButton("Remove") { _, _ -> engine.remove(script) }
            .setNegativeButton("Cancel", null)
            .show()
            .getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(color(R.color.red))
    }

    private fun showLanguages() {
        val sheet = LanguageSheet()
        languageSheet = sheet
        val dialog = AlertDialog.Builder(this)
            .setTitle("Manage OCR Languages")
            .setView(sheet.view)
            .setPositiveButton("Done", null)
            .create()
        sheet.dialog = dialog
        dialog.setOnDismissListener { if (languageSheet === sheet) languageSheet = null }
        dialog.show()
        sheet.refresh()
    }

    private inner class LanguageSheet {
        var dialog: AlertDialog? = null
        private val rows = vertical()
        val view: View = ScrollView(this@MainActivity).apply {
            val box = vertical().apply { setPadding(dp(20), dp(4), dp(20), dp(4)) }
            box.addView(
                label(13f, R.color.label2).apply {
                    text = "English and Bangla are built in. Download other scripts when you need them, " +
                        "or remove them (or long-press their chip) to free space."
                },
            )
            box.addView(rows, lp(MATCH, WRAP).apply { topMargin = dp(10) })
            addView(box)
        }

        fun refresh() {
            dialog?.setCancelable(engine.downloading == null)
            rows.removeAllViews()
            for (script in OcrScript.entries) {
                val row = horizontal().apply {
                    background = rounded(color(R.color.fill), 12f)
                    setPadding(dp(14), dp(10), dp(10), dp(10))
                    minimumHeight = dp(56)
                }
                val texts = vertical()
                texts.addView(label(15f, face = MEDIUM).apply { text = script.label })
                texts.addView(label(12f, R.color.label2).apply { text = script.sizeLabel })
                row.addView(texts, lp(0, WRAP, 1f))
                val action: View = when {
                    script.isBuiltIn -> label(13f, R.color.green, MEDIUM).apply { text = "Default" }
                    engine.downloading == script -> horizontal().apply {
                        addView(label(12f, R.color.label2).apply { text = "${engine.downloadPercent}%" })
                        addView(ProgressBar(this@MainActivity), lp(dp(22), dp(22)).apply { marginStart = dp(8) })
                    }
                    script in engine.installed -> capsule("Remove", filled = false, sizeSp = 13f, textColorRes = R.color.red).apply {
                        setOnClickListener { engine.remove(script) }
                    }
                    else -> capsule("Download", filled = true, sizeSp = 13f).apply {
                        isEnabled = engine.downloading == null
                        alpha = if (isEnabled) 1f else 0.4f
                        setOnClickListener { engine.download(script) }
                    }
                }
                row.addView(action, lp(WRAP, WRAP))
                rows.addView(row, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
            }
        }
    }

    // Library list

    private inner class DocAdapter : BaseAdapter() {
        private var items: List<DocRecord> = emptyList()

        fun refresh() {
            val q = query
            items = if (q.isEmpty()) {
                engine.docs.toList()
            } else {
                engine.docs.filter { it.title.contains(q, ignoreCase = true) || it.ocrText.contains(q, ignoreCase = true) }
            }
            empty.text = when {
                !engine.loaded -> ""
                q.isNotEmpty() -> "No scans found matching “$q”."
                else -> "Tap Camera Scan or Import Gallery to create searchable PDFs."
            }
            notifyDataSetChanged()
        }

        override fun getCount() = items.size

        override fun getItem(position: Int) = items[position]

        override fun getItemId(position: Int) = items[position].id

        override fun hasStableIds() = true

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val holder = (convertView?.tag as? Row) ?: Row()
            holder.bind(items[position])
            return holder.root
        }
    }

    private inner class Row {
        val root: LinearLayout = vertical()
        private val card = vertical().apply {
            background = rounded(color(R.color.card), 16f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        private val title = label(16f, face = MEDIUM).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        private val share = capsule("Share PDF", filled = false, sizeSp = 13f)
        private val meta = label(12f, R.color.label2)
        private val badge = label(12f, R.color.green, MEDIUM)
        private val progressRow = horizontal()
        private val progressText = label(13f, R.color.label2)
        private val preview = vertical().apply {
            background = rounded(color(R.color.fill), 10f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        private val previewText = label(13f, R.color.label2).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END }
        private val actions = horizontal()
        private val renameBtn = capsule("Rename", filled = false, sizeSp = 12f)
        private val full = capsule("Full OCR", filled = false, sizeSp = 12f)
        private val copyBtn = capsule("Copy Text", filled = false, sizeSp = 12f, textColorRes = R.color.green)
        private val csv = capsule("Table CSV", filled = false, sizeSp = 12f)
        private val contact = capsule("Save Contact", filled = false, sizeSp = 12f, textColorRes = R.color.orange)
        private val deleteBtn = capsule("Delete", filled = false, sizeSp = 12f, textColorRes = R.color.red)
        private var doc: DocRecord? = null

        init {
            root.tag = this
            root.setPadding(0, 0, 0, dp(12))
            val top = horizontal()
            val texts = vertical()
            texts.addView(title)
            texts.addView(meta, lp(WRAP, WRAP).apply { topMargin = dp(2) })
            texts.addView(badge, lp(WRAP, WRAP).apply { topMargin = dp(2) })
            top.addView(texts, lp(0, WRAP, 1f))
            top.addView(share, lp(WRAP, WRAP).apply { marginStart = dp(8) })
            card.addView(top, lp(MATCH, WRAP))

            progressRow.addView(ProgressBar(this@MainActivity), lp(dp(18), dp(18)))
            progressRow.addView(progressText, lp(WRAP, WRAP).apply { marginStart = dp(8) })
            card.addView(progressRow, lp(MATCH, WRAP).apply { topMargin = dp(10) })

            preview.addView(previewText)
            card.addView(preview, lp(MATCH, WRAP).apply { topMargin = dp(10) })
            for ((i, b) in listOf(renameBtn, full, copyBtn, csv, contact, deleteBtn).withIndex()) {
                b.minHeight = dp(32)
                b.setPadding(dp(12), dp(5), dp(12), dp(5))
                b.background = pressable(color(R.color.fill), 50f)
                actions.addView(b, lp(WRAP, WRAP).apply { if (i > 0) marginStart = dp(8) })
            }
            card.addView(scrollRow(actions), lp(MATCH, WRAP).apply { topMargin = dp(10) })
            root.addView(card, lp(MATCH, WRAP))

            share.setOnClickListener { doc?.let(::sharePdf) }
            renameBtn.setOnClickListener { doc?.let { promptRename(it) } }
            deleteBtn.setOnClickListener { doc?.let(::confirmDelete) }
            title.setOnClickListener { doc?.takeIf { !it.isProcessing && it.pdfUri != null }?.let { promptRename(it) } }
            full.setOnClickListener { doc?.let(::showFullText) }
            copyBtn.setOnClickListener { doc?.let { copy(it.ocrText) } }
            csv.setOnClickListener { doc?.let { shareText(it.csvTable, "Export Table CSV") } }
            contact.setOnClickListener { doc?.let(::saveContact) }
        }

        fun bind(d: DocRecord) {
            doc = d
            title.text = d.title
            meta.text = "${d.pageCount} page(s) • ${d.scriptLabel} • ${d.date}"
            badge.visibility = if (!d.isProcessing && d.pdfUri != null) View.VISIBLE else View.GONE
            badge.setTextColor(color(if (d.isSearchable) R.color.green else R.color.label2))
            badge.text = buildString {
                append(if (d.isSearchable) "✓ Searchable PDF" else "No text found")
                if (d.isIdStitch) append(" • 2-in-1 ID")
                if (d.isRedacted) append(" • PII Redacted")
            }
            share.visibility = if (d.pdfUri != null && !d.isProcessing) View.VISIBLE else View.GONE
            progressRow.visibility = if (d.isProcessing) View.VISIBLE else View.GONE
            progressText.text = d.progress
            // OCR Off hides the text on cards only; the PDF keeps its text layer either way.
            val hasText = !d.isProcessing && d.ocrText.isNotBlank() && engine.ocrEnabled
            preview.visibility = if (hasText) View.VISIBLE else View.GONE
            previewText.text = if (hasText) d.ocrText.take(400) else ""
            // Delete also clears entries whose PDF is missing (for example v2.x cache files).
            (actions.parent as View).visibility = if (!d.isProcessing) View.VISIBLE else View.GONE
            renameBtn.visibility = if (d.pdfUri != null) View.VISIBLE else View.GONE
            full.visibility = if (hasText) View.VISIBLE else View.GONE
            copyBtn.visibility = if (hasText) View.VISIBLE else View.GONE
            csv.visibility = if (hasText && d.csvTable.isNotBlank()) View.VISIBLE else View.GONE
            contact.visibility = if (hasText && (d.phone != null || d.email != null)) View.VISIBLE else View.GONE
        }
    }

    companion object {
        private const val REQ_SCAN = 1
        private const val REQ_PICK = 2
        private const val MAX_IMPORT = 50
    }
}
