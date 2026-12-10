package com.pdfreader.boom

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var homeLayout: View
    private lateinit var filesLayout: View
    private lateinit var filesRecycler: RecyclerView
    private lateinit var emptyText: TextView
    private lateinit var filesAdapter: PdfAdapter
    private val pdfFiles = mutableListOf<File>()
    private var pendingPdfName: String = ""

    private val pickImages = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (!uris.isNullOrEmpty()) buildPdf(pendingPdfName, uris)
    }

    private val requestPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        val denied = permissions.filterValues { !it }.keys
        if (denied.isNotEmpty()) {
            Toast.makeText(this, "Some permissions were denied.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        askForPermissions()

        homeLayout = findViewById(R.id.homeLayout)
        filesLayout = findViewById(R.id.filesLayout)
        filesRecycler = findViewById(R.id.filesRecycler)
        emptyText = findViewById(R.id.emptyText)

        filesAdapter = PdfAdapter(pdfFiles) { file ->
            val intent = Intent(this, PdfViewerActivity::class.java)
            intent.putExtra("pdf_path", file.absolutePath)
            startActivity(intent)
        }
        filesRecycler.layoutManager = LinearLayoutManager(this)
        filesRecycler.adapter = filesAdapter

        findViewById<View>(R.id.fabAdd).setOnClickListener { askPdfName() }
        findViewById<View>(R.id.btnHome).setOnClickListener { showHome() }
        findViewById<View>(R.id.btnFiles).setOnClickListener { showFiles() }

        showHome()
        loadPdfFiles()
    }

    private fun askForPermissions() {
        val permissionsList = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionsList.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                permissionsList.add(Manifest.permission.READ_MEDIA_IMAGES)
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissionsList.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }

        if (permissionsList.isNotEmpty()) {
            requestPermissions.launch(permissionsList.toTypedArray())
        }
    }

    private fun askPdfName() {
        val input = EditText(this).apply {
            hint = "PDF Name"
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        AlertDialog.Builder(this)
            .setTitle("Create PDF")
            .setView(input)
            .setPositiveButton("Next") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    pendingPdfName = name
                    pickImages.launch("image/*")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun buildPdf(name: String, uris: List<Uri>) {
        try {
            val doc = PdfDocument()
            var pageNo = 1
            for (uri in uris) {
                val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                if (bmp != null) {
                    val info = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, pageNo++).create()
                    val page = doc.startPage(info)
                    page.canvas.drawBitmap(bmp, 0f, 0f, null)
                    doc.finishPage(page)
                }
            }
            val dir = File(getExternalFilesDir(null), "PDFs").apply { if (!exists()) mkdirs() }
            val safeName = name.replace(Regex("[^a-zA-Z0-9 _-]"), "_")
            val outFile = File(dir, "$safeName.pdf")
            FileOutputStream(outFile).use { doc.writeTo(it) }
            doc.close()
            
            Toast.makeText(this, "Created: ${outFile.name}", Toast.LENGTH_SHORT).show()
            showFiles()
        } catch (e: Exception) {
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadPdfFiles() {
        val dir = File(getExternalFilesDir(null), "PDFs").apply { if (!exists()) mkdirs() }
        pdfFiles.clear()
        pdfFiles.addAll(dir.listFiles { f -> f.extension.equals("pdf", true) }?.sortedByDescending { it.lastModified() } ?: emptyList())
        filesAdapter.notifyDataSetChanged()
        emptyText.isVisible = pdfFiles.isEmpty()
    }

    private fun showHome() {
        homeLayout.isVisible = true
        filesLayout.isVisible = false
    }

    private fun showFiles() {
        homeLayout.isVisible = false
        filesLayout.isVisible = true
        loadPdfFiles()
    }
}

class PdfAdapter(private val items: List<File>, private val onClick: (File) -> Unit) : RecyclerView.Adapter<PdfAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) { val name: TextView = v.findViewById(R.id.pdfName) }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(LayoutInflater.from(parent.context).inflate(R.layout.item_pdf, parent, false))
    }
    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.name.text = items[position].nameWithoutExtension
        holder.itemView.setOnClickListener { onClick(items[position]) }
    }
    override fun getItemCount() = items.size
}
