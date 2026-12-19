package com.noteflow.ui

import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.noteflow.data.NotebookRepository
import com.noteflow.editor.InkOp
import com.noteflow.editor.UndoStack
import com.noteflow.model.Notebook
import com.noteflow.model.Stroke
import com.noteflow.model.Tool
import kotlinx.coroutines.delay

private val PALETTE = listOf(
    Color.BLACK, Color.DKGRAY, Color.RED, Color.BLUE,
    Color.parseColor("#0B8043"), Color.parseColor("#8E24AA"), Color.parseColor("#F57C00")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(repository: NotebookRepository, id: String, onBack: () -> Unit) {
    val initial = remember(id) { repository.load(id) }
    if (initial == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Notebook not found")
                Spacer(Modifier.height(8.dp))
                Button(onClick = onBack) { Text("Back") }
            }
        }
        return
    }

    var notebook by remember { mutableStateOf(initial) }
    val undoStack = remember { UndoStack<InkOp>() }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }

    var penColor by remember { mutableStateOf(Color.BLACK) }
    var penWidth by remember { mutableStateOf(6f) }
    var eraserMode by remember { mutableStateOf(false) }

    var canvasRef by remember { mutableStateOf<InkCanvasView?>(null) }
    var redrawTick by remember { mutableStateOf(0) }

    fun syncStackFlags() {
        canUndo = undoStack.canUndo()
        canRedo = undoStack.canRedo()
    }

    fun persist(nb: Notebook) {
        repository.save(nb)
    }

    // Debounced autosave
    LaunchedEffect(notebook.updatedAt) {
        delay(1500)
        persist(notebook)
    }

    // Save on pause
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) persist(notebook)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun pushOp(op: InkOp, newStrokes: List<Stroke>) {
        undoStack.push(op)
        notebook = notebook.copy(strokes = newStrokes, updatedAt = System.currentTimeMillis())
        syncStackFlags()
    }

    fun doUndo() {
        val op = undoStack.undo() ?: return
        val current = notebook.strokes.toMutableList()
        when (op) {
            is InkOp.Add -> current.removeAll { it.id == op.stroke.id }
            is InkOp.Erase -> {
                op.removed.forEachIndexed { idx, s ->
                    val at = op.indices.getOrNull(idx) ?: current.size
                    current.add(at.coerceIn(0, current.size), s)
                }
            }
        }
        notebook = notebook.copy(strokes = current, updatedAt = System.currentTimeMillis())
        canvasRef?.setStrokes(current)
        syncStackFlags()
    }

    fun doRedo() {
        val op = undoStack.redo() ?: return
        val current = notebook.strokes.toMutableList()
        when (op) {
            is InkOp.Add -> current.add(op.stroke)
            is InkOp.Erase -> current.removeAll { s -> op.removed.any { it.id == s.id } }
        }
        notebook = notebook.copy(strokes = current, updatedAt = System.currentTimeMillis())
        canvasRef?.setStrokes(current)
        syncStackFlags()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(notebook.title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = {
                        persist(notebook)
                        onBack()
                    }) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    TextButton(onClick = { doUndo() }, enabled = canUndo) { Text("Undo") }
                    TextButton(onClick = { doRedo() }, enabled = canRedo) { Text("Redo") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { ctx ->
                    InkCanvasView(ctx).apply {
                        listener = object : InkCanvasView.Listener {
                            override fun onStrokeCommitted(stroke: Stroke) {
                                pushOp(InkOp.Add(stroke), notebook.strokes + stroke)
                            }
                            override fun onStrokeErased(erasedIds: List<String>) {
                                val removed = notebook.strokes.filter { it.id in erasedIds }
                                val indices = removed.map { notebook.strokes.indexOf(it) }
                                val remaining = notebook.strokes.filterNot { it.id in erasedIds }
                                pushOp(InkOp.Erase(removed, indices), remaining)
                            }
                        }
                        tool = Tool.Pen(penColor.toArgb(), penWidth)
                        setStrokes(notebook.strokes)
                        canvasRef = this
                    }
                },
                update = { view ->
                    canvasRef = view
                    view.tool = if (eraserMode) Tool.Eraser(14f) else Tool.Pen(penColor.toArgb(), penWidth)
                }
            )

            Toolbar(
                penColor = penColor,
                penWidth = penWidth,
                eraserMode = eraserMode,
                onColor = { penColor = it; eraserMode = false },
                onWidth = { penWidth = it },
                onEraser = { eraserMode = !eraserMode }
            )
        }
    }
}

@Composable
private fun Toolbar(
    penColor: androidx.compose.ui.graphics.Color,
    penWidth: Float,
    eraserMode: Boolean,
    onColor: (androidx.compose.ui.graphics.Color) -> Unit,
    onWidth: (Float) -> Unit,
    onEraser: () -> Unit
) {
    Surface(tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PALETTE) { c ->
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (c == penColor && !eraserMode) 3.dp else 1.dp,
                                color = MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                            .clickable { onColor(c) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = penWidth,
                    onValueChange = onWidth,
                    valueRange = 2f..24f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )
                Text("${penWidth.toInt()}px", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(8.dp))
                FilterChip(
                    selected = eraserMode,
                    onClick = onEraser,
                    label = { Text("Eraser") }
                )
            }
        }
    }
}
