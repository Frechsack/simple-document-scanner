package de.frechsack.simplescanner.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import de.frechsack.simplescanner.ScannerApp
import de.frechsack.simplescanner.data.DocumentEntity
import de.frechsack.simplescanner.data.ExportOptions
import de.frechsack.simplescanner.data.DocumentListItem
import de.frechsack.simplescanner.data.DocumentRepository
import de.frechsack.simplescanner.data.PageEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ListViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as ScannerApp).repository

    val query = MutableStateFlow("")
    val documents: StateFlow<List<DocumentListItem>?> = query
        .flatMapLatest { repo.observeList(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Legt ein Dokument aus den gescannten Seiten an und meldet dessen ID zurück. */
    fun createDocument(uris: List<Uri>, onCreated: (Long) -> Unit) = viewModelScope.launch {
        val id = repo.createDocument()
        repo.addPages(id, uris)
        onCreated(id)
    }

    fun rename(id: Long, name: String) = viewModelScope.launch { repo.rename(id, name) }
    fun delete(id: Long) = viewModelScope.launch { repo.deleteDocument(id) }

    fun exportMany(ids: List<Long>, options: ExportOptions, onResult: (Result<List<File>>) -> Unit) = viewModelScope.launch {
        repo.saveExportOptions(options)
        onResult(runCatching { repo.exportPdfs(ids, options) })
    }

    fun exportOptions() = repo.loadExportOptions()
    fun recipient() = repo.loadRecipient()
    fun saveRecipient(email: String) = repo.saveRecipient(email)
    suspend fun estimateSize(ids: List<Long>, o: ExportOptions) = repo.estimateSize(ids, o)

    fun imageFile(docId: Long, fileName: String) = repo.imageFile(docId, fileName)
}

class EditorViewModel(app: Application, val docId: Long) : AndroidViewModel(app) {
    private val repo = (app as ScannerApp).repository

    val document: StateFlow<DocumentEntity?> = repo.observeDocument(docId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val pages: StateFlow<List<PageEntity>?> = repo.observePages(docId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val exporting = MutableStateFlow(false)

    fun addPages(uris: List<Uri>) = viewModelScope.launch { repo.addPages(docId, uris) }
    fun replacePage(pageId: Long, uri: Uri) = viewModelScope.launch { repo.replacePage(pageId, uri) }
    fun rotate(pageId: Long, clockwise: Boolean) = viewModelScope.launch { repo.rotatePage(pageId, clockwise) }
    fun deletePage(pageId: Long) = viewModelScope.launch { repo.deletePage(pageId) }
    fun reorder(ids: List<Long>) = viewModelScope.launch { repo.reorder(docId, ids) }
    fun rename(name: String) = viewModelScope.launch { repo.rename(docId, name) }

    fun exportOptions() = repo.loadExportOptions()
    fun recipient() = repo.loadRecipient()
    fun saveRecipient(email: String) = repo.saveRecipient(email)
    suspend fun estimateSize(o: ExportOptions) = repo.estimateSize(docId, o)

    fun export(options: ExportOptions, onResult: (Result<File>) -> Unit) = viewModelScope.launch {
        exporting.value = true
        repo.saveExportOptions(options)
        val result = runCatching { repo.exportPdf(docId, options) }
        exporting.value = false
        onResult(result)
    }

    fun imageFile(fileName: String) = repo.imageFile(docId, fileName)

    class Factory(private val docId: Long) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
            EditorViewModel(extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!, docId) as T
    }
}
