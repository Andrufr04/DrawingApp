package com.example.drawingapp

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kotlin.math.*

// ==================== МОДЕЛІ ТА ТЕМИ ====================

enum class StudioTool(val icon: ImageVector, val label: String) {
    SELECT(Icons.Rounded.NearMe, "Вибір"),
    HAND(Icons.Rounded.PanTool, "Рука"),
    DRAW(Icons.Rounded.Brush, "Пензель"),
    ERASER(Icons.Rounded.AutoFixOff, "Гумка"),
    ARROW(Icons.Rounded.NorthEast, "Стрілка"),
    RECT(Icons.Rounded.CropSquare, "Прямокутник"),
    ELLIPSE(Icons.Rounded.RadioButtonUnchecked, "Еліпс"),
    NOTE(Icons.Rounded.StickyNote2, "Стікер"),
    TEXT(Icons.Rounded.Title, "Текст")
}

enum class SketchFill { NONE, SEMI, SOLID, HATCH }
enum class SketchDash { SOLID, DASHED, DOTTED }

enum class BrushSize(val label: String, val widthPx: Float, val fontSp: Float) {
    S("S", 4f, 18f),
    M("M", 9f, 26f),
    L("L", 16f, 36f),
    XL("XL", 26f, 48f)
}

enum class BoardTheme(
    val title: String,
    val bg: Color,
    val grid: Color,
    val isBlueprint: Boolean = false
) {
    OBSIDIAN("Dark", Color(0xFF111318), Color(0xFF232734)),
    BLUEPRINT("Blueprint", Color(0xFF0E243D), Color(0xFF1D426B), isBlueprint = true),
    PAPER("Paper", Color(0xFFF7F5F0), Color(0xFFE2DDD3))
}

data class SketchStyle(
    val color: Color = Color(0xFFF8FAFC),
    val opacity: Float = 1f,
    val fill: SketchFill = SketchFill.NONE,
    val dash: SketchDash = SketchDash.SOLID,
    val size: BrushSize = BrushSize.M
)

object StudioPalette {
    val DockBg = Color(0xFF1A1D26)
    val DockElevated = Color(0xFF252A36)
    val DockBorder = Color(0xFF303646)
    val Accent = Color(0xFFF59E0B) // Теплий студійний бурштин
    val SelectBlue = Color(0xFF38BDF8)
    val TextPrimary = Color(0xFFF3F4F6)
    val TextMuted = Color(0xFF9CA3AF)

    val colors = listOf(
        Color(0xFFF8FAFC), // Білий
        Color(0xFF18181B), // Чорний
        Color(0xFF94A3B8), // Сірий
        Color(0xFFF59E0B), // Бурштин
        Color(0xFFFB7185), // Корал
        Color(0xFFEF4444), // Червоний
        Color(0xFFC084FC), // Лаванда
        Color(0xFF818CF8), // Індиго
        Color(0xFF38BDF8), // Блакитний
        Color(0xFF2DD4BF), // Бірюза
        Color(0xFF4ADE80), // Неоново-зелений
        Color(0xFFFACC15)  // Жовтий
    )

    fun stickyBgFor(color: Color): Color = when (color) {
        Color(0xFFF8FAFC), Color(0xFF18181B) -> Color(0xFFFEF08A)
        Color(0xFF94A3B8) -> Color(0xFFE2E8F0)
        Color(0xFFF59E0B) -> Color(0xFFFDE68A)
        Color(0xFFFB7185) -> Color(0xFFFECDD3)
        Color(0xFFEF4444) -> Color(0xFFFCA5A5)
        Color(0xFFC084FC) -> Color(0xFFE9D5FF)
        Color(0xFF818CF8) -> Color(0xFFC7D2FE)
        Color(0xFF38BDF8) -> Color(0xFFBAE6FD)
        Color(0xFF2DD4BF) -> Color(0xFF99F6E4)
        Color(0xFF4ADE80) -> Color(0xFFBBF7D0)
        Color(0xFFFACC15) -> Color(0xFFFEF08A)
        else -> Color(0xFFFEF08A)
    }
}

sealed class SketchItem {
    abstract val id: String
    abstract val style: SketchStyle

    abstract fun bounds(): Rect
    abstract fun hitTest(point: Offset, tol: Float = 24f): Boolean
    abstract fun movedBy(delta: Offset): SketchItem
    abstract fun withStyle(newStyle: SketchStyle): SketchItem
    abstract fun duplicate(shift: Offset = Offset(34f, 34f)): SketchItem

    data class StrokePath(
        override val id: String = UUID.randomUUID().toString(),
        val points: List<Offset>,
        override val style: SketchStyle
    ) : SketchItem() {
        override fun bounds(): Rect {
            if (points.isEmpty()) return Rect.Zero
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (p in points) {
                minX = min(minX, p.x); minY = min(minY, p.y)
                maxX = max(maxX, p.x); maxY = max(maxY, p.y)
            }
            val pad = style.size.widthPx
            return Rect(minX - pad, minY - pad, maxX + pad, maxY + pad)
        }

        override fun hitTest(point: Offset, tol: Float): Boolean {
            val thr = max(tol, style.size.widthPx + 14f)
            if (points.size == 1) return hypot(point.x - points[0].x, point.y - points[0].y) <= thr
            for (i in 0 until points.lastIndex) {
                if (distToSegment(point, points[i], points[i + 1]) <= thr) return true
            }
            return false
        }

        override fun movedBy(delta: Offset) = copy(points = points.map { it + delta })
        override fun withStyle(newStyle: SketchStyle) = copy(style = newStyle)
        override fun duplicate(shift: Offset) = copy(id = UUID.randomUUID().toString(), points = points.map { it + shift })
    }

