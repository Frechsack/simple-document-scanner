package de.frechsack.simplescanner

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import de.frechsack.simplescanner.data.AppDatabase
import de.frechsack.simplescanner.data.DocumentRepository

class ScannerApp : Application() {
    lateinit var repository: DocumentRepository
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        repository = DocumentRepository(this, AppDatabase.create(this))
        repository.resumePendingOcr()
    }
}
