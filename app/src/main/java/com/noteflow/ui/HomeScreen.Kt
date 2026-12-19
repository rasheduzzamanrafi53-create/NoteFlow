package com.noteflow.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.noteflow.data.NotebookRepository
import com.noteflow.model.Notebook
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(repository: NotebookRepository, onOpen: (String) -> Unit) {
    var notebooks by remember { mutableStateOf(repository.list()) }
    var showCreate by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Notebook?>(null) }

    fun refresh() { notebooks = repository.list() }

    Scaffold(
        topBar = { TopAppBar(title = { Text("NoteFlow") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) { Text("+") }
        }
    ) { padding ->
        if (notebooks.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No notebooks yet")
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { showCreate = true }) { Text("Create notebook") }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(notebooks, key = { it.id }) { nb ->
                    Card(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .combinedClickable(
                                onClick = { onOpen(nb.id) },
                                onLongClick = { pendingDelete = nb }
                            )
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(nb.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                            Text(
                                "${nb.strokes.size} strokes\n" +
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(nb.updatedAt)),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New notebook") },
            text = { OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }) },
            confirmButton = {
                TextButton(onClick = {
                    val nb = repository.create(title)
                    showCreate = false
                    onOpen(nb.id)
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
        )
    }

    pendingDelete?.let { nb ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete notebook?") },
            text = { Text("\"${nb.title}\" will be permanently removed.") },
            confirmButton = {
                TextButton(onClick = {
                    repository.delete(nb.id)
                    pendingDelete = null
                    refresh()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}
