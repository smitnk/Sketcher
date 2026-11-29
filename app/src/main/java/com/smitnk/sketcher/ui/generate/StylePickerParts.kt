@file:OptIn(ExperimentalMaterial3Api::class)

package com.smitnk.sketcher.ui.generate

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.smitnk.sketcher.image.pipeline.BackgroundMode
import com.smitnk.sketcher.image.pipeline.BackgroundOrder
import com.smitnk.sketcher.image.pipeline.FillStyle
import com.smitnk.sketcher.image.pipeline.GapClosing
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.smitnk.sketcher.image.pipeline.LineSource
import com.smitnk.sketcher.image.pipeline.OutlineStyle
import com.smitnk.sketcher.image.pipeline.PipelineSettings
import com.smitnk.sketcher.image.pipeline.ShadingLevel
import com.smitnk.sketcher.image.pipeline.ShadingStyle
import com.smitnk.sketcher.ui.theme.SketcherTokens
import kotlin.math.roundToInt

/** UI model for one selectable line-art model (hoisted; no dependency on the model manager). */
data class LineModelUi(
    val id: String,
    val name: String,
    val subtitle: String,
    val sizeLabel: String,
    val installed: Boolean,
    val downloading: Float? = null, // 0..1 while downloading
    val recommended: Boolean = false,
    /** "Best for: ..." hint, shown on the card. */
    val bestFor: String? = null,
    val licence: String? = null,
)

internal enum class StyleChoice { OUTLINE, SHADED, COLOUR }

internal fun PipelineSettings.styleChoice(): StyleChoice = when {
    colourFill -> StyleChoice.COLOUR
    shading != ShadingLevel.NONE -> StyleChoice.SHADED
    else -> StyleChoice.OUTLINE
}

/** [lastShading] is the level to restore when going back to Shaded (Shaded -> Outline -> Shaded keeps it). */
internal fun PipelineSettings.withStyle(choice: StyleChoice, lastShading: ShadingLevel): PipelineSettings = when (choice) {
    StyleChoice.OUTLINE -> copy(colourFill = false, shading = ShadingLevel.NONE)
    StyleChoice.SHADED -> copy(
        colourFill = false,
        shading = if (shading == ShadingLevel.NONE) lastShading else shading,
    )
    StyleChoice.COLOUR -> copy(colourFill = true, shading = ShadingLevel.NONE)
}

/** colourFill and shading are mutually exclusive: colour fill wins. */
internal fun PipelineSettings.legal(): PipelineSettings =
    if (colourFill && shading != ShadingLevel.NONE) copy(shading = ShadingLevel.NONE) else this