    data class Arrow(
        override val id: String = UUID.randomUUID().toString(),
        val start: Offset,
        val end: Offset,
        override val style: SketchStyle
    ) : SketchItem() {
        override fun bounds(): Rect {
            val p = style.size.widthPx + 18f
            return Rect(min(start.x, end.x) - p, min(start.y, end.y) - p, max(start.x, end.x) + p, max(start.y, end.y) + p)
        }

        override fun hitTest(point: Offset, tol: Float) =
            distToSegment(point, start, end) <= max(tol, style.size.widthPx + 16f)

        override fun movedBy(delta: Offset) = copy(start = start + delta, end = end + delta)
        override fun withStyle(newStyle: SketchStyle) = copy(style = newStyle)
        override fun duplicate(shift: Offset) = copy(id = UUID.randomUUID().toString(), start = start + shift, end = end + shift)
    }

    data class BoxShape(
        override val id: String = UUID.randomUUID().toString(),
        val start: Offset,
        val end: Offset,
        override val style: SketchStyle
    ) : SketchItem() {
        override fun bounds() = Rect(min(start.x, end.x), min(start.y, end.y), max(start.x, end.x), max(start.y, end.y))

        override fun hitTest(point: Offset, tol: Float): Boolean {
            val r = bounds()
            if (style.fill != SketchFill.NONE) return r.inflate(tol * 0.5f).contains(point)
            val outer = r.inflate(tol)
            val inner = r.deflate(tol)
            return outer.contains(point) && (inner.width <= 0f || inner.height <= 0f || !inner.contains(point))
        }

        override fun movedBy(delta: Offset) = copy(start = start + delta, end = end + delta)
        override fun withStyle(newStyle: SketchStyle) = copy(style = newStyle)
        override fun duplicate(shift: Offset) = copy(id = UUID.randomUUID().toString(), start = start + shift, end = end + shift)
    }

    data class OvalShape(
        override val id: String = UUID.randomUUID().toString(),
        val start: Offset,
        val end: Offset,
        override val style: SketchStyle
    ) : SketchItem() {
        override fun bounds() = Rect(min(start.x, end.x), min(start.y, end.y), max(start.x, end.x), max(start.y, end.y))

        override fun hitTest(point: Offset, tol: Float): Boolean {
            val r = bounds()
            if (r.width < 4f || r.height < 4f) return false
            val rx = r.width / 2f; val ry = r.height / 2f
            val dx = (point.x - r.center.x) / rx
            val dy = (point.y - r.center.y) / ry
            val d = dx * dx + dy * dy
            return if (style.fill != SketchFill.NONE) d <= 1.25f else abs(d - 1f) <= 0.35f + (tol / min(rx, ry))
        }

        override fun movedBy(delta: Offset) = copy(start = start + delta, end = end + delta)
        override fun withStyle(newStyle: SketchStyle) = copy(style = newStyle)
        override fun duplicate(shift: Offset) = copy(id = UUID.randomUUID().toString(), start = start + shift, end = end + shift)
    }

    data class Sticky(
        override val id: String = UUID.randomUUID().toString(),
        val topLeft: Offset,
        val sizePx: Float = 240f,
        val text: String,
        override val style: SketchStyle
    ) : SketchItem() {
        override fun bounds() = Rect(topLeft.x, topLeft.y, topLeft.x + sizePx, topLeft.y + sizePx)
        override fun hitTest(point: Offset, tol: Float) = bounds().inflate(10f).contains(point)
        override fun movedBy(delta: Offset) = copy(topLeft = topLeft + delta)
        override fun withStyle(newStyle: SketchStyle) = copy(style = newStyle)
        override fun duplicate(shift: Offset) = copy(id = UUID.randomUUID().toString(), topLeft = topLeft + shift)
    }

    data class LabelText(
        override val id: String = UUID.randomUUID().toString(),
        val position: Offset,
        val text: String,
        override val style: SketchStyle
    ) : SketchItem() {
        override fun bounds(): Rect {
            val lines = text.lines().ifEmpty { listOf(" ") }
            val maxChars = lines.maxOf { it.length }.coerceAtLeast(3)
            val w = (maxChars * style.size.fontSp * 0.72f).coerceAtLeast(80f)
            val h = lines.size * style.size.fontSp * 1.45f
            return Rect(position.x - 10f, position.y - 10f, position.x + w + 10f, position.y + h + 10f)
        }

        override fun hitTest(point: Offset, tol: Float) = bounds().inflate(tol).contains(point)
        override fun movedBy(delta: Offset) = copy(position = position + delta)
        override fun withStyle(newStyle: SketchStyle) = copy(style = newStyle)
        override fun duplicate(shift: Offset) = copy(id = UUID.randomUUID().toString(), position = position + shift)
    }
}

