package de.frechsack.simplescanner.ui

import androidx.compose.ui.res.stringResource
import de.frechsack.simplescanner.R
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import de.frechsack.simplescanner.data.PageEntity
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(docId: Long, onBack: () -> Unit) {
    val vm: EditorViewModel = viewModel(key = "editor-$docId", factory = EditorViewModel.Factory(docId))
    val context = LocalContext.current
    val document by vm.document.collectAsStateWithLifecycle()
    val stored by vm.pages.collectAsStateWithLifecycle()
    val exporting by vm.exporting.collectAsStateWithLifecycle()

    // Lokale Kopie, damit das Ziehen sofort sichtbar ist; sie folgt der Datenbank, solange nicht gezogen wird.
    var items by remember { mutableStateOf<List<PageEntity>>(emptyList()) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(stored, dragging) {
        if (!dragging) stored?.let { items = it }
    }

    var selectedId by remember { mutableStateOf<Long?>(null) }
    var preview by remember { mutableStateOf<PageEntity?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<PageEntity?>(null) }
    var replaceTarget by remember { mutableStateOf<Long?>(null) }

    // Auswahl aufheben, wenn die Seite verschwunden ist.
    LaunchedEffect(stored) {
        if (selectedId != null && stored?.none { it.id == selectedId } == true) selectedId = null
    }

    val addScan = rememberScanLauncher { vm.addPages(it) }
    val replaceScan = rememberScanLauncher(maxPages = 1) { uris ->
        replaceTarget?.let { vm.replacePage(it, uris.first()) }
        replaceTarget = null
    }

    val gridState = rememberLazyGridState()
    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        items = items.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }

    val selected = items.firstOrNull { it.id == selectedId }

    val scope = rememberCoroutineScope()
    // Reihenfolge erst speichern, dann die lokale Kopie wieder an die Datenbank koppeln (kein Zurückspringen).
    val onDragStopped: () -> Unit = {
        val ids = items.map { it.id }
        scope.launch {
            vm.reorder(ids).join()
            dragging = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        document?.name.orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { renaming = true },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                },
                actions = {
                    if (exporting) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
                    } else {
                        IconButton(
                            enabled = items.isNotEmpty(),
                            onClick = { showExport = true },
                        ) { Icon(Icons.Default.Share, contentDescription = stringResource(R.string.share_pdf)) }
                    }
                },
            )
        },
        bottomBar = {
            if (selected != null) {
                ActionBar(
                    actions = listOf(
                        BarAction(Icons.Default.RotateLeft, R.string.rotate_left) { vm.rotate(selected.id, clockwise = false) },
                        BarAction(Icons.Default.RotateRight, R.string.rotate_right) { vm.rotate(selected.id, clockwise = true) },
                        BarAction(Icons.Default.DocumentScanner, R.string.rescan) { replaceTarget = selected.id; replaceScan() },
                        BarAction(Icons.Default.Fullscreen, R.string.view) { preview = selected },
                        BarAction(Icons.Default.Delete, R.string.delete) { deleteTarget = selected },
                    ),
                )
            }
        },
        floatingActionButton = {
            if (selected == null) {
                ExtendedFloatingActionButton(
                    onClick = addScan,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.add_pages)) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (stored == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (items.isEmpty()) {
                Text(stringResource(R.string.no_pages), Modifier.align(Alignment.Center))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    state = gridState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(items, key = { it.id }) { page ->
                        ReorderableItem(reorderState, key = page.id) { isDragging ->
                            PageCard(
                                page = page,
                                number = items.indexOf(page) + 1,
                                file = vm.imageFile(page.fileName),
                                selected = page.id == selectedId,
                                elevated = isDragging,
                                modifier = Modifier
                                    .longPressDraggableHandle(
                                        onDragStarted = { dragging = true },
                                        onDragStopped = onDragStopped,
                                    )
                                    .clickable { selectedId = if (selectedId == page.id) null else page.id },
                                dragHandle = Modifier.draggableHandle(
                                    onDragStarted = { dragging = true },
                                    onDragStopped = onDragStopped,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExport) {
        ExportDialog(
            initial = remember { vm.exportOptions() },
            initialRecipient = remember { vm.recipient() },
            estimate = { vm.estimateSize(it) },
            onDismiss = { showExport = false },
            onConfirm = { options, recipient, viaEmail ->
                showExport = false
                vm.saveRecipient(recipient)
                vm.export(options) { result ->
                    result.onSuccess { if (viaEmail) emailPdf(context, it, recipient) else sharePdf(context, it) }
                        .onFailure { Toast.makeText(context, context.getString(R.string.export_failed, it.message), Toast.LENGTH_LONG).show() }
                }
            },
        )
    }
    if (renaming) {
        RenameDialog(document?.name.orEmpty(), onDismiss = { renaming = false }) { vm.rename(it); renaming = false }
    }
    deleteTarget?.let { page ->
        ConfirmDialog(
            title = stringResource(R.string.delete_page_title),
            message = stringResource(R.string.delete_page_message),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { deleteTarget = null },
        ) { vm.deletePage(page.id); deleteTarget = null }
    }
    preview?.let { page ->
        Dialog(onDismissRequest = { preview = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize().clickable { preview = null }, color = Color.Black) {
                AsyncImage(
                    model = vm.imageFile(page.fileName),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun PageCard(
    page: PageEntity,
    number: Int,
    file: java.io.File,
    selected: Boolean,
    elevated: Boolean,
    dragHandle: Modifier,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = if (elevated) 12.dp else 2.dp),
    ) {
        Box {
            AsyncImage(
                model = file,
                contentDescription = stringResource(R.string.page_number, number),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(4.dp)),
            )
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(bottomStart = 12.dp),
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Icon(
                    Icons.Default.DragHandle,
                    contentDescription = stringResource(R.string.reorder),
                    modifier = dragHandle.padding(8.dp).size(28.dp),
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(topEnd = 8.dp),
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                Text("$number", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelLarge)
            }
            if (page.ocrJson == null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(topStart = 8.dp),
                    modifier = Modifier.align(Alignment.BottomEnd),
                ) {
                    Column(Modifier.padding(6.dp)) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) }
                }
            }
        }
    }
}

private class BarAction(val icon: ImageVector, val label: Int, val onClick: () -> Unit)

/** Große Aktionsleiste mit Beschriftung für die ausgewählte Seite. */
@Composable
private fun ActionBar(actions: List<BarAction>) {
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            actions.forEach { a ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = a.onClick)
                        .padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(a.icon, contentDescription = null, modifier = Modifier.size(32.dp))
                    Text(
                        stringResource(a.label),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
