package com.smitnk.sketcher.ui.editor

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitnk.sketcher.ui.theme.SketcherTokens

/** Terracotta accent of the "Tactile Sketchbook Studio" look. */
internal val StudioTerracotta = Color(0xFF8C4A2F)

/**
 * Two floating corner capsules over the canvas (no full-width bar):
 * top-left [Back, project name, auto-save dot]; top-right [Undo, Redo, Layers + count, Export, overflow].
 * Visual capsules are 40dp high; every button keeps a 48dp-high touch area. The empty middle lets touches
 * through to the canvas. `playing`/`onTogglePlay` are kept for call-site compatibility (play lives in the timeline).
 */
@Composable
fun TopBar(
    title: String,
    generating: Boolean,
    playing: Boolean,
    onBack: () -> Unit,
    onStyle: () -> Unit,
    onLayers: () -> Unit,
    onTogglePlay: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onDemo: () -> Unit,
    onGenerate: () -> Unit,
    modifier: Modifier = Modifier,
    onSettings: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onProcessing: (() -> Unit)? = null,
    onLook: (() -> Unit)? = null,
    canAdjust: Boolean = false,
    onAdjust: (() -> Unit)? = null,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    layerCount: Int = 0,
    saved: Boolean = true,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val btnW = if (maxWidth < 400.dp) 44.dp else 48.dp
        val rightW = btnW * 5 + 12.dp
        Capsule(Modifier.align(Alignment.CenterStart)) {
            IconButton(onClick = onBack, modifier = Modifier.size(btnW, 48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to home")
            }
            Box(
                Modifier
                    .widthIn(max = (maxWidth - rightW - btnW - 40.dp).coerceAtLeast(0.dp))
                    .height(48.dp)
                    .let { m -> if (onRename != null) m.clickable(onClickLabel = "Rename project", onClick = onRename) else m }
                    .padding(horizontal = SketcherTokens.space4),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val dot by animateColorAsState(
                if (saved) SketcherTokens.colors.success else Color(0xFFD9A23B),
                label = "saveDot",
            )
            Box(
                Modifier
                    .padding(start = SketcherTokens.space4, end = SketcherTokens.space12)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dot)
                    .semantics { contentDescription = if (saved) "Auto-saved" else "Saving" },
            )
        }
        Capsule(Modifier.align(Alignment.CenterEnd)) {
            IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(btnW, 48.dp)) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
            }
            IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(btnW, 48.dp)) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
            }
            Box(Modifier.size(btnW, 48.dp), contentAlignment = Alignment.Center) {
                // Instrumented tests click the visible text "Layers"/"Export": expose it as semantics text (not drawn).
                IconButton(onClick = onLayers, modifier = Modifier.size(btnW, 48.dp).semantics { text = AnnotatedString("Layers") }) {
                    Icon(Icons.Default.Layers, contentDescription = "Layers")
                }
                if (layerCount > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 3.dp)
                            .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                            .clip(CircleShape)
                            .background(StudioTerracotta),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            layerCount.coerceAtMost(99).toString(),
                            color = Color.White,
                            fontSize = 10.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 3.dp),
                        )
                    }
                }
            }
            IconButton(onClick = onStyle, modifier = Modifier.size(btnW, 48.dp).semantics { text = AnnotatedString("Style") }) {
                Icon(Icons.Default.Palette, contentDescription = "Style")
            }
            IconButton(onClick = onExport, modifier = Modifier.size(btnW, 48.dp).semantics { text = AnnotatedString("Export") }) {
                Icon(Icons.Default.FileDownload, contentDescription = "Export", tint = StudioTerracotta)
            }
            OverflowMenu(
                generating, onImport, onDemo, onGenerate, onSettings, onRename, onProcessing, onLook, canAdjust, onAdjust,
                onStyle = onStyle, buttonModifier = Modifier.size(btnW, 48.dp),
            )
        }
    }
}

/** 40dp floating capsule drawn inside a 48dp-high touch row. */
@Composable
private fun Capsule(modifier: Modifier, content: @Composable () -> Unit) {
    val colors = SketcherTokens.colors
    Box(modifier.height(48.dp)) {
        Box(
            Modifier
                .matchParentSize()
                .padding(vertical = 4.dp)
                .shadow(4.dp, CircleShape)
                .background(colors.floatingSurface, CircleShape),
        )
        Row(
            Modifier.padding(horizontal = SketcherTokens.space2),
            verticalAlignment = Alignment.CenterVertically,
        ) { CompositionLocalContent(colors.onFloatingSurface, content) }
    }
}

@Composable
private fun CompositionLocalContent(color: Color, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides color,
        content = content,
    )
}

@Composable
private fun OverflowMenu(
    generating: Boolean,
    onImport: () -> Unit,
    onDemo: () -> Unit,
    onGenerate: () -> Unit,
    onSettings: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onProcessing: (() -> Unit)?,
    onLook: (() -> Unit)? = null,
    canAdjust: Boolean = false,
    onAdjust: (() -> Unit)? = null,
    onStyle: () -> Unit = {},
    buttonModifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box {
    IconButton(onClick = { open = true }, modifier = buttonModifier) {
        Icon(Icons.Default.MoreVert, contentDescription = "More options")
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text("Style options") },
            leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
            onClick = { open = false; onStyle() },
        )
        DropdownMenuItem(
            text = { Text("Import photo") },
            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
            onClick = { open = false; onImport() },
        )
        if (onAdjust != null) {
            DropdownMenuItem(
                text = { Text("Adjust photo") },
                enabled = canAdjust,
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                onClick = { open = false; onAdjust() },
            )
        }
        DropdownMenuItem(
            text = { Text("Try demo image") },
            leadingIcon = { Icon(Icons.Default.Face, contentDescription = null) },
            onClick = { open = false; onDemo() },
        )
        DropdownMenuItem(
            text = { Text("Regenerate strokes") },
            enabled = !generating,
            leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null) },
            onClick = { open = false; onGenerate() },
        )
        if (onLook != null) {
            DropdownMenuItem(
                text = { Text("Look") },
                leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                onClick = { open = false; onLook() },
            )
        }
        if (onRename != null) {
            DropdownMenuItem(
                text = { Text("Rename project") },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                onClick = { open = false; onRename() },
            )
        }
        if (onProcessing != null) {
            DropdownMenuItem(
                text = { Text("Processing (GPU/CPU)") },
                leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null) },
                onClick = { open = false; onProcessing() },
            )
        }
        if (onSettings != null) {
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                onClick = { open = false; onSettings() },
            )
        }
    }
    }
}
