package com.smitnk.sketcher.ui.editor

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.PanToolAlt
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.smitnk.sketcher.image.BrushType
import com.smitnk.sketcher.model.Layer
import com.smitnk.sketcher.ui.Tool
import com.smitnk.sketcher.ui.canvas.BrushSizeMath
import com.smitnk.sketcher.ui.icons.NibIcons
import com.smitnk.sketcher.ui.theme.SketcherTokens
import kotlin.math.roundToInt

/** Curated ink palette in the "Artist's Sketchbook" family (ink, graphite, paper, vermilion, ochre + muted pigments). */
private val INK_PALETTE: List<Int> = listOf(
    0xFF1B1A17, 0xFF5B574E, 0xFF8A8478, 0xFFFFFDF8, 0xFFC23B22, 0xFF8A6A12,
    0xFF6D4C41, 0xFF2F3E6B, 0xFF3E6A8F, 0xFF2F6B63, 0xFF4F7A3A, 0xFF7A3B5E,
).map { it.toInt() }

private const val MAX_RECENT = 6
private const val UI_PREFS = "sketcher_ui"
private const val KEY_RIGHT_HAND = "right_hand_rail"

/** Reads the persisted "Right hand" rail side (app SharedPreferences). */
fun loadRightHand(context: Context): Boolean =
    context.applicationContext.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_RIGHT_HAND, false)

fun saveRightHand(context: Context, value: Boolean) {
    context.applicationContext.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_RIGHT_HAND, value).apply()
}

private class DockTool(val label: String, val icon: ImageVector, val brush: BrushType?)

private val DOCK_TOOLS: List<DockTool> = listOf(
    DockTool("Pen", NibIcons.FountainNib, BrushType.PEN),
    DockTool("Pencil", NibIcons.Pencil2B, BrushType.PENCIL),
    DockTool("Marker", NibIcons.ChiselMarker, BrushType.MARKER),
    DockTool("Soft", NibIcons.SoftStump, BrushType.SOFT),
    DockTool("Hatch", Icons.Default.Texture, BrushType.HATCH),
    DockTool("Eraser", NibIcons.RubberEraser, null),
)

private val RAIL_WIDTH = 48.dp
private val LIFT = 6.dp
private val FRINGE = 8.dp // transparent room inside the scroll area for the lift and shadows

/**
 * Vertical pill tool rail docked to the left edge (or the right when [rightHand]).
 * Active tool lifts toward the canvas; compact size / opacity scrubbers sit under the tools.
 * The colour panel opens as a flyout beside the rail. Place it aligned CenterStart / CenterEnd; the rail scrolls
 * when the screen is short, and consumes only its own touches.
 */
@Composable
fun ToolDock(
    tool: Tool,
    onToolChange: (Tool) -> Unit,
    brushType: BrushType,
    onSelectBrush: (BrushType) -> Unit,
    brushColor: Int,
    onColorSelected: (Int) -> Unit,
    brushSize: Float,
    onBrushSizeChange: (Float) -> Unit,
    eraserSize: Float,
    onEraserSizeChange: (Float) -> Unit,
    onSizeDragging: (Boolean) -> Unit,
    brushAlpha: Float,
    onBrushAlphaChange: (Float) -> Unit,
    onAddShadingLayer: () -> Unit,
    rightHand: Boolean,
    onRightHandChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var colorOpen by rememberSaveable { mutableStateOf(false) }
    val recent: SnapshotStateList<Int> = remember { mutableStateListOf() }
    val erasing = tool == Tool.ERASER

    fun pushRecent(argb: Int) {
        recent.remove(argb)
        recent.add(0, argb)
        while (recent.size > MAX_RECENT) recent.removeAt(recent.size - 1)
    }

    val rail: @Composable () -> Unit = {
        Rail(
            erasing = erasing,
            brushType = brushType,
            brushColor = brushColor,
            colorOpen = colorOpen,
            onColorToggle = { colorOpen = !colorOpen },
            onPick = { t ->
                if (t.brush == null) {
                    onToolChange(Tool.ERASER)
                } else {
                    onToolChange(Tool.BRUSH)
                    onSelectBrush(t.brush)
                }
            },
            size = if (erasing) eraserSize else brushSize,
            onSizeChange = if (erasing) onEraserSizeChange else onBrushSizeChange,
            onSizeDragging = onSizeDragging,
            alpha = brushAlpha,
            onAlphaChange = onBrushAlphaChange,
            onAddShadingLayer = onAddShadingLayer,
            rightHand = rightHand,
            onRightHandChange = onRightHandChange,
        )
    }
    val flyout: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = colorOpen,
            enter = expandHorizontally(tween(SketcherTokens.MotionMedium)) + fadeIn(tween(SketcherTokens.MotionMedium)),
            exit = shrinkHorizontally(tween(170)) + fadeOut(tween(120)),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = SketcherTokens.colors.floatingSurface,
                contentColor = SketcherTokens.colors.onFloatingSurface,
                shadowElevation = SketcherTokens.elevationFloating,
                modifier = Modifier.padding(vertical = FRINGE).width(288.dp),
            ) {
                Box(Modifier.verticalScroll(rememberScrollState()).padding(SketcherTokens.space8)) {
                    ColorPanel(
                        brushColor = brushColor,
                        recent = recent,
                        onColorSelected = onColorSelected,
                        onCommit = { pushRecent(it) },
                    )
                }
            }
        }
    }

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (rightHand) { flyout(); rail() } else { rail(); flyout() }
    }
}

