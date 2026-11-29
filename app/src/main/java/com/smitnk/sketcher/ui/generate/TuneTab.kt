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

/** Tier 2 "Tune": line model cards + downloads, sliders, toggles, style options, background and look. */
@Composable
internal fun TuneTab(
    settings: PipelineSettings,
    onSettingsChange: (PipelineSettings) -> Unit,
    sourceThumbnail: ImageBitmap?,
    models: List<LineModelUi>,
    selectedModelId: String?,
    onSelectModel: (String) -> Unit,
    onDownloadModel: (String) -> Unit,
    fastModels: List<LineModelUi>,
    selectedFastModelId: String?,
    onSelectFastModel: (String) -> Unit,
    cartoonModels: List<LineModelUi>,
    selectedCartoonModelId: String?,
    onSelectCartoonModel: (String) -> Unit,
    look: com.smitnk.sketcher.look.LookSettings,
    onLookChange: ((com.smitnk.sketcher.look.LookSettings) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val choice = settings.styleChoice()
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = SketcherTokens.screenMargin),
        verticalArrangement = Arrangement.spacedBy(SketcherTokens.space16),
    ) {
        AnimatedVisibility(
            visible = settings.lineSource == LineSource.FAST_EDGES,
            enter = fadeIn(tween(SketcherTokens.MotionMedium)) + expandVertically(tween(SketcherTokens.MotionMedium)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(SketcherTokens.space8)) {
                Text(
                    "Fast edges \u2014 tiny model, near-instant, technical outlines",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (fastModels.isNotEmpty()) Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
                ) {
                    for (m in fastModels) {
                        LineModelCard(
                            model = m,
                            selected = m.id == selectedFastModelId,
                            onSelect = { onSelectFastModel(m.id) },
                            onDownload = { onDownloadModel(m.id) },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = settings.lineSource == LineSource.CARTOON && cartoonModels.isNotEmpty(),
            enter = fadeIn(tween(SketcherTokens.MotionMedium)) + expandVertically(tween(SketcherTokens.MotionMedium)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(SketcherTokens.space8)) {
                Text(
                    "Cartoon \u2014 built-in lines, or bold coloring-book lines (optional download)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
                ) {
                    for (m in cartoonModels) {
                        LineModelCard(
                            model = m,
                            selected = m.id == selectedCartoonModelId,
                            onSelect = { onSelectCartoonModel(m.id) },
                            onDownload = { onDownloadModel(m.id) },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = models.isNotEmpty() &&
                (settings.lineSource == LineSource.AUTO || settings.lineSource == LineSource.AI),
            enter = fadeIn(tween(SketcherTokens.MotionMedium)) + expandVertically(tween(SketcherTokens.MotionMedium)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(SketcherTokens.space8)) {
                SectionLabel("Line model")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
                ) {
                    for (m in models) {
                        LineModelCard(
                            model = m,
                            selected = m.id == selectedModelId,
                            onSelect = { onSelectModel(m.id) },
                            onDownload = { onDownloadModel(m.id) },
                        )
                    }
                }
            }
        }

        LabeledSlider(
            title = "Detail",
            startHint = "Fewer lines",
            endHint = "More lines",
            value = settings.detail,
            range = 0f..1f,
            onChange = { onSettingsChange(settings.copy(detail = it)) },
        )
        LabeledSlider(
            title = "Line width",
            startHint = "Fine",
            endHint = "Bold",
            value = settings.lineWidth,
            range = 1f..5f,
            onChange = { onSettingsChange(settings.copy(lineWidth = it)) },
            valueText = "%.1f px".format(settings.lineWidth),
        )
        val aniLinesInUse = when (settings.lineSource) {
            LineSource.CARTOON -> selectedCartoonModelId == "anilines"
            LineSource.AUTO, LineSource.AI -> selectedModelId == "anilines"
            else -> false
        }
        if (aniLinesInUse) Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = SketcherTokens.minTouchTarget)
                .selectable(
                    selected = settings.cleanInk,
                    role = Role.Switch,
                    onClick = { onSettingsChange(settings.copy(cleanInk = !settings.cleanInk)) },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Clean ink", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Pure black lines, no grey",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = settings.cleanInk, onCheckedChange = null)
        }
        val pencil = settings.outlineStyle == OutlineStyle.PENCIL_REVEAL
        // Pencil texture only applies to AI-derived lines; Classic edges never use it.
        if (settings.lineSource != LineSource.CLASSIC) Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = SketcherTokens.minTouchTarget)
                .selectable(
                    selected = pencil,
                    role = Role.Switch,
                    onClick = {
                        onSettingsChange(
                            settings.copy(
                                outlineStyle = if (pencil) OutlineStyle.CLEAN_VECTOR else OutlineStyle.PENCIL_REVEAL,
                            ),
                        )
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (pencil) "Pencil texture (exact AI lines)" else "Clean vector lines",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    if (pencil) "Keeps every pencil mark and reveals it as it draws"
                    else "Simplified smooth pen strokes",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = pencil, onCheckedChange = null)
        }

        AnimatedVisibility(
            visible = choice == StyleChoice.SHADED,
            enter = fadeIn(tween(SketcherTokens.MotionMedium)) + expandVertically(tween(SketcherTokens.MotionMedium)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(SketcherTokens.space12)) {
                SectionLabel("Shading level")
                ChipRow(
                    options = listOf(
                        ShadingLevel.LIGHT to "Light",
                        ShadingLevel.MEDIUM to "Medium",
                        ShadingLevel.HEAVY to "Heavy",
                    ),
                    selected = settings.shading,
                    onSelect = { onSettingsChange(settings.copy(shading = it)) },
                )
                SectionLabel("Shading style")
                ChipRow(
                    options = listOf(
                        ShadingStyle.HATCH to "Hatch",
                        ShadingStyle.CROSS_HATCH to "Cross-hatch",
                        ShadingStyle.SCRIBBLE to "Scribble",
                    ),
                    selected = settings.shadingStyle,
                    onSelect = { onSettingsChange(settings.copy(shadingStyle = it)) },
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = SketcherTokens.minTouchTarget)
                        .selectable(
                            selected = settings.ignoreBackground,
                            role = Role.Switch,
                            onClick = {
                                onSettingsChange(settings.copy(ignoreBackground = !settings.ignoreBackground))
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Ignore background", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Don't shade flat areas behind the subject",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = settings.ignoreBackground, onCheckedChange = null)
                }
            }
        }

        AnimatedVisibility(
            visible = choice == StyleChoice.COLOUR,
            enter = fadeIn(tween(SketcherTokens.MotionMedium)) + expandVertically(tween(SketcherTokens.MotionMedium)),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(160)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(SketcherTokens.space12)) {
                SectionLabel("Fill style")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val styles = listOf(FillStyle.STROKES to "Strokes", FillStyle.FLAT_CEL to "Flat cel (no gaps)")
                    styles.forEachIndexed { index, (fs, name) ->
                        SegmentedButton(
                            selected = settings.fillStyle == fs,
                            onClick = { onSettingsChange(settings.copy(fillStyle = fs)) },
                            shape = SegmentedButtonDefaults.itemShape(index, styles.size),
                            icon = {},
                            modifier = Modifier.heightIn(min = SketcherTokens.minTouchTarget),
                        ) { Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                    }
                }
                if (settings.fillStyle == FillStyle.FLAT_CEL) {
                    LabeledSlider(
                        title = "Gap closing",
                        startHint = "Small",
                        endHint = "Large",
                        value = settings.gapClosing.ordinal.toFloat(),
                        range = 0f..2f,
                        steps = 1,
                        onChange = { onSettingsChange(settings.copy(gapClosing = GapClosing.values()[it.roundToInt().coerceIn(0, 2)])) },
                        valueText = when (settings.gapClosing) {
                            GapClosing.SMALL -> "Small"
                            GapClosing.MEDIUM -> "Medium"
                            GapClosing.LARGE -> "Large"
                        },
                    )
                    CelPreviewThumb(sourceThumbnail, settings.gapClosing, settings.fillColors)
                }
                LabeledSlider(
                    title = "Fill colours",
                    startHint = "Few",
                    endHint = "Many",
                    value = settings.fillColors.toFloat(),
                    range = 4f..24f,
                    steps = 19,
                    onChange = { onSettingsChange(settings.copy(fillColors = it.roundToInt().coerceIn(4, 24))) },
                    valueText = "${settings.fillColors}",
                )
                LabeledSlider(
                    title = "Fill spacing",
                    startHint = "Dense",
                    endHint = "Loose",
                    value = settings.fillSpacing,
                    range = 3f..12f,
                    onChange = { onSettingsChange(settings.copy(fillSpacing = it)) },
                    valueText = "%.1f px".format(settings.fillSpacing),
                )
            }
        }
        SectionLabel("Background")
        ChipRow(
            options = listOf(
                BackgroundMode.CHARACTER_ONLY to "Character only",
                BackgroundMode.WITH_BACKGROUND to "Character + background",
            ),
            selected = settings.background,
            onSelect = { onSettingsChange(settings.copy(background = it)) },
        )
        Text(
            "Also draw the place behind the person on its own layers.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (settings.background == BackgroundMode.WITH_BACKGROUND) {
            SectionLabel("Draw background")
            ChipRow(
                options = listOf(
                    BackgroundOrder.FIRST to "First",
                    BackgroundOrder.LAST to "Last",
                    BackgroundOrder.SAME_TIME to "Same time",
                ),
                selected = settings.backgroundOrder,
                onSelect = { onSettingsChange(settings.copy(backgroundOrder = it)) },
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = SketcherTokens.minTouchTarget)
                    .selectable(
                        selected = settings.backgroundColour,
                        role = Role.Switch,
                        onClick = { onSettingsChange(settings.copy(backgroundColour = !settings.backgroundColour)) },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Background colour", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Paint the background with colour",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = settings.backgroundColour, onCheckedChange = null)
            }
        }
        if (onLookChange != null) {
            com.smitnk.sketcher.ui.look.LookPicker(look, onLookChange)
        }
        Spacer(Modifier.height(SketcherTokens.space16))
    }
}