private fun distToSegment(p: Offset, a: Offset, b: Offset): Float {
    val dx = b.x - a.x; val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

// ==================== ACTIVITY ====================

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                StudioDrawingApp()
            }
        }
    }
}

private data class TextPrompt(
    val tool: StudioTool,
    val worldPos: Offset,
    val editId: String? = null,
    val initial: String = ""
)

// ==================== ГОЛОВНИЙ ЕКРАН ====================

@Composable
fun StudioDrawingApp() {
    val context = LocalContext.current

    var items by remember { mutableStateOf<List<SketchItem>>(emptyList()) }
    var undoStack by remember { mutableStateOf<List<List<SketchItem>>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<List<SketchItem>>>(emptyList()) }

    var tool by remember { mutableStateOf(StudioTool.DRAW) }
    var style by remember { mutableStateOf(SketchStyle()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var boardTheme by remember { mutableStateOf(BoardTheme.OBSIDIAN) }

    var pan by remember { mutableStateOf(Offset.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var inspectorOpen by remember { mutableStateOf(false) }
    var textPrompt by remember { mutableStateOf<TextPrompt?>(null) }

    fun snapshot() {
        undoStack = (undoStack + listOf(items)).takeLast(40)
        redoStack = emptyList()
    }

    fun applyStyle(newStyle: SketchStyle) {
        style = newStyle
        val id = selectedId
        if (id != null) {
            snapshot()
            items = items.map { if (it.id == id) it.withStyle(newStyle) else it }
        }
    }

    val selectedItem = remember(items, selectedId) { items.firstOrNull { it.id == selectedId } }
    val canEditText = selectedItem is SketchItem.Sticky || selectedItem is SketchItem.LabelText

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(boardTheme.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // 1. Полотно
        StudioCanvas(
            items = items,
            selectedId = selectedId,
            tool = tool,
            style = style,
            boardTheme = boardTheme,
            pan = pan,
            zoom = zoom,
            onPan = { pan = it },
            onSelect = { id ->
                selectedId = id
                items.firstOrNull { it.id == id }?.let { style = it.style }
            },
            onAdd = { item ->
                snapshot()
                items = items + item
                if (tool != StudioTool.DRAW) selectedId = item.id
            },
            onBeginMove = { snapshot() },
            onMoveSelected = { delta ->
                val id = selectedId ?: return@StudioCanvas
                items = items.map { if (it.id == id) it.movedBy(delta) else it }
            },
            onErase = { id ->
                snapshot()
                items = items.filterNot { it.id == id }
                if (selectedId == id) selectedId = null
            },
            onRequestText = { t, pos -> textPrompt = TextPrompt(t, pos) }
        )

        // 2. Верхня студійна панель команд
        TopStudioBar(
            boardTheme = boardTheme,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            hasSelection = selectedId != null,
            canEditText = canEditText,
            onUndo = {
                if (undoStack.isNotEmpty()) {
                    redoStack = redoStack + listOf(items)
                    items = undoStack.last()
                    undoStack = undoStack.dropLast(1)
                    selectedId = null
                }
            },
            onRedo = {
                if (redoStack.isNotEmpty()) {
                    undoStack = undoStack + listOf(items)
                    items = redoStack.last()
                    redoStack = redoStack.dropLast(1)
                    selectedId = null
                }
            },
            onDelete = {
                val id = selectedId ?: return@TopStudioBar
                snapshot()
                items = items.filterNot { it.id == id }
                selectedId = null
            },
            onDuplicate = {
                val target = selectedItem ?: return@TopStudioBar
                snapshot()
                val copy = target.duplicate()
                items = items + copy
                selectedId = copy.id
            },
            onEditText = {
                when (val s = selectedItem) {
                    is SketchItem.Sticky -> textPrompt = TextPrompt(StudioTool.NOTE, s.topLeft, s.id, s.text)
                    is SketchItem.LabelText -> textPrompt = TextPrompt(StudioTool.TEXT, s.position, s.id, s.text)
                    else -> Unit
                }
            },
            onClear = {
                if (items.isNotEmpty()) {
                    snapshot()
                    items = emptyList()
                    selectedId = null
                }
            },
            onCycleTheme = {
                val next = BoardTheme.entries[(boardTheme.ordinal + 1) % BoardTheme.entries.size]
                boardTheme = next
                // Автоматично підбираємо контрастний колір пера при зміні теми
                if (next == BoardTheme.PAPER && style.color == Color(0xFFF8FAFC)) {
                    style = style.copy(color = Color(0xFF18181B))
                } else if (next != BoardTheme.PAPER && style.color == Color(0xFF18181B)) {
                    style = style.copy(color = Color(0xFFF8FAFC))
                }
            },
            onExportPng = {
                val ok = StudioPngExporter.save(context, items, boardTheme)
                Toast.makeText(
                    context,
                    if (ok) "Збережено в галерею (Pictures/DrawingApp)" else "Полотно порожнє",
                    Toast.LENGTH_SHORT
                ).show()
            },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // 3. Зум-пігулка справа під верхньою панеллю
        ZoomControlPill(
            zoom = zoom,
            onIn = { zoom = (zoom + 0.2f).coerceAtMost(3f) },
            onOut = { zoom = (zoom - 0.2f).coerceAtLeast(0.4f) },
            onReset = { zoom = 1f; pan = Offset.Zero },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 64.dp, end = 12.dp)
        )

        // 4. Ліва вертикальна рейка інструментів (Procreate / Figma стиль)
        LeftToolRail(
            currentTool = tool,
            onSelect = { t ->
                tool = t
                if (t != StudioTool.SELECT) selectedId = null
            },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 10.dp)
        )

        // 5. Нижня панель пензля + висувний інспектор стилів
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = inspectorOpen,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                StyleInspectorCard(
                    style = style,
                    onStyleChange = ::applyStyle
                )
            }

            BottomQuickBrushBar(
                style = style,
                inspectorOpen = inspectorOpen,
                onPickColor = { c -> applyStyle(style.copy(color = c)) },
                onPickSize = { s -> applyStyle(style.copy(size = s)) },
                onToggleInspector = { inspectorOpen = !inspectorOpen }
            )
        }
    }

    textPrompt?.let { req ->
        StudioTextDialog(
            title = if (req.tool == StudioTool.NOTE) "Текст стікера" else "Текст на полотні",
            initial = req.initial,
            onDismiss = { textPrompt = null },
            onConfirm = { txt ->
                if (txt.isNotBlank()) {
                    snapshot()
                    if (req.editId != null) {
                        items = items.map { el ->
                            when {
                                el.id == req.editId && el is SketchItem.Sticky -> el.copy(text = txt)
                                el.id == req.editId && el is SketchItem.LabelText -> el.copy(text = txt)
                                else -> el
                            }
                        }
                    } else {
                        val created = if (req.tool == StudioTool.NOTE) {
                            SketchItem.Sticky(
                                topLeft = Offset(req.worldPos.x - 120f, req.worldPos.y - 120f),
                                text = txt,
                                style = style
                            )
                        } else {
                            SketchItem.LabelText(position = req.worldPos, text = txt, style = style)
                        }
                        items = items + created
                        selectedId = created.id
                        tool = StudioTool.SELECT
                    }
                }
                textPrompt = null
            }
        )
    }
}

// ==================== ПОЛОТНО ТА РЕНДЕРИНГ ====================

@Composable
private fun StudioCanvas(
    items: List<SketchItem>,
    selectedId: String?,
    tool: StudioTool,
    style: SketchStyle,
    boardTheme: BoardTheme,
    pan: Offset,
    zoom: Float,
    onPan: (Offset) -> Unit,
    onSelect: (String?) -> Unit,
    onAdd: (SketchItem) -> Unit,
    onBeginMove: () -> Unit,
    onMoveSelected: (Offset) -> Unit,
    onErase: (String) -> Unit,
    onRequestText: (StudioTool, Offset) -> Unit
) {
    var active by remember { mutableStateOf<SketchItem?>(null) }
    var eraserPos by remember { mutableStateOf<Offset?>(null) }

    val rItems by rememberUpdatedState(items)
    val rSelected by rememberUpdatedState(selectedId)
    val rTool by rememberUpdatedState(tool)
    val rStyle by rememberUpdatedState(style)
    val rPan by rememberUpdatedState(pan)
    val rZoom by rememberUpdatedState(zoom)

    fun toWorld(screen: Offset) = (screen - rPan) / rZoom

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startScreen = down.position
                    val startWorld = toWorld(startScreen)
                    var moved = false
                    var dragStarted = false
                    var lastWorld = startWorld

                    when (rTool) {
                        StudioTool.DRAW -> active = SketchItem.StrokePath(points = listOf(startWorld), style = rStyle)
                        StudioTool.ARROW -> active = SketchItem.Arrow(start = startWorld, end = startWorld, style = rStyle)
                        StudioTool.RECT -> active = SketchItem.BoxShape(start = startWorld, end = startWorld, style = rStyle)
                        StudioTool.ELLIPSE -> active = SketchItem.OvalShape(start = startWorld, end = startWorld, style = rStyle)
                        StudioTool.SELECT -> {
                            val hit = rItems.lastOrNull { it.hitTest(startWorld, 24f / rZoom) }
                            onSelect(hit?.id)
                        }
                        StudioTool.ERASER -> {
                            eraserPos = startWorld
                            rItems.lastOrNull { it.hitTest(startWorld, 24f / rZoom) }?.let { onErase(it.id) }
                        }
                        else -> Unit
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val ch = event.changes.firstOrNull() ?: break
                        if (!ch.pressed) { ch.consume(); break }

                        val deltaScreen = ch.positionChange()
                        if (deltaScreen != Offset.Zero) {
                            val currWorld = toWorld(ch.position)
                            if (hypot(ch.position.x - startScreen.x, ch.position.y - startScreen.y) > 6f) moved = true

                            when (rTool) {
                                StudioTool.HAND -> onPan(rPan + deltaScreen)
                                StudioTool.SELECT -> if (rSelected != null && moved) {
                                    if (!dragStarted) { onBeginMove(); dragStarted = true }
                                    onMoveSelected(currWorld - lastWorld)
                                }
                                StudioTool.DRAW -> {
                                    val s = active as? SketchItem.StrokePath
                                    if (s != null && hypot(currWorld.x - s.points.last().x, currWorld.y - s.points.last().y) > 2.5f) {
                                        active = s.copy(points = s.points + currWorld)
                                    }
                                }
                                StudioTool.ARROW -> (active as? SketchItem.Arrow)?.let { active = it.copy(end = currWorld) }
                                StudioTool.RECT -> (active as? SketchItem.BoxShape)?.let { active = it.copy(end = currWorld) }
                                StudioTool.ELLIPSE -> (active as? SketchItem.OvalShape)?.let { active = it.copy(end = currWorld) }
                                StudioTool.ERASER -> {
                                    eraserPos = currWorld
                                    rItems.lastOrNull { it.hitTest(currWorld, 26f / rZoom) }?.let { onErase(it.id) }
                                }
                                else -> Unit
                            }
                            lastWorld = currWorld
                            ch.consume()
                        }
                    }

                    eraserPos = null
                    when (rTool) {
                        StudioTool.DRAW -> { active?.let(onAdd); active = null }
                        StudioTool.ARROW, StudioTool.RECT, StudioTool.ELLIPSE -> {
                            if (moved) active?.let(onAdd)
                            active = null
                        }
                        StudioTool.TEXT, StudioTool.NOTE -> if (!moved) onRequestText(rTool, startWorld)
                        else -> Unit
                    }
                }
            }
    ) {
        drawBoardGrid(boardTheme, pan, zoom)

        withTransform({
            translate(pan.x, pan.y)
            scale(zoom, zoom, pivot = Offset.Zero)
        }) {
            items.forEach { drawSketchItem(it) }
            active?.let { drawSketchItem(it) }

            items.firstOrNull { it.id == selectedId }?.let { sel ->
                drawSelectionFrame(sel.bounds(), zoom)
            }

            eraserPos?.let { p ->
                drawCircle(Color(0x33FB7185), radius = 22f / zoom, center = p)
                drawCircle(Color(0xFFFB7185), radius = 22f / zoom, center = p, style = Stroke(2f / zoom))
            }
        }
    }
}

