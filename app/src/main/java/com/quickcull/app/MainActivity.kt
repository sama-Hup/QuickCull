package com.quickcull.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var previewJob: Job? = null
    private var fullResJob: Job? = null
    private var currentFullResBitmap: Bitmap? = null

    private val allPhotos = mutableListOf<PhotoItem>()
    private val undoStack = ArrayDeque<Pair<Uri, Boolean>>()
    private var selectedUri: Uri? = null
    private var showTrashOnly = false

    private val editParams = EditParams()
    private var editBarVisible = false
    private var cropPortraitMode = false

    private lateinit var rvThumbs: RecyclerView
    private lateinit var thumbAdapter: ThumbAdapter
    private lateinit var photoViewer: DoubleTapZoomImageView
    private lateinit var cropOverlay: CropOverlayView
    private lateinit var tvCounter: TextView
    private lateinit var btnOpenFolder: TextView
    private lateinit var btnEditMenu: TextView
    private lateinit var btnUploadDrive: ImageView
    private lateinit var editBarContainer: ScrollView
    private lateinit var spotOverlay: SpotOverlayView
    private lateinit var btnAutoLight: TextView
    private lateinit var btnSpotLight: TextView
    private lateinit var btnCrop: TextView
    private lateinit var btnCropOrient: TextView
    private lateinit var btnWhiteBalance: TextView
    private lateinit var btnResetEdit: TextView
    private lateinit var btnSaveOverwrite: TextView
    private lateinit var tvFolderName: TextView
    private lateinit var btnFilterToggle: TextView
    private lateinit var tvEmptyHint: TextView
    private lateinit var progressFullRes: ProgressBar
    private lateinit var tvMetaBar: TextView

    private lateinit var btnDelete: TextView
    private lateinit var btnZoom1to1: TextView
    private lateinit var btnKeep: TextView
    private lateinit var btnUndo: TextView
    private lateinit var btnConfirmDelete: TextView

    // Open mobile File Manager (DocumentsUI) starting directly at Internal Storage / DCIM
    private val openFileManagerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val treeUri = result.data?.data ?: return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
        loadFolder(treeUri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rvThumbs = findViewById(R.id.rvThumbs)
        photoViewer = findViewById(R.id.photoViewer)
        cropOverlay = findViewById(R.id.cropOverlay)
        spotOverlay = findViewById(R.id.spotOverlay)
        tvCounter = findViewById(R.id.tvCounter)
        btnOpenFolder = findViewById(R.id.btnOpenFolder)
        btnEditMenu = findViewById(R.id.btnEditMenu)
        btnUploadDrive = findViewById(R.id.btnUploadDrive)
        editBarContainer = findViewById(R.id.editBarContainer)
        btnAutoLight = findViewById(R.id.btnAutoLight)
        btnSpotLight = findViewById(R.id.btnSpotLight)
        btnCrop = findViewById(R.id.btnCrop)
        btnCropOrient = findViewById(R.id.btnCropOrient)
        btnWhiteBalance = findViewById(R.id.btnWhiteBalance)
        btnResetEdit = findViewById(R.id.btnResetEdit)
        btnSaveOverwrite = findViewById(R.id.btnSaveOverwrite)
        tvFolderName = findViewById(R.id.tvFolderName)
        btnFilterToggle = findViewById(R.id.btnFilterToggle)
        tvEmptyHint = findViewById(R.id.tvEmptyHint)
        progressFullRes = findViewById(R.id.progressFullRes)
        tvMetaBar = findViewById(R.id.tvMetaBar)

        btnDelete = findViewById(R.id.btnDelete)
        btnZoom1to1 = findViewById(R.id.btnZoom1to1)
        btnKeep = findViewById(R.id.btnKeep)
        btnUndo = findViewById(R.id.btnUndo)
        btnConfirmDelete = findViewById(R.id.btnConfirmDelete)

        // Left thumbnail strip scrolls freely without switching the center photo;
        // center photo switches ONLY when the user taps a thumbnail and releases.
        thumbAdapter = ThumbAdapter(uiScope) { item ->
            selectPhoto(item.uri, scrollThumb = false)
        }
        rvThumbs.layoutManager = LinearLayoutManager(this)
        rvThumbs.adapter = thumbAdapter

        photoViewer.onDoubleTapAt = { relX, relY ->
            if (cropOverlay.visibility != View.VISIBLE) {
                if (photoViewer.isOneToOneMode) exitOneToOneMode()
                else enterOneToOneMode(relX, relY)
            }
        }

        btnOpenFolder.setOnClickListener { launchMobileFileManager() }

        btnEditMenu.setOnClickListener {
            editBarVisible = !editBarVisible
            editBarContainer.visibility = if (editBarVisible) View.VISIBLE else View.GONE
            if (!editBarVisible) resetEditsAndRefresh()
        }

        btnUploadDrive.setOnClickListener { showDriveUploadDialog() }

        btnAutoLight.setOnClickListener {
            editParams.autoLight = !editParams.autoLight
            syncEditButtons()
            renderEditedPreview()
        }

        spotOverlay.onSpotChanged = { sx, sy, sr ->
            editParams.spotX = sx
            editParams.spotY = sy
            editParams.spotRadius = sr
            renderEditedPreview()
        }

        btnSpotLight.setOnClickListener {
            editParams.spotLight = !editParams.spotLight
            if (editParams.spotLight) {
                val bmp = BitmapLoader.getCachedPreview(selectedUri ?: return@setOnClickListener)
                if (photoViewer.isOneToOneMode) exitOneToOneMode()
                spotOverlay.visibility = View.VISIBLE
                if (bmp != null) {
                    spotOverlay.post {
                        spotOverlay.initForImage(bmp.width, bmp.height, editParams.spotX, editParams.spotY, editParams.spotRadius)
                    }
                }
            } else {
                spotOverlay.visibility = View.GONE
            }
            syncEditButtons()
            renderEditedPreview()
        }

        btnWhiteBalance.setOnClickListener {
            editParams.autoWhiteBalance = !editParams.autoWhiteBalance
            syncEditButtons()
            renderEditedPreview()
        }

        btnCrop.setOnClickListener {
            if (cropOverlay.visibility == View.VISIBLE) {
                cropOverlay.visibility = View.GONE
                btnCropOrient.visibility = View.GONE
                editParams.cropRectNorm = cropOverlay.getNormalizedCropRect()
                syncEditButtons()
                renderEditedPreview()
            } else {
                val bmp = BitmapLoader.getCachedPreview(selectedUri ?: return@setOnClickListener) ?: return@setOnClickListener
                if (photoViewer.isOneToOneMode) exitOneToOneMode()
                cropOverlay.visibility = View.VISIBLE
                btnCropOrient.visibility = View.VISIBLE
                btnCropOrient.text = if (cropPortraitMode) "สลับ: แนวนอน" else "สลับ: แนวตั้ง"
                cropOverlay.post { cropOverlay.initForImage(bmp.width, bmp.height, cropPortraitMode) }
                syncEditButtons()
            }
        }

        btnCropOrient.setOnClickListener {
            cropPortraitMode = !cropPortraitMode
            btnCropOrient.text = if (cropPortraitMode) "สลับ: แนวนอน" else "สลับ: แนวตั้ง"
            val bmp = BitmapLoader.getCachedPreview(selectedUri ?: return@setOnClickListener) ?: return@setOnClickListener
            cropOverlay.initForImage(bmp.width, bmp.height, cropPortraitMode)
        }

        btnResetEdit.setOnClickListener { resetEditsAndRefresh() }
        btnSaveOverwrite.setOnClickListener { saveEditedOverwriteOriginal() }

        btnFilterToggle.setOnClickListener {
            showTrashOnly = !showTrashOnly
            val list = getFilteredList()
            selectedUri = list.firstOrNull()?.uri
            resetEditsSilent()
            refreshUI()
        }

        btnDelete.setOnClickListener { toggleDeleteCurrent() }
        btnKeep.setOnClickListener { toggleKeepCurrent() }
        btnUndo.setOnClickListener { undoLast() }
        btnZoom1to1.setOnClickListener {
            if (photoViewer.isOneToOneMode) exitOneToOneMode()
            else enterOneToOneMode(0.5f, 0.5f)
        }
        btnConfirmDelete.setOnClickListener { confirmRealDeleteDialog() }
    }

    private fun launchMobileFileManager() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val dcimUri = Uri.parse("content://com.android.externalstorage.documents/document/primary:DCIM")
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, dcimUri)
            }
        }
        openFileManagerLauncher.launch(intent)
    }

    private fun resetEditsSilent() {
        editParams.reset()
        cropOverlay.visibility = View.GONE
        btnCropOrient.visibility = View.GONE
        cropPortraitMode = false
        spotOverlay.visibility = View.GONE
        syncEditButtons()
    }

    private fun resetEditsAndRefresh() {
        resetEditsSilent()
        showCurrentFastPreview()
    }

    private fun syncEditButtons() {
        val activeColor = Color.parseColor("#F59E0B")
        val normalColor = Color.parseColor("#F3F4F6")
        btnAutoLight.setTextColor(if (editParams.autoLight) activeColor else normalColor)
        btnSpotLight.setTextColor(if (editParams.spotLight) activeColor else normalColor)
        btnWhiteBalance.setTextColor(if (editParams.autoWhiteBalance) activeColor else normalColor)
        btnCrop.setTextColor(if (cropOverlay.visibility == View.VISIBLE || editParams.cropRectNorm != null) activeColor else normalColor)
    }

    private fun renderEditedPreview() {
        val item = getSelectedPhoto() ?: return
        val base = BitmapLoader.getCachedPreview(item.uri) ?: return
        if (!editParams.hasAny()) {
            photoViewer.showFastPreview(base)
            return
        }
        uiScope.launch {
            val previewParams = editParams.copy(
                cropRectNorm = if (cropOverlay.visibility == View.VISIBLE) null else editParams.cropRectNorm
            )
            val edited = ImageEditor.applyEdits(base, previewParams)
            if (selectedUri == item.uri) {
                photoViewer.showFastPreview(edited)
            }
        }
    }

    private fun saveEditedOverwriteOriginal() {
        val item = getSelectedPhoto() ?: return
        if (cropOverlay.visibility == View.VISIBLE) {
            editParams.cropRectNorm = cropOverlay.getNormalizedCropRect()
            cropOverlay.visibility = View.GONE
        }
        if (!editParams.hasAny()) {
            Toast.makeText(this, "ยังไม่ได้เลือกการปรับแต่งภาพ", Toast.LENGTH_SHORT).show()
            return
        }

        progressFullRes.visibility = View.VISIBLE
        btnSaveOverwrite.isEnabled = false
        uiScope.launch {
            val fullOrig = BitmapLoader.loadFullRes1to1(this@MainActivity, item.uri)
            if (fullOrig == null) {
                progressFullRes.visibility = View.GONE
                btnSaveOverwrite.isEnabled = true
                Toast.makeText(this@MainActivity, "อ่านไฟล์ต้นฉบับไม่สำเร็จ", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val editedFull = ImageEditor.applyEdits(fullOrig, editParams)
            fullOrig.recycle()

            val ok = ImageEditor.overwriteOriginalFile(this@MainActivity, item.uri, editedFull)
            editedFull.recycle()

            progressFullRes.visibility = View.GONE
            btnSaveOverwrite.isEnabled = true
            if (ok) {
                BitmapLoader.invalidateUri(item.uri)
                resetEditsSilent()
                refreshUI()
                Toast.makeText(this@MainActivity, "บันทึกทับ ${item.name} เต็มคุณภาพแล้ว!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@MainActivity, "บันทึกทับไม่สำเร็จ (ตรวจสอบสิทธิ์โฟลเดอร์)", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showDriveUploadDialog() {
        val item = getSelectedPhoto()
        val keptItems = allPhotos.filter { !it.deleted && it.kept }
        val prefs = getSharedPreferences("quickcull_prefs", Context.MODE_PRIVATE)
        val savedGasUrl = prefs.getString("gas_url", "") ?: ""

        val options = arrayOf(
            "อัปโหลดรูปปัจจุบันเข้าโฟลเดอร์ Drive (Apps Script)",
            "อัปโหลดรูปที่ติดดาว ★ ทั้งหมด (${keptItems.size} รูป) เข้า Drive",
            "ส่งรูปเข้าแอพ Google Drive บนมือถือโดยตรง",
            "เปิดโฟลเดอร์ปลายทางใน Google Drive",
            "ตั้งค่าลิงก์ Apps Script Web App"
        )

        AlertDialog.Builder(this)
            .setTitle("Google Drive (${DriveUploader.DEFAULT_FOLDER_ID.take(12)}...)")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (item == null) Toast.makeText(this, "ยังไม่ได้เลือกรูป", Toast.LENGTH_SHORT).show()
                        else if (savedGasUrl.isBlank()) promptGasUrlDialog(prefs)
                        else uploadPhotosToDrive(savedGasUrl, listOf(item))
                    }
                    1 -> {
                        if (keptItems.isEmpty()) Toast.makeText(this, "ยังไม่มีรูปที่ติดดาว ★", Toast.LENGTH_SHORT).show()
                        else if (savedGasUrl.isBlank()) promptGasUrlDialog(prefs)
                        else uploadPhotosToDrive(savedGasUrl, keptItems)
                    }
                    2 -> shareToGoogleDriveApp(if (keptItems.isNotEmpty()) keptItems else listOfNotNull(item))
                    3 -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DriveUploader.DEFAULT_FOLDER_URL)))
                    4 -> promptGasUrlDialog(prefs)
                }
            }
            .setNegativeButton("ปิด", null)
            .show()
    }

    private fun promptGasUrlDialog(prefs: android.content.SharedPreferences) {
        val input = EditText(this).apply {
            hint = "https://script.google.com/macros/s/.../exec"
            setText(prefs.getString("gas_url", ""))
        }
        AlertDialog.Builder(this)
            .setTitle("ตั้งค่า Apps Script Web App URL")
            .setMessage("วางลิงก์ Web App จาก google_drive_apps_script_Code.gs เพื่ออัปโหลดเข้าโฟลเดอร์ ${DriveUploader.DEFAULT_FOLDER_ID} อัตโนมัติ")
            .setView(input)
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("บันทึก") { _, _ ->
                prefs.edit().putString("gas_url", input.text.toString().trim()).apply()
                Toast.makeText(this, "บันทึกลิงก์ Apps Script แล้ว", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun uploadPhotosToDrive(gasUrl: String, targets: List<PhotoItem>) {
        progressFullRes.visibility = View.VISIBLE
        Toast.makeText(this, "กำลังอัปโหลด ${targets.size} รูปไปที่ Google Drive...", Toast.LENGTH_SHORT).show()
        uiScope.launch {
            var ok = 0
            for (p in targets) {
                if (DriveUploader.uploadViaAppsScript(this@MainActivity, gasUrl, DriveUploader.DEFAULT_FOLDER_ID, p.uri, p.name)) {
                    ok++
                }
            }
            progressFullRes.visibility = View.GONE
            Toast.makeText(this@MainActivity, "อัปโหลดเข้า Google Drive สำเร็จ $ok / ${targets.size} รูป", Toast.LENGTH_LONG).show()
        }
    }

    private fun shareToGoogleDriveApp(targets: List<PhotoItem>) {
        if (targets.isEmpty()) {
            Toast.makeText(this, "ไม่มีรูปที่จะส่ง", Toast.LENGTH_SHORT).show()
            return
        }
        val uris = ArrayList(targets.map { it.uri })
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setPackage("com.google.android.apps.docs")
        }
        try {
            startActivity(intent)
        } catch (_: Throwable) {
            intent.setPackage(null)
            startActivity(Intent.createChooser(intent, "อัปโหลดไปที่ Google Drive"))
        }
    }

    private fun loadFolder(treeUri: Uri) {
        releaseFullResBitmap()
        BitmapLoader.clearAll()
        resetEditsSilent()
        tvFolderName.text = "กำลังสแกนโฟลเดอร์..."
        uiScope.launch {
            val found = withContext(Dispatchers.IO) {
                val rootDoc = DocumentFile.fromTreeUri(this@MainActivity, treeUri)
                val list = mutableListOf<PhotoItem>()
                rootDoc?.listFiles()?.forEach { doc ->
                    val name = doc.name ?: return@forEach
                    if (doc.isFile && isImageName(name)) {
                        list.add(PhotoItem(doc.uri, name, doc.length()))
                    }
                }
                list.sortBy { it.name.lowercase() }
                Pair(rootDoc?.name ?: "โฟลเดอร์รูป", list)
            }

            allPhotos.clear()
            allPhotos.addAll(found.second)
            undoStack.clear()
            showTrashOnly = false
            tvFolderName.text = "${found.first} (${allPhotos.size} รูป)"
            selectedUri = allPhotos.firstOrNull()?.uri
            refreshUI()
            if (allPhotos.isEmpty()) {
                Toast.makeText(this@MainActivity, "ไม่พบไฟล์รูปในโฟลเดอร์นี้", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun isImageName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".heic")
    }

    private fun getFilteredList(): List<PhotoItem> =
        if (showTrashOnly) allPhotos.filter { it.deleted } else allPhotos.filter { !it.deleted }

    private fun getSelectedPhoto(): PhotoItem? = allPhotos.firstOrNull { it.uri == selectedUri }

    private fun refreshUI() {
        val list = getFilteredList()
        val trashCount = allPhotos.count { it.deleted }
        val activeCount = allPhotos.size - trashCount

        btnFilterToggle.text = if (showTrashOnly) "ถังขยะ ($trashCount)" else "คัดอยู่ ($activeCount)"
        btnConfirmDelete.text = "ลบ ($trashCount)"
        btnUndo.alpha = if (undoStack.isEmpty()) 0.4f else 1.0f

        thumbAdapter.items = list
        thumbAdapter.selectedUri = selectedUri
        thumbAdapter.notifyDataSetChanged()

        val idx = list.indexOfFirst { it.uri == selectedUri }
        tvCounter.text = if (idx >= 0) "${idx + 1} / ${list.size}" else "0 / ${list.size}"

        showCurrentFastPreview()
    }

    private fun selectPhoto(uri: Uri, scrollThumb: Boolean) {
        if (selectedUri == uri) return
        resetEditsSilent()
        val list = getFilteredList()
        val prevIdx = list.indexOfFirst { it.uri == selectedUri }
        val idx = list.indexOfFirst { it.uri == uri }
        selectedUri = uri
        tvCounter.text = if (idx >= 0) "${idx + 1} / ${list.size}" else "0 / ${list.size}"
        thumbAdapter.selectedUri = uri
        if (prevIdx >= 0) thumbAdapter.notifyItemChanged(prevIdx)
        if (idx >= 0) thumbAdapter.notifyItemChanged(idx)
        if (scrollThumb && idx >= 0) rvThumbs.scrollToPosition(idx)
        showCurrentFastPreview()
    }

    private fun showCurrentFastPreview() {
        previewJob?.cancel()
        fullResJob?.cancel()
        releaseFullResBitmap()
        progressFullRes.visibility = View.GONE

        val item = getSelectedPhoto()
        if (item == null) {
            photoViewer.showFastPreview(null)
            tvEmptyHint.visibility = View.VISIBLE
            tvMetaBar.visibility = View.GONE
            return
        }

        tvEmptyHint.visibility = View.GONE
        tvMetaBar.visibility = View.VISIBLE
        tvMetaBar.text = "${item.name}\n${formatSize(item.sizeBytes)}\n720px"

        btnDelete.text = if (item.deleted) "กู้คืน" else "ลบรูป"
        btnDelete.setBackgroundResource(if (item.deleted) R.drawable.bg_btn_green else R.drawable.bg_btn_red)
        btnKeep.setTextColor(if (item.kept) Color.parseColor("#10B981") else Color.parseColor("#F3F4F6"))

        val cached = BitmapLoader.getCachedPreview(item.uri)
        if (cached != null) {
            photoViewer.showFastPreview(cached)
        } else {
            BitmapLoader.getCachedThumb(item.uri)?.let { photoViewer.showFastPreview(it) }
            previewJob = uiScope.launch {
                val bmp = BitmapLoader.loadFastPreview(this@MainActivity, item.uri, 720)
                if (selectedUri == item.uri && !photoViewer.isOneToOneMode && bmp != null) {
                    photoViewer.showFastPreview(bmp)
                }
            }
        }

        val list = getFilteredList()
        val idx = list.indexOfFirst { it.uri == item.uri }
        listOf(idx + 1, idx - 1, idx + 2, idx - 2).forEach { nIdx ->
            if (nIdx in list.indices) {
                val nUri = list[nIdx].uri
                if (BitmapLoader.getCachedPreview(nUri) == null) {
                    uiScope.launch { BitmapLoader.loadFastPreview(this@MainActivity, nUri, 720) }
                }
            }
        }
    }

    private fun enterOneToOneMode(relX: Float, relY: Float) {
        val item = getSelectedPhoto() ?: return
        fullResJob?.cancel()
        progressFullRes.visibility = View.VISIBLE
        fullResJob = uiScope.launch {
            val fullBmp = BitmapLoader.loadFullRes1to1(this@MainActivity, item.uri)
            progressFullRes.visibility = View.GONE
            if (fullBmp != null && selectedUri == item.uri) {
                releaseFullResBitmap()
                currentFullResBitmap = fullBmp
                photoViewer.showOneToOneFullRes(fullBmp, relX, relY)
                tvMetaBar.text = "${item.name}\n${fullBmp.width}×${fullBmp.height}\n1:1 FULL"
            } else {
                Toast.makeText(this@MainActivity, "โหลดภาพ 1:1 ไม่สำเร็จ", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun exitOneToOneMode() {
        fullResJob?.cancel()
        progressFullRes.visibility = View.GONE
        showCurrentFastPreview()
    }

    private fun releaseFullResBitmap() {
        currentFullResBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        currentFullResBitmap = null
    }

    private fun navigateDelta(delta: Int) {
        val list = getFilteredList()
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.uri == selectedUri }.coerceAtLeast(0)
        val next = (idx + delta).coerceIn(0, list.lastIndex)
        selectPhoto(list[next].uri, scrollThumb = true)
    }

    private fun toggleDeleteCurrent() {
        val list = getFilteredList()
        val item = getSelectedPhoto() ?: return
        val currentIdx = list.indexOfFirst { it.uri == item.uri }
        val prevDeleted = item.deleted
        item.deleted = !prevDeleted
        undoStack.addLast(item.uri to prevDeleted)

        val nextList = getFilteredList()
        selectedUri = if (nextList.isNotEmpty()) {
            nextList[currentIdx.coerceIn(0, nextList.lastIndex)].uri
        } else null
        resetEditsSilent()
        refreshUI()
    }

    private fun toggleKeepCurrent() {
        val item = getSelectedPhoto() ?: return
        if (item.deleted) return
        item.kept = !item.kept
        refreshUI()
    }

    private fun undoLast() {
        if (undoStack.isEmpty()) return
        val (uri, prevDeleted) = undoStack.removeLast()
        val item = allPhotos.firstOrNull { it.uri == uri } ?: return
        item.deleted = prevDeleted
        if (!item.deleted) showTrashOnly = false
        selectedUri = item.uri
        resetEditsSilent()
        refreshUI()
    }

    private fun confirmRealDeleteDialog() {
        val trashed = allPhotos.filter { it.deleted }
        if (trashed.isEmpty()) {
            Toast.makeText(this, "ยังไม่มีรูปในถังขยะ", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("ยืนยันลบไฟล์จริง")
            .setMessage("ต้องการลบไฟล์ทั้ง ${trashed.size} รูปออกจากโฟลเดอร์ถาวรหรือไม่?")
            .setNegativeButton("ยกเลิก", null)
            .setPositiveButton("ลบถาวร") { _, _ -> executeRealDelete(trashed) }
            .show()
    }

    private fun executeRealDelete(trashed: List<PhotoItem>) {
        uiScope.launch {
            var deletedCount = 0
            val removedUris = mutableSetOf<Uri>()
            withContext(Dispatchers.IO) {
                for (item in trashed) {
                    val doc = DocumentFile.fromSingleUri(this@MainActivity, item.uri)
                    if (doc != null && doc.delete()) {
                        deletedCount++
                        removedUris.add(item.uri)
                    }
                }
            }
            allPhotos.removeAll { it.uri in removedUris }
            undoStack.clear()
            showTrashOnly = false
            selectedUri = allPhotos.firstOrNull()?.uri
            refreshUI()
            Toast.makeText(
                this@MainActivity,
                "ลบไฟล์จริงสำเร็จ $deletedCount / ${trashed.size} รูป",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "-"
        return if (bytes < 1024 * 1024) "${bytes / 1024} KB"
        else String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseFullResBitmap()
        uiScope.cancel()
    }
}
