package de.frechsack.simplescanner.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import de.frechsack.simplescanner.R
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import de.frechsack.simplescanner.data.DocumentListItem
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentListScreen(onOpen: (Long) -> Unit, vm: ListViewModel = viewModel()) {
    val context = LocalContext.current
    val docs by vm.documents.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var searching by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<DocumentListItem?>(null) }
    var deleting by remember { mutableStateOf<DocumentListItem?>(null) }
    var sharingId by remember { mutableStateOf<Long?>(null) }
    var exportFor by remember { mutableStateOf<Long?>(null) }

    val scan = rememberScanLauncher { uris -> vm.createDocument(uris, onOpen) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        TextField(
                            value = query,
                            onValueChange = { vm.query.value = it },
                            placeholder = { Text(stringResource(R.string.search_hint)) },
                            singleLine = true,
                        )
                    } else {
                        Text(stringResource(R.string.documents))
                    }
                },
                actions = {
                    IconButton(onClick = {
                        searching = !searching
                        if (!searching) vm.query.value = ""
                    }) {
                        Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = stringResource(R.string.search))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = scan,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.scan)) },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val list = docs
            when {
                list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                list.isEmpty() -> Text(
                    stringResource(if (query.isBlank()) R.string.empty_documents else R.string.no_results),
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(list, key = { it.id }) { doc ->
                        DocumentRow(
                            doc = doc,
                            thumbnail = doc.coverFileName?.let { vm.imageFile(doc.id, it) },
                            sharing = sharingId == doc.id,
                            onClick = { onOpen(doc.id) },
                            onShare = { exportFor = doc.id },
                            onRename = { renaming = doc },
                            onDelete = { deleting = doc },
                        )
                    }
                }
            }
        }
    }

    exportFor?.let { id ->
        ExportDialog(
            initial = remember { vm.exportOptions() },
            estimate = { vm.estimateSize(id, it) },
            onDismiss = { exportFor = null },
            onConfirm = { options ->
                exportFor = null
                sharingId = id
                vm.export(id, options) { result ->
                    sharingId = null
                    result.onSuccess { sharePdf(context, it) }
                        .onFailure { Toast.makeText(context, context.getString(R.string.export_failed, it.message), Toast.LENGTH_LONG).show() }
                }
            },
        )
    }
    renaming?.let { doc ->
        RenameDialog(doc.name, onDismiss = { renaming = null }) { vm.rename(doc.id, it); renaming = null }
    }
    deleting?.let { doc ->
        ConfirmDialog(
            title = stringResource(R.string.delete_document_title),
            message = stringResource(R.string.delete_document_message, doc.name, doc.pageCount),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { deleting = null },
        ) { vm.delete(doc.id); deleting = null }
    }
}

@Composable
private fun DocumentRow(
    doc: DocumentListItem,
    thumbnail: java.io.File?,
    sharing: Boolean,
    onClick: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            if (thumbnail != null) {
                AsyncImage(
                    model = thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp, 72.dp).clip(RoundedCornerShape(6.dp)),
                )
            } else {
                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(56.dp))
            }
        },
        headlineContent = { Text(doc.name, maxLines = 1) },
        supportingContent = {
            Column {
                Text(pluralStringResource(R.plurals.pages, doc.pageCount, doc.pageCount))
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(doc.updatedAt)))
            }
        },
        trailingContent = {
            if (sharing) {
                CircularProgressIndicator(Modifier.size(24.dp))
            } else {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.share_pdf)) }, onClick = { menu = false; onShare() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        },
    )
}
