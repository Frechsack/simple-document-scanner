package de.frechsack.simplescanner.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import de.frechsack.simplescanner.R
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItemDefaults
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

private const val BUSY_ALL = -1L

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
    var exportFor by remember { mutableStateOf<List<Long>?>(null) }
    // Mehrfachauswahl: leer = normaler Modus
    var selection by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = selecting) { selection = emptySet() }

    val scan = rememberScanLauncher { uris -> vm.createDocument(uris, onOpen) }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text(pluralStringResource(R.plurals.selected_count, selection.size, selection.size)) },
                    navigationIcon = {
                        IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel)) }
                    },
                    actions = {
                        IconButton(onClick = { docs?.let { all -> selection = all.map { it.id }.toSet() } }) {
                            Icon(Icons.Default.SelectAll, contentDescription = stringResource(R.string.select_all))
                        }
                        IconButton(onClick = { exportFor = docs.orEmpty().map { it.id }.filter { it in selection } }) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.share_pdf))
                        }
                    },
                )
            } else TopAppBar(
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
            if (!selecting) ExtendedFloatingActionButton(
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
                            sharing = sharingId == doc.id || sharingId == BUSY_ALL,
                            selecting = selecting,
                            selected = doc.id in selection,
                            onClick = {
                                if (selecting) selection = if (doc.id in selection) selection - doc.id else selection + doc.id
                                else onOpen(doc.id)
                            },
                            onLongClick = { selection = selection + doc.id },
                            onShare = { exportFor = listOf(doc.id) },
                            onRename = { renaming = doc },
                            onDelete = { deleting = doc },
                        )
                    }
                }
            }
        }
    }

    exportFor?.let { ids ->
        ExportDialog(
            initial = remember { vm.exportOptions() },
            initialRecipient = remember { vm.recipient() },
            estimate = { vm.estimateSize(ids, it) },
            onDismiss = { exportFor = null },
            onConfirm = { options, recipient, viaEmail ->
                exportFor = null
                sharingId = ids.singleOrNull() ?: BUSY_ALL
                vm.saveRecipient(recipient)
                vm.exportMany(ids, options) { result ->
                    sharingId = null
                    selection = emptySet()
                    result.onSuccess { if (viaEmail) emailPdfs(context, it, recipient) else sharePdfs(context, it) }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentRow(
    doc: DocumentListItem,
    thumbnail: java.io.File?,
    sharing: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        ),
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
            if (selecting) {
                Checkbox(checked = selected, onCheckedChange = null)
            } else if (sharing) {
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