@Composable
internal fun LineModelCard(
    model: LineModelUi,
    selected: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor by animateColorAsState(
        if (selected) scheme.primary else scheme.outlineVariant, tween(160), label = "modelBorder",
    )
    val container by animateColorAsState(
        if (selected) scheme.primaryContainer else scheme.surfaceContainerLowest, tween(160), label = "modelFill",
    )
    val progress = model.downloading
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .width(168.dp)
            .heightIn(min = 128.dp)
            .semantics {
                stateDescription = when {
                    progress != null -> "Downloading ${(progress * 100).roundToInt()} percent"
                    !model.installed -> "Not downloaded, ${model.sizeLabel}"
                    selected -> "Selected"
                    else -> "Installed"
                }
            }
            .then(
                if (model.installed && progress == null) {
                    Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
                } else Modifier,
            ),
        shape = shape,
        color = container,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Column(
            Modifier.padding(SketcherTokens.space12),
            verticalArrangement = Arrangement.spacedBy(SketcherTokens.space4),
        ) {
            Text(
                model.name,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
            )
            if (model.recommended) {
                Text("Recommended", style = MaterialTheme.typography.labelSmall, color = scheme.primary)
            }
            Text(
                model.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (model.bestFor != null) Text(
                "Best for: ${model.bestFor}",
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
            )
            if (model.licence != null) Text(
                model.licence,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(SketcherTokens.space4))
            when {
                progress != null -> {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                    Text(
                        "Downloading ${(progress.coerceIn(0f, 1f) * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                !model.installed -> OutlinedButton(
                    onClick = onDownload,
                    contentPadding = PaddingValues(horizontal = SketcherTokens.space12),
                    modifier = Modifier.fillMaxWidth().heightIn(min = SketcherTokens.minTouchTarget),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(SketcherTokens.space4))
                    Text(model.sizeLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                else -> Text(
                    // Exactly one status: Built-in / In use / Installed (the size only appears on the Download button).
                    if (selected) "In use" else if (model.sizeLabel == "Built-in") "Built-in" else "Installed",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Live ~128px flat-cel preview, computed off the main thread whenever the inputs change. */
@Composable
internal fun CelPreviewThumb(source: ImageBitmap?, gap: GapClosing, colours: Int) {
    if (source == null) return
    val preview by produceState<ImageBitmap?>(null, source, gap, colours) {
        value = withContext(Dispatchers.Default) {
            val bmp = source.asAndroidBitmap()
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            val r = celPreview(px, bmp.width, bmp.height, gap, colours.coerceIn(6, 16))
            android.graphics.Bitmap.createBitmap(r.pixels, r.width, r.height, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    preview?.let {
        Image(
            bitmap = it,
            contentDescription = "Flat colour preview",
            contentScale = ContentScale.Fit,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
            modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp).clip(RoundedCornerShape(10.dp)),
        )
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
internal fun LabeledSlider(
    title: String,
    startHint: String,
    endHint: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    steps: Int = 0,
    valueText: String? = null,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (valueText != null) {
                Text(
                    valueText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.heightIn(min = SketcherTokens.minTouchTarget).semantics { contentDescription = title },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(
                startHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                endHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun <T> ChipRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
    ) {
        for ((value, name) in options) {
            FilterChip(
                selected = selected == value,
                onClick = { onSelect(value) },
                label = { Text(name, style = MaterialTheme.typography.labelLarge) },
            )
        }
    }
}

@Composable
internal fun StyleCard(
    label: String,
    kind: StyleChoice,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor by animateColorAsState(
        if (selected) scheme.primary else scheme.outlineVariant,
        tween(160),
        label = "cardBorder",
    )
    val container by animateColorAsState(
        if (selected) scheme.primaryContainer else scheme.surfaceContainerLowest,
        tween(160),
        label = "cardFill",
    )
    Surface(
        modifier = modifier
            .heightIn(min = 104.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = container,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Column(
            Modifier.padding(SketcherTokens.space8),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
        ) {
            StylePreview(kind, Modifier.fillMaxWidth().height(60.dp).clearAndSetSemantics { })
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
            )
        }
    }
}

/** Tiny illustrated preview (an apple-ish ball with a leaf) drawn in the three styles. */
@Composable
internal fun StylePreview(kind: StyleChoice, modifier: Modifier = Modifier) {
    val tokens = SketcherTokens.colors
    val shadeColor = MaterialTheme.colorScheme.secondary
    val fillColor = MaterialTheme.colorScheme.tertiary
    val paper = tokens.paper
    val ink = tokens.ink
    Canvas(modifier.clip(RoundedCornerShape(10.dp))) {
        drawRect(paper)
        val r = size.minDimension * 0.38f
        val c = Offset(size.width / 2f, size.height * 0.56f)
        val ball = Path().apply { addOval(Rect(c, r)) }
        val lw = 2.dp.toPx()
        if (kind == StyleChoice.COLOUR) {
            clipPath(ball) {
                drawRect(fillColor.copy(alpha = 0.55f))
                // lighter highlight band and darker lower band
                drawCircle(Color.White.copy(alpha = 0.35f), r * 0.45f, Offset(c.x - r * 0.35f, c.y - r * 0.35f))
                drawCircle(fillColor.copy(alpha = 0.55f), r * 0.9f, Offset(c.x + r * 0.35f, c.y + r * 0.55f))
            }
        }
        if (kind == StyleChoice.SHADED) {
            clipPath(ball) { hatch(Offset(c.x + r * 0.2f, c.y + r * 0.2f), r, shadeColor, 1.2.dp.toPx(), 5.dp.toPx()) }
        }
        drawCircle(ink, r, c, style = Stroke(lw, cap = StrokeCap.Round))
        // stem and leaf
        drawLine(ink, Offset(c.x, c.y - r), Offset(c.x + r * 0.1f, c.y - r * 1.3f), lw, StrokeCap.Round)
        val leaf = Path().apply {
            moveTo(c.x + r * 0.1f, c.y - r * 1.2f)
            quadraticBezierTo(c.x + r * 0.7f, c.y - r * 1.5f, c.x + r * 0.8f, c.y - r * 1.05f)
            quadraticBezierTo(c.x + r * 0.4f, c.y - r * 0.95f, c.x + r * 0.1f, c.y - r * 1.2f)
        }
        drawPath(leaf, ink, style = Stroke(lw * 0.8f, cap = StrokeCap.Round))
    }
}

/** Diagonal hatch lines over the lower-right part of the ball. */
internal fun DrawScope.hatch(center: Offset, r: Float, color: Color, width: Float, gap: Float) {
    var x = center.x - r * 2f
    while (x < center.x + r * 2f) {
        drawLine(color, Offset(x, center.y + r * 1.2f), Offset(x + r * 1.6f, center.y - r * 1.2f), width)
        x += gap
    }
}
