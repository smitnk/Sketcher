package com.smitnk.sketcher.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.smitnk.sketcher.ui.common.SketchbookCard
import com.smitnk.sketcher.ui.common.SpineColors
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smitnk.sketcher.ui.theme.SketcherTokens

private const val PREFS_UI = "sketcher_ui"
private const val PREF_TIP_DISMISSED = "home_tip_dismissed"

/** One entry in the "Recent projects" grid. */
data class RecentProjectUi(
    val id: String,
    val name: String,
    val thumbnail: ImageBitmap?,
    val updatedLabel: String,
)

@Composable
fun HomeScreen(
    onImportPhoto: () -> Unit,
    onImportPose: () -> Unit,
    onTryDemo: () -> Unit,
    onOpenProject: (String) -> Unit = {},
    onDeleteProject: (String) -> Unit = {},
    onRenameProject: (String) -> Unit = {},
    onAbout: (() -> Unit)? = null,
    recentProjects: List<RecentProjectUi> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val ctx = LocalContext.current
    val prefs = remember(ctx) {
        ctx.applicationContext.getSharedPreferences(PREFS_UI, android.content.Context.MODE_PRIVATE)
    }
    var tipDismissed by remember { mutableStateOf(prefs.getBoolean(PREF_TIP_DISMISSED, false)) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.widthIn(max = SketcherTokens.maxContentWidth).fillMaxSize(),
            contentPadding = PaddingValues(
                start = SketcherTokens.screenMargin,
                end = SketcherTokens.screenMargin,
                top = safe.calculateTopPadding() + SketcherTokens.space24,
                bottom = safe.calculateBottomPadding() + SketcherTokens.space32,
            ),
            horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space16),
            verticalArrangement = Arrangement.spacedBy(SketcherTokens.space16),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { Wordmark(onNew = onImportPhoto) }
            val hero = recentProjects.firstOrNull()
            if (hero == null) {
                item(span = { GridItemSpan(maxLineSpan) }) { ImportPhotoCard(onClick = onImportPhoto) }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HeroCard(hero, onClick = { onOpenProject(hero.id) })
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                QuickActions(
                    showImport = hero != null,
                    onImportPhoto = onImportPhoto,
                    onImportPose = onImportPose,
                    onTryDemo = onTryDemo,
                )
            }
            if (!tipDismissed) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    TipChip(onDismiss = {
                        tipDismissed = true
                        prefs.edit().putBoolean(PREF_TIP_DISMISSED, true).apply()
                    })
                }
            }
            if (hero == null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle("Recent projects", Modifier.padding(top = SketcherTokens.space8))
                }
                item(span = { GridItemSpan(maxLineSpan) }) { EmptyRecent() }
            } else if (recentProjects.size > 1) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle("Recent projects", Modifier.padding(top = SketcherTokens.space8))
                }
                itemsIndexed(recentProjects.drop(1), key = { _, it -> it.id }) { i, p ->
                    RecentCard(
                        p,
                        spine = SpineColors[(i + 1) % SpineColors.size],
                        onClick = { onOpenProject(p.id) },
                        onDelete = { onDeleteProject(p.id) },
                        onRename = { onRenameProject(p.id) },
                    )
                }
            }
            if (hero != null) {
                // Hero has no menu of its own: give rename/delete via a compact row.
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HeroActions(hero, onRename = { onRenameProject(hero.id) }, onDelete = { onDeleteProject(hero.id) })
                }
            }
            if (onAbout != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(onClick = onAbout, modifier = Modifier.heightIn(min = SketcherTokens.minTouchTarget)) {
                        Text("About & licences")
                    }
                }
            }
        }
    }
}

@Composable
private fun Wordmark(onNew: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "Sketcher",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Canvas(Modifier.padding(top = SketcherTokens.space4).size(width = 132.dp, height = 12.dp)) {
                val p = Path().apply {
                    moveTo(2f, size.height * 0.6f)
                    cubicTo(size.width * 0.25f, size.height * 0.1f, size.width * 0.45f, size.height * 1.0f, size.width * 0.7f, size.height * 0.45f)
                    cubicTo(size.width * 0.82f, size.height * 0.2f, size.width * 0.92f, size.height * 0.6f, size.width - 2f, size.height * 0.35f)
                }
                drawPath(p, accent, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Surface(
            onClick = onNew,
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(SketcherTokens.minTouchTarget),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Add, contentDescription = "New sketch")
            }
        }
    }
}

