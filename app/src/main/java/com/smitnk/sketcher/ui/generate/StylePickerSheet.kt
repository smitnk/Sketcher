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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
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


private enum class SheetTab(val label: String) { STYLE("Style"), TUNE("Tune") }

/**
 * "How should I draw this?" sheet, two tiers: "Style" (style cards, look, engine) opens partially
 * expanded so the canvas stays visible; "Tune" holds every slider, toggle, model card and download.
 * "Draw it" is pinned at the bottom of both.
 */
@Composable
fun StylePickerSheet(
    settings: PipelineSettings,
    onSettingsChange: (PipelineSettings) -> Unit,
    onGenerate: () -> Unit,
    onDismiss: () -> Unit,
    sourceThumbnail: ImageBitmap?,
    models: List<LineModelUi> = emptyList(),
    selectedModelId: String? = null,
    onSelectModel: (String) -> Unit = {},
    onDownloadModel: (String) -> Unit = {},
    /** Fast edges (TEED / MTEED) cards, shown when the Fast engine is selected. */
    fastModels: List<LineModelUi> = emptyList(),
    selectedFastModelId: String? = null,
    onSelectFastModel: (String) -> Unit = {},
    /** Cartoon engine cards (built-in / Anime2Sketch), shown when the Cartoon engine is selected. */
    cartoonModels: List<LineModelUi> = emptyList(),
    selectedCartoonModelId: String? = null,
    onSelectCartoonModel: (String) -> Unit = {},
    onOpenMlSettings: (() -> Unit)? = null,
    /** True while a drawing is running: "Draw it" is disabled and shows progress. */
    generating: Boolean = false,
    /** Per-project Look (paper / misregistration / post filter); the section is hidden when [onLookChange] is null. */
    look: com.smitnk.sketcher.look.LookSettings = com.smitnk.sketcher.look.LookSettings(),
    onLookChange: ((com.smitnk.sketcher.look.LookSettings) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    @Suppress("NAME_SHADOWING")
    val settings = settings.legal()
    val lastShadingRef = remember { arrayOf(ShadingLevel.MEDIUM) } // plain holder: no state write in composition
    if (settings.shading != ShadingLevel.NONE) lastShadingRef[0] = settings.shading
    var tab by rememberSaveable { mutableStateOf(SheetTab.STYLE) }
    val screenH = LocalConfiguration.current.screenHeightDp.dp

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = SketcherTokens.elevationSheet,
    ) {
        // Style tab: ~40% of the screen so the canvas stays visible; Tune tab: tall, drag the sheet up for more.
        val height = if (tab == SheetTab.STYLE) screenH * 0.40f else screenH * 0.85f
        Column(Modifier.fillMaxWidth().height(height).navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = SketcherTokens.screenMargin),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sourceThumbnail != null) {
                    Image(
                        bitmap = sourceThumbnail,
                        contentDescription = "Your photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.size(SketcherTokens.space12))
                }
                Text(
                    "How should I draw it?",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (onOpenMlSettings != null) {
                    IconButton(
                        onClick = onOpenMlSettings,
                        modifier = Modifier.size(SketcherTokens.minTouchTarget),
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Processing settings (GPU/CPU)")
                    }
                }
            }
            PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent) {
                for (t in SheetTab.values()) {
                    Tab(
                        selected = tab == t,
                        onClick = { tab = t },
                        modifier = Modifier.heightIn(min = SketcherTokens.minTouchTarget),
                        text = { Text(t.label, style = MaterialTheme.typography.titleSmall) },
                    )
                }
            }
            Spacer(Modifier.height(SketcherTokens.space8))
            when (tab) {
                SheetTab.STYLE -> StyleTab(
                    settings = settings,
                    onSettingsChange = onSettingsChange,
                    lastShading = lastShadingRef[0],
                    look = look,
                    onLookChange = onLookChange,
                    modifier = Modifier.weight(1f),
                )
                SheetTab.TUNE -> TuneTab(
                    settings = settings,
                    onSettingsChange = onSettingsChange,
                    sourceThumbnail = sourceThumbnail,
                    models = models,
                    selectedModelId = selectedModelId,
                    onSelectModel = onSelectModel,
                    onDownloadModel = onDownloadModel,
                    fastModels = fastModels,
                    selectedFastModelId = selectedFastModelId,
                    onSelectFastModel = onSelectFastModel,
                    cartoonModels = cartoonModels,
                    selectedCartoonModelId = selectedCartoonModelId,
                    onSelectCartoonModel = onSelectCartoonModel,
                    look = look,
                    onLookChange = onLookChange,
                    modifier = Modifier.weight(1f),
                )
            }
            Button(
                onClick = onGenerate,
                enabled = !generating,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SketcherTokens.screenMargin, vertical = SketcherTokens.space8)
                    .heightIn(min = 56.dp),
            ) {
                Text(if (generating) "Drawing..." else "Draw it", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