@Composable
private fun Rail(
    erasing: Boolean,
    brushType: BrushType,
    brushColor: Int,
    colorOpen: Boolean,
    onColorToggle: () -> Unit,
    onPick: (DockTool) -> Unit,
    size: Float,
    onSizeChange: (Float) -> Unit,
    onSizeDragging: (Boolean) -> Unit,
    alpha: Float,
    onAlphaChange: (Float) -> Unit,
    onAddShadingLayer: () -> Unit,
    rightHand: Boolean,
    onRightHandChange: (Boolean) -> Unit,
) {
    val colors = SketcherTokens.colors
    val pill = RoundedCornerShape(24.dp)
    val towardCanvas = if (rightHand) -1 else 1
    // The scroll viewport is wider than the pill so lifted tools and shadows are not clipped.
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FRINGE + 2.dp, vertical = FRINGE),
    ) {
        Column(
            Modifier
                .width(RAIL_WIDTH)
                .shadow(SketcherTokens.elevationFloating, pill)
                .background(colors.floatingSurface, pill)
                .padding(vertical = SketcherTokens.space4),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DOCK_TOOLS.forEach { t ->
                val selected = if (t.brush == null) erasing else (!erasing && brushType == t.brush)
                RailTool(t.label, t.icon, selected, towardCanvas) { if (!selected) onPick(t) }
            }
            RailDivider()
            // Compact scrubbers for the active tool: size always, opacity for drawing tools.
            VerticalScrubber(
                label = "Size",
                value = BrushSizeMath.toSlider(size),
                onValueChange = { onSizeChange(BrushSizeMath.toPx(it)) },
                onDragging = onSizeDragging,
                stateText = "Size ${size.roundToInt()}",
                tint = StudioTerracotta,
            )
            if (!erasing) {
                VerticalScrubber(
                    label = "Opacity",
                    value = ((alpha - 0.05f) / 0.95f).coerceIn(0f, 1f),
                    onValueChange = { onAlphaChange(0.05f + it * 0.95f) },
                    onDragging = {},
                    stateText = "Opacity ${(alpha * 100).roundToInt()} percent",
                    tint = Color(brushColor).copy(alpha = 1f),
                )
            }
            RailDivider()
            ColorSwatchButton(argb = brushColor, open = colorOpen, onClick = onColorToggle)
            Box(
                Modifier
                    .size(SketcherTokens.minTouchTarget)
                    .clickable(role = Role.Button, onClick = onAddShadingLayer)
                    .semantics { contentDescription = "Add shading layer" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Gradient, contentDescription = null, modifier = Modifier.size(24.dp))
            }
            Box(
                Modifier
                    .size(SketcherTokens.minTouchTarget)
                    .selectable(selected = rightHand, role = Role.Switch) { onRightHandChange(!rightHand) }
                    .semantics {
                        contentDescription = "Right hand"
                        stateDescription = if (rightHand) "On" else "Off"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.PanToolAlt,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = if (rightHand) StudioTerracotta else androidx.compose.material3.LocalContentColor.current,
                )
            }
        }
    }
}