private fun DrawScope.drawBoardGrid(theme: BoardTheme, pan: Offset, zoom: Float) {
    val step = 52f * zoom
    if (step < 14f) return
    val sx = pan.x % step
    val sy = pan.y % step

    if (theme.isBlueprint) {
        var x = sx
        while (x < size.width) {
            drawLine(theme.grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            x += step
        }
        var y = sy
        while (y < size.height) {
            drawLine(theme.grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            y += step
        }
    } else {
        var x = sx
        while (x < size.width) {
            var y = sy
            while (y < size.height) {
                drawCircle(theme.grid, radius = 1.8f, center = Offset(x, y))
                y += step
            }
            x += step
        }
    }
}

private fun DrawScope.drawSelectionFrame(rect: Rect, zoom: Float) {
    val r = rect.inflate(8f / zoom)
    val sw = 2f / zoom
    val hs = 9f / zoom
    drawRect(StudioPalette.SelectBlue, r.topLeft, r.size, style = Stroke(sw))
    listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight).forEach { c ->
        drawRect(StudioPalette.DockBg, Offset(c.x - hs / 2f, c.y - hs / 2f), Size(hs, hs))
        drawRect(StudioPalette.SelectBlue, Offset(c.x - hs / 2f, c.y - hs / 2f), Size(hs, hs), style = Stroke(sw))
    }
}

private fun DrawScope.drawSketchItem(item: SketchItem) {
    val st = item.style
    val col = st.color.copy(alpha = st.opacity)
    val sw = st.size.widthPx
    val effect = when (st.dash) {
        SketchDash.SOLID -> null
        SketchDash.DASHED -> PathEffect.dashPathEffect(floatArrayOf(sw * 2.5f, sw * 1.9f))
        SketchDash.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(1f, sw * 2.1f))
    }
    val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect)

    when (item) {
        is SketchItem.StrokePath -> {
            if (item.points.isEmpty()) return
            if (item.points.size == 1) {
                drawCircle(col, sw / 2f, item.points[0])
            } else {
                val p = Path().apply {
                    moveTo(item.points[0].x, item.points[0].y)
                    for (i in 1 until item.points.size) {
                        val a = item.points[i - 1]; val b = item.points[i]
                        quadraticTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
                    }
                    lineTo(item.points.last().x, item.points.last().y)
                }
                drawPath(p, col, style = stroke)
            }
        }
        is SketchItem.Arrow -> {
            drawLine(col, item.start, item.end, sw, StrokeCap.Round, pathEffect = effect)
            val ang = atan2(item.end.y - item.start.y, item.end.x - item.start.x)
            val hl = (sw * 3.3f).coerceAtLeast(22f)
            val sp = Math.toRadians(28.0)
            drawLine(col, item.end, Offset(item.end.x - hl * cos(ang - sp).toFloat(), item.end.y - hl * sin(ang - sp).toFloat()), sw, StrokeCap.Round)
            drawLine(col, item.end, Offset(item.end.x - hl * cos(ang + sp).toFloat(), item.end.y - hl * sin(ang + sp).toFloat()), sw, StrokeCap.Round)
        }
        is SketchItem.BoxShape -> {
            val r = item.bounds()
            val path = Path().apply { addRect(r) }
            drawFill(path, r, st)
            drawRect(col, r.topLeft, r.size, style = stroke)
        }
        is SketchItem.OvalShape -> {
            val r = item.bounds()
            val path = Path().apply { addOval(r) }
            drawFill(path, r, st)
            drawOval(col, r.topLeft, r.size, style = stroke)
        }
        is SketchItem.Sticky -> {
            val r = item.bounds()
            val bg = StudioPalette.stickyBgFor(st.color).copy(alpha = st.opacity)
            drawRoundRect(Color.Black.copy(alpha = 0.25f * st.opacity), Offset(r.left + 5f, r.top + 9f), r.size, CornerRadius(12f, 12f))
            drawRoundRect(bg, r.topLeft, r.size, CornerRadius(12f, 12f))
            drawIntoCanvas { c ->
                val tp = TextPaint().apply {
                    color = android.graphics.Color.parseColor("#18181B")
                    textSize = st.size.fontSp * 1.1f
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                    isAntiAlias = true
                }
                val pad = 22
                val layout = StaticLayout.Builder.obtain(item.text, 0, item.text.length, tp, (r.width.toInt() - pad * 2).coerceAtLeast(40))
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
                c.nativeCanvas.save()
                c.nativeCanvas.translate(r.left + pad, r.top + ((r.height - layout.height) / 2f).coerceAtLeast(pad.toFloat()))
                layout.draw(c.nativeCanvas)
                c.nativeCanvas.restore()
            }
        }
        is SketchItem.LabelText -> {
            drawIntoCanvas { c ->
                val p = android.graphics.Paint().apply {
                    color = col.toArgb()
                    textSize = st.size.fontSp * 1.35f
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                    isAntiAlias = true
                }
                var y = item.position.y + p.textSize
                item.text.lines().forEach { line ->
                    c.nativeCanvas.drawText(line, item.position.x, y, p)
                    y += p.textSize * 1.3f
                }
            }
        }
    }
}