@Composable
private fun ImportPhotoCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) {
        Row(
            Modifier.padding(horizontal = SketcherTokens.space20, vertical = SketcherTokens.space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space16),
        ) {
            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(32.dp))
            Column {
                Text("Import photo", style = MaterialTheme.typography.titleMedium)
                Text("From your gallery", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ActionCard(icon: ImageVector, title: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
    ) {
        Row(
            Modifier.padding(horizontal = SketcherTokens.space16, vertical = SketcherTokens.space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space12),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
private fun QuickActions(
    showImport: Boolean,
    onImportPhoto: () -> Unit,
    onImportPose: () -> Unit,
    onTryDemo: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8)) {
        if (showImport) ActionChip(Icons.Outlined.AddPhotoAlternate, "Import photo", onImportPhoto)
        ActionChip(Icons.Outlined.Accessibility, "Pose render", onImportPose)
        ActionChip(Icons.Outlined.PlayArrow, "Try demo", onTryDemo)
    }
}

@Composable
private fun RowScope.ActionChip(icon: ImageVector, title: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.weight(1f).heightIn(min = SketcherTokens.minTouchTarget),
    ) {
        Row(
            Modifier.padding(horizontal = SketcherTokens.space8, vertical = SketcherTokens.space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space4, Alignment.CenterHorizontally),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** First-run tip. Dismiss is remembered. */
@Composable
private fun TipChip(onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = SketcherTokens.space16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
        ) {
            Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(
                "Pick a photo. Choose a style. Watch it draw.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = "Dismiss tip")
            }
        }
    }
}

@Composable
private fun HeroCard(p: RecentProjectUi, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SketcherTokens.space8)) {
        SectionTitle("Continue")
        SketchbookCard(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Open ${p.name}", onClick = onClick),
            spineColor = SpineColors[0],
        ) {
            Row(
                Modifier.padding(start = 7.dp + SketcherTokens.space12, top = SketcherTokens.space12, end = SketcherTokens.space12, bottom = SketcherTokens.space12),
                horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space16),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumb(p, Modifier.weight(1f).aspectRatio(4f / 5f))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(p.updatedLabel, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF5B574E))
                }
            }
        }
    }
}

@Composable
private fun HeroActions(p: RecentProjectUi, onRename: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onRename, modifier = Modifier.heightIn(min = SketcherTokens.minTouchTarget)) { Text("Rename") }
        TextButton(
            onClick = onDelete,
            modifier = Modifier.heightIn(min = SketcherTokens.minTouchTarget),
        ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun Thumb(p: RecentProjectUi, modifier: Modifier) {
    Box(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(SketcherTokens.colors.paper)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center,
    ) {
        if (p.thumbnail != null) {
            Image(bitmap = p.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Outlined.Brush, contentDescription = null, tint = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.size(40.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentCard(p: RecentProjectUi, spine: Color, onClick: () -> Unit, onDelete: () -> Unit, onRename: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    SketchbookCard(
        Modifier.fillMaxWidth().combinedClickable(
            onClickLabel = "Open ${p.name}",
            onLongClickLabel = "Project options for ${p.name}",
            onLongClick = { menu = true },
            onClick = onClick,
        ),
        spineColor = spine,
    ) {
        Column(Modifier.padding(start = 7.dp + SketcherTokens.space8, top = SketcherTokens.space8, end = SketcherTokens.space8, bottom = SketcherTokens.space4)) {
            Thumb(p, Modifier.fillMaxWidth().aspectRatio(4f / 5f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(top = SketcherTokens.space4)) {
                    Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        p.updatedLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF5B574E),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Project options for ${p.name}")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = { menu = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
        }
    }
}

/** Empty state drawn only with Canvas strokes: dashed artboard, a sun and hills in pencil. */
@Composable
private fun EmptyRecent() {
    val line = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.primary
    Column(
        Modifier.fillMaxWidth().padding(vertical = SketcherTokens.space8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SketcherTokens.space12),
    ) {
        Canvas(
            Modifier.size(width = 160.dp, height = 128.dp).clearAndSetSemantics { },
        ) {
            val w = size.width
            val h = size.height
            val sw = 2.dp.toPx()
            drawRoundRect(
                color = line,
                topLeft = Offset(sw, sw),
                size = Size(w - 2 * sw, h - 2 * sw),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()),
                style = Stroke(width = sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))),
            )
            drawCircle(accent, radius = h * 0.11f, center = Offset(w * 0.72f, h * 0.30f), style = Stroke(sw * 1.4f, cap = StrokeCap.Round))
            val hills = Path().apply {
                moveTo(w * 0.12f, h * 0.78f)
                cubicTo(w * 0.25f, h * 0.45f, w * 0.38f, h * 0.45f, w * 0.52f, h * 0.70f)
                cubicTo(w * 0.60f, h * 0.58f, w * 0.72f, h * 0.55f, w * 0.88f, h * 0.78f)
            }
            drawPath(hills, line, style = Stroke(sw * 1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val sq = Path().apply {
                moveTo(w * 0.20f, h * 0.88f)
                cubicTo(w * 0.35f, h * 0.82f, w * 0.45f, h * 0.94f, w * 0.80f, h * 0.86f)
            }
            drawPath(sq, accent, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Text("No sketches yet", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
        Text(
            "Start with a photo and it will show up here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