@Composable
private fun RailDivider() {
    Box(
        Modifier
            .padding(vertical = SketcherTokens.space4)
            .width(24.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun RailTool(label: String, icon: ImageVector, selected: Boolean, towardCanvas: Int, onClick: () -> Unit) {
    val lift by animateDpAsState(if (selected) LIFT else 0.dp, tween(SketcherTokens.MotionMedium), label = "lift")
    val elevation by animateDpAsState(if (selected) 6.dp else 0.dp, tween(SketcherTokens.MotionMedium), label = "liftShadow")
    val chip = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .size(SketcherTokens.minTouchTarget)
            .offset { IntOffset((lift.roundToPx() * towardCanvas), 0) }
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .shadow(elevation, chip)
                .background(if (selected) StudioTerracotta else Color.Transparent, chip),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Compact vertical scrubber (48dp wide, 104dp tall): drag or tap; top = max. Consumes its own pointer events so
 * neither the rail scroll nor the canvas sees them.
 */
@Composable
private fun VerticalScrubber(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onDragging: (Boolean) -> Unit,
    stateText: String,
    tint: Color,
) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val onValue by rememberUpdatedState(onValueChange)
    val onDrag by rememberUpdatedState(onDragging)
    Box(
        Modifier
            .size(SketcherTokens.minTouchTarget, 104.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pad = 12.dp.toPx()
                    fun at(y: Float) = (1f - ((y - pad) / (size.height - 2 * pad))).coerceIn(0f, 1f)
                    down.consume()
                    onDrag(true)
                    onValue(at(down.position.y))
                    do {
                        val event = awaitPointerEvent()
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (c.pressed) {
                            onValue(at(c.position.y))
                            c.consume()
                        }
                    } while (c.pressed)
                    onDrag(false)
                }
            }
            .semantics {
                contentDescription = label
                stateDescription = stateText
                setProgress { v -> onValue(v.coerceIn(0f, 1f)); true }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = 12.dp.toPx()
            val x = this.size.width / 2f
            val top = pad
            val bottom = this.size.height - pad
            val y = bottom - (bottom - top) * value.coerceIn(0f, 1f)
            val w = 4.dp.toPx()
            drawLine(track, Offset(x, top), Offset(x, bottom), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(tint, Offset(x, bottom), Offset(x, y), strokeWidth = w, cap = StrokeCap.Round)
            drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(x, y))
            drawCircle(tint, radius = 9.dp.toPx(), center = Offset(x, y), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun ColorSwatchButton(argb: Int, open: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(SketcherTokens.minTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Colour"
                stateDescription = if (open) "Colour panel open" else "Colour panel closed"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                    width = if (open) 3.dp else 1.5.dp,
                    color = if (open) StudioTerracotta else MaterialTheme.colorScheme.outline,
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
private fun ColorPanel(
    brushColor: Int,
    recent: List<Int>,
    onColorSelected: (Int) -> Unit,
    onCommit: (Int) -> Unit,
) {
    var hue by remember { mutableFloatStateOf(0f) }
    var sat by remember { mutableFloatStateOf(0f) }
    var value by remember { mutableFloatStateOf(0f) }
    val select by rememberUpdatedState(onColorSelected)
    val commit by rememberUpdatedState(onCommit)

    fun current(): Int = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
    fun emit() = select(current())

    // Sync from the outside (palette tap, recent, or other source). Hue is kept for greys.
    LaunchedEffect(brushColor) {
        if ((current() or 0xFF000000.toInt()) != (brushColor or 0xFF000000.toInt())) {
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(brushColor, hsv)
            if (hsv[1] > 0.02f && hsv[2] > 0.02f) hue = hsv[0]
            sat = hsv[1]
            value = hsv[2]
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = SketcherTokens.space8, vertical = SketcherTokens.space4),
        horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space12),
    ) {
        // Saturation / value square.
        val thumbRing = MaterialTheme.colorScheme.surface
        Canvas(
            Modifier
                .size(120.dp)
                .clip(MaterialTheme.shapes.small)
                .semantics { contentDescription = "Saturation and brightness" }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { p ->
                        sat = (p.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (p.y / size.height).coerceIn(0f, 1f)
                        emit()
                        commit(current())
                    })
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { commit(current()) },
                    ) { change, _ ->
                        change.consume()
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                        emit()
                    }
                },
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val c = Offset(sat * size.width, (1f - value) * size.height)
            drawCircle(Color.Black, radius = 9.dp.toPx(), center = c, style = Stroke(1.5.dp.toPx()))
            drawCircle(Color.White, radius = 7.5.dp.toPx(), center = c, style = Stroke(2.dp.toPx()))
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SketcherTokens.space8)) {
            // Hue bar.
            val hueColors = remember { (0..6).map { Color.hsv(it * 60f, 1f, 1f) } }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .semantics { contentDescription = "Hue" }
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { p ->
                            hue = (p.x / size.width).coerceIn(0f, 1f) * 360f
                            if (sat < 0.05f) sat = 0.6f
                            if (value < 0.05f) value = 0.8f
                            emit()
                            commit(current())
                        })
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(onDragEnd = { commit(current()) }) { change, _ ->
                            change.consume()
                            hue = (change.position.x / size.width).coerceIn(0f, 1f) * 360f
                            if (sat < 0.05f) sat = 0.6f
                            if (value < 0.05f) value = 0.8f
                            emit()
                        }
                    },
            ) {
                drawRect(Brush.horizontalGradient(hueColors))
                val x = (hue / 360f) * size.width
                drawCircle(Color.Black, radius = 11.dp.toPx(), center = Offset(x, size.height / 2f), style = Stroke(1.5.dp.toPx()))
                drawCircle(Color.White, radius = 9.5.dp.toPx(), center = Offset(x, size.height / 2f), style = Stroke(2.dp.toPx()))
            }

            // Curated palette: two rows of six.
            INK_PALETTE.chunked(6).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    row.forEach { argb ->
                        ColorDot(argb, brushColor == argb, "Ink colour") {
                            select(argb)
                            commit(argb)
                        }
                    }
                }
            }

            // Recent colours.
            if (recent.isEmpty()) {
                Text(
                    "Recent colours appear here",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.height(28.dp),
                )
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space4)) {
                    recent.forEach { argb ->
                        ColorDot(argb, brushColor == argb, "Recent colour") {
                            select(argb)
                            commit(argb)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorDot(argb: Int, selected: Boolean, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = CircleShape,
            )
            .semantics {
                contentDescription = description
                stateDescription = if (selected) "Selected" else "Not selected"
            }
            .clickable(role = Role.Button, onClick = onClick),
    )
}