private fun DrawScope.drawFill(path: Path, b: Rect, st: SketchStyle) {
    when (st.fill) {
        SketchFill.NONE -> Unit
        SketchFill.SEMI -> drawPath(path, st.color.copy(alpha = 0.22f * st.opacity))
        SketchFill.SOLID -> drawPath(path, st.color.copy(alpha = st.opacity))
        SketchFill.HATCH -> clipPath(path) {
            val hc = st.color.copy(alpha = 0.4f * st.opacity)
            var d = -b.height
            while (d < b.width + b.height) {
                drawLine(hc, Offset(b.left + d, b.bottom), Offset(b.left + d + b.height, b.top), strokeWidth = 3f)
                d += 18f
            }
        }
    }
}

// ==================== ПАНЕЛІ ІНТЕРФЕЙСУ ====================

@Composable
private fun TopStudioBar(
    boardTheme: BoardTheme,
    canUndo: Boolean,
    canRedo: Boolean,
    hasSelection: Boolean,
    canEditText: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onEditText: () -> Unit,
    onClear: () -> Unit,
    onCycleTheme: () -> Unit,
    onExportPng: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Ліва капсула: дії
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = StudioPalette.DockBg,
            border = BorderStroke(1.dp, StudioPalette.DockBorder),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TopIconBtn(Icons.AutoMirrored.Rounded.Undo, canUndo, onUndo)
                TopIconBtn(Icons.AutoMirrored.Rounded.Redo, canRedo, onRedo)
                if (hasSelection) {
                    TopIconBtn(Icons.Rounded.ContentCopy, true, onDuplicate)
                    if (canEditText) TopIconBtn(Icons.Rounded.EditNote, true, onEditText)
                    TopIconBtn(Icons.Rounded.DeleteOutline, true, onDelete, tint = Color(0xFFFB7185))
                }
                TopIconBtn(Icons.Rounded.LayersClear, true, onClear)
            }
        }

        // Права капсула: перемикач фону + зберегти PNG
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onCycleTheme,
                shape = RoundedCornerShape(14.dp),
                color = StudioPalette.DockBg,
                border = BorderStroke(1.dp, StudioPalette.DockBorder),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val icon = when (boardTheme) {
                        BoardTheme.OBSIDIAN -> Icons.Rounded.DarkMode
                        BoardTheme.BLUEPRINT -> Icons.Rounded.GridOn
                        BoardTheme.PAPER -> Icons.Rounded.LightMode
                    }
                    Icon(icon, contentDescription = "Фон", tint = StudioPalette.Accent, modifier = Modifier.size(16.dp))
                    Text(boardTheme.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = StudioPalette.TextPrimary)
                }
            }

            Surface(
                onClick = onExportPng,
                shape = RoundedCornerShape(14.dp),
                color = StudioPalette.Accent,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = "PNG", tint = Color(0xFF111318), modifier = Modifier.size(16.dp))
                    Text("PNG", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF111318))
                }
            }
        }
    }
}

