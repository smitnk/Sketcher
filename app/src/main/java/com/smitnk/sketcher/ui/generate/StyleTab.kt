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

/** Tier 1 "Style": visual style cards, look presets and the line-engine selector. */
@Composable
internal fun StyleTab(
    settings: PipelineSettings,
    onSettingsChange: (PipelineSettings) -> Unit,
    lastShading: ShadingLevel,
    look: com.smitnk.sketcher.look.LookSettings,
    onLookChange: ((com.smitnk.sketcher.look.LookSettings) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val choice = settings.styleChoice()
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = SketcherTokens.screenMargin),
        verticalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
        ) {
            val cards = listOf(
                StyleChoice.OUTLINE to "Outline only",
                StyleChoice.SHADED to "Outline + Shading",
                StyleChoice.COLOUR to "Colour fill",
            )
            for ((kind, label) in cards) {
                StyleCard(
                    label = label,
                    kind = kind,
                    selected = choice == kind,
                    onClick = { onSettingsChange(settings.withStyle(kind, lastShading)) },
                    modifier = Modifier.width(132.dp),
                )
            }
        }

        if (onLookChange != null) {
            SectionLabel("Look")
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
            ) {
                for ((name, preset) in com.smitnk.sketcher.look.LookSettings.PRESETS) {
                    val applied = preset.copy(seed = look.seed)
                    FilterChip(
                        selected = look == applied,
                        onClick = { onLookChange(applied) },
                        label = { Text(name, style = MaterialTheme.typography.labelLarge) },
                    )
                }
            }
        }

        SectionLabel("Line engine")
        ChipRow(
            options = listOf(
                LineSource.AUTO to "Auto",
                LineSource.AI to "AI line art",
                LineSource.CARTOON to "Cartoon",
                LineSource.CLASSIC to "Classic",
                LineSource.FLOW_LINES to "Flow",
                LineSource.FAST_EDGES to "Fast",
            ),
            selected = settings.lineSource,
            onSelect = { onSettingsChange(settings.copy(lineSource = it)) },
        )
        Spacer(Modifier.height(SketcherTokens.space8))
    }
}
