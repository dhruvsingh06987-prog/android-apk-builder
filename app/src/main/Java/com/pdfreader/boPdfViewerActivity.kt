package com.pdfreader.boom

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class PdfViewerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pdf_viewer)

        val path = intent.getStringExtra("pdf_path") ?: return
        val file = File(path)
        val recycler = findViewById<RecyclerView>(R.id.pdfPagesRecycler)
        recycler.layoutManager = LinearLayoutManager(this)

        try {
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(descriptor)
            recycler.adapter = PageAdapter(renderer)
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to open PDF", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}

class PageAdapter(private val renderer: PdfRenderer) : RecyclerView.Adapter<PageAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) { val img: ImageView = v.findViewById(R.id.pageImage) }
    
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(LayoutInflater.from(parent.context).inflate(R.layout.item_pdf_page, parent, false))
    }
    
    override fun onBindViewHolder(holder: VH, position: Int) {
        val page = renderer.openPage(position)
        val bmp = Bitmap.createBitmap((page.width * 1.5).toInt(), (page.height * 1.5).toInt(), Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE) 
        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        holder.img.setImageBitmap(bmp)
        page.close()
    }
    
    override fun getItemCount() = renderer.pageCount
}