@Composable
private fun TopIconBtn(
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    tint: Color = StudioPalette.TextPrimary
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .alpha(if (enabled) 1f else 0.3f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun LeftToolRail(
    currentTool: StudioTool,
    onSelect: (StudioTool) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = StudioPalette.DockBg,
        border = BorderStroke(1.dp, StudioPalette.DockBorder),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StudioTool.entries.forEach { t ->
                val active = currentTool == t
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (active) StudioPalette.Accent else Color.Transparent)
                        .clickable { onSelect(t) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = t.icon,
                        contentDescription = t.label,
                        tint = if (active) Color(0xFF111318) else StudioPalette.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomQuickBrushBar(
    style: SketchStyle,
    inspectorOpen: Boolean,
    onPickColor: (Color) -> Unit,
    onPickSize: (BrushSize) -> Unit,
    onToggleInspector: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = StudioPalette.DockBg,
        border = BorderStroke(1.dp, StudioPalette.DockBorder),
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Кнопка відкриття повного інспектора (прозорість / заливка / пунктир)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (inspectorOpen) StudioPalette.Accent else StudioPalette.DockElevated)
                    .clickable { onToggleInspector() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (inspectorOpen) Icons.Rounded.Close else Icons.Rounded.Tune,
                    contentDescription = "Стилі",
                    tint = if (inspectorOpen) Color(0xFF111318) else StudioPalette.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Швидкі розміри S / M / L / XL
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioPalette.DockElevated)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                BrushSize.entries.forEach { sz ->
                    val sel = style.size == sz
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) StudioPalette.Accent else Color.Transparent)
                            .clickable { onPickSize(sz) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = sz.label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (sel) Color(0xFF111318) else StudioPalette.TextMuted
                        )
                    }
                }
            }

            // Швидкі кольори
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioPalette.colors.forEach { c ->
                    val sel = style.color == c
                    Box(
                        modifier = Modifier
                            .size(if (sel) 26.dp else 22.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (sel) 2.5.dp else 1.dp,
                                color = if (sel) StudioPalette.Accent else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape
                            )
                            .clickable { onPickColor(c) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleInspectorCard(
    style: SketchStyle,
    onStyleChange: (SketchStyle) -> Unit
) {
    Surface(
        modifier = Modifier.widthIn(max = 310.dp),
        shape = RoundedCornerShape(18.dp),
        color = StudioPalette.DockBg,
        border = BorderStroke(1.dp, StudioPalette.DockBorder),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Прозорість", color = StudioPalette.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("${(style.opacity * 100).roundToInt()}%", color = StudioPalette.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = style.opacity,
                onValueChange = { onStyleChange(style.copy(opacity = it)) },
                valueRange = 0.15f..1f,
                modifier = Modifier.height(24.dp),
                colors = SliderDefaults.colors(
                    thumbColor = StudioPalette.Accent,
                    activeTrackColor = StudioPalette.Accent,
                    inactiveTrackColor = StudioPalette.DockElevated
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Заливка
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        SketchFill.NONE to "Контур",
                        SketchFill.SEMI to "Напів",
                        SketchFill.SOLID to "Повна",
                        SketchFill.HATCH to "Штрих"
                    ).forEach { (f, lbl) ->
                        val sel = style.fill == f
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) StudioPalette.Accent else StudioPalette.DockElevated)
                                .clickable { onStyleChange(style.copy(fill = f)) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = lbl,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) Color(0xFF111318) else StudioPalette.TextPrimary
                            )
                        }
                    }
                }
            }

            // Тип лінії
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    SketchDash.SOLID to "Суцільна",
                    SketchDash.DASHED to "Пунктир",
                    SketchDash.DOTTED to "Крапки"
                ).forEach { (d, lbl) ->
                    val sel = style.dash == d
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) StudioPalette.Accent else StudioPalette.DockElevated)
                            .clickable { onStyleChange(style.copy(dash = d)) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lbl,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) Color(0xFF111318) else StudioPalette.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomControlPill(
    zoom: Float,
    onIn: () -> Unit,
    onOut: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = StudioPalette.DockBg,
        border = BorderStroke(1.dp, StudioPalette.DockBorder),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).clickable(onClick = onOut), Alignment.Center) {
                Icon(Icons.Rounded.Remove, contentDescription = "-", tint = StudioPalette.TextPrimary, modifier = Modifier.size(15.dp))
            }
            Text(
                text = "${(zoom * 100).roundToInt()}%",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = StudioPalette.TextPrimary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onReset)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).clickable(onClick = onIn), Alignment.Center) {
                Icon(Icons.Rounded.Add, contentDescription = "+", tint = StudioPalette.TextPrimary, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun StudioTextDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPalette.DockBg,
        shape = RoundedCornerShape(20.dp),
        title = { Text(title, color = StudioPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                placeholder = { Text("Введіть текст...") },
                minLines = 2,
                maxLines = 5,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = StudioPalette.Accent, contentColor = Color(0xFF111318)),
                shape = RoundedCornerShape(10.dp)
            ) { Text("Готово", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Скасувати", color = StudioPalette.TextMuted) }
        }
    )
}

// ==================== ЕКСПОРТ У PNG ====================

private object StudioPngExporter {
    fun save(context: Context, items: List<SketchItem>, boardTheme: BoardTheme): Boolean {
        if (items.isEmpty()) return false
        return try {
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            items.forEach {
                val b = it.bounds()
                minX = min(minX, b.left); minY = min(minY, b.top)
                maxX = max(maxX, b.right); maxY = max(maxY, b.bottom)
            }
            val pad = 90f
            val w = ((maxX - minX) + pad * 2).toInt().coerceIn(700, 3000)
            val h = ((maxY - minY) + pad * 2).toInt().coerceIn(700, 3000)

            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(boardTheme.bg.toArgb())
            canvas.translate(-minX + pad, -minY + pad)

            items.forEach { drawToBitmap(canvas, it) }

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "DrawingApp_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/DrawingApp")
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            context.contentResolver.openOutputStream(uri)?.use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun drawToBitmap(c: android.graphics.Canvas, item: SketchItem) {
        val st = item.style
        val col = st.color.copy(alpha = st.opacity).toArgb()
        val sw = st.size.widthPx

        val sp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = col
            strokeWidth = sw
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
            pathEffect = when (st.dash) {
                SketchDash.SOLID -> null
                SketchDash.DASHED -> android.graphics.DashPathEffect(floatArrayOf(sw * 2.5f, sw * 1.9f), 0f)
                SketchDash.DOTTED -> android.graphics.DashPathEffect(floatArrayOf(1f, sw * 2.1f), 0f)
            }
        }
        val fp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
            color = when (st.fill) {
                SketchFill.SEMI -> st.color.copy(alpha = 0.22f * st.opacity).toArgb()
                SketchFill.SOLID -> col
                else -> android.graphics.Color.TRANSPARENT
            }
        }

        fun drawHatch(clipPath: android.graphics.Path, b: Rect) {
            c.save()
            c.clipPath(clipPath)
            val hp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = st.color.copy(alpha = 0.4f * st.opacity).toArgb()
                strokeWidth = 3f
            }
            var d = -b.height
            while (d < b.width + b.height) {
                c.drawLine(b.left + d, b.bottom, b.left + d + b.height, b.top, hp)
                d += 18f
            }
            c.restore()
        }

        when (item) {
            is SketchItem.StrokePath -> {
                if (item.points.size == 1) {
                    c.drawCircle(item.points[0].x, item.points[0].y, sw / 2f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = col })
                } else if (item.points.size > 1) {
                    val path = android.graphics.Path().apply {
                        moveTo(item.points[0].x, item.points[0].y)
                        for (i in 1 until item.points.size) {
                            val a = item.points[i - 1]; val b = item.points[i]
                            quadTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
                        }
                        lineTo(item.points.last().x, item.points.last().y)
                    }
                    c.drawPath(path, sp)
                }
            }
            is SketchItem.Arrow -> {
                c.drawLine(item.start.x, item.start.y, item.end.x, item.end.y, sp)
                val ang = atan2(item.end.y - item.start.y, item.end.x - item.start.x)
                val hl = (sw * 3.3f).coerceAtLeast(22f)
                val spread = Math.toRadians(28.0)
                val hp = android.graphics.Paint(sp).apply { pathEffect = null }
                c.drawLine(item.end.x, item.end.y, item.end.x - hl * cos(ang - spread).toFloat(), item.end.y - hl * sin(ang - spread).toFloat(), hp)
                c.drawLine(item.end.x, item.end.y, item.end.x - hl * cos(ang + spread).toFloat(), item.end.y - hl * sin(ang + spread).toFloat(), hp)
            }
            is SketchItem.BoxShape -> {
                val r = item.bounds()
                val rf = android.graphics.RectF(r.left, r.top, r.right, r.bottom)
                if (st.fill == SketchFill.HATCH) drawHatch(android.graphics.Path().apply { addRect(rf, android.graphics.Path.Direction.CW) }, r)
                else if (st.fill != SketchFill.NONE) c.drawRect(rf, fp)
                c.drawRect(rf, sp)
            }
            is SketchItem.OvalShape -> {
                val r = item.bounds()
                val rf = android.graphics.RectF(r.left, r.top, r.right, r.bottom)
                if (st.fill == SketchFill.HATCH) drawHatch(android.graphics.Path().apply { addOval(rf, android.graphics.Path.Direction.CW) }, r)
                else if (st.fill != SketchFill.NONE) c.drawOval(rf, fp)
                c.drawOval(rf, sp)
            }
            is SketchItem.Sticky -> {
                val r = item.bounds()
                val bgp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = StudioPalette.stickyBgFor(st.color).copy(alpha = st.opacity).toArgb()
                }
                c.drawRoundRect(android.graphics.RectF(r.left, r.top, r.right, r.bottom), 12f, 12f, bgp)
                val tp = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.parseColor("#18181B")
                    textSize = st.size.fontSp * 1.1f
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                }
                val pad = 22
                val layout = StaticLayout.Builder.obtain(item.text, 0, item.text.length, tp, (r.width.toInt() - pad * 2).coerceAtLeast(40))
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
                c.save()
                c.translate(r.left + pad, r.top + ((r.height - layout.height) / 2f).coerceAtLeast(pad.toFloat()))
                layout.draw(c)
                c.restore()
            }
            is SketchItem.LabelText -> {
                val tp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = col
                    textSize = st.size.fontSp * 1.35f
                    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                }
                var y = item.position.y + tp.textSize
                item.text.lines().forEach { line ->
                    c.drawText(line, item.position.x, y, tp)
                    y += tp.textSize * 1.3f
                }
            }
        }
    }
}