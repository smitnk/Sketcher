package com.smitnk.sketcher.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smitnk.sketcher.model.FrameOps
import com.smitnk.sketcher.model.Project
import com.smitnk.sketcher.ui.frames.Thumbnails
import com.smitnk.sketcher.ui.theme.MonoStyle
import com.smitnk.sketcher.ui.theme.SketcherTokens
import kotlin.math.roundToInt

private const val GIF_MAX_FPS = 50
private const val SCRUB_STEPS = 20 // a haptic tick every 5%

private enum class TimelineMode { DrawAlong, Flipbook }

/**
 * One collapsible bottom drawer that replaces PlaybackBar + FrameStrip.
 * Collapsed: play/pause, restart, scrubber + time, length, "finished", expand handle.
 * Expanded: "Draw-along | Flipbook" toggle, frame strip, onion skin, FPS pill.
 * Parameters are the union of PlaybackBar's and FrameStrip's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioTimelineDrawer(
    // PlaybackBar
    durationSec: Float,
    onDurationChange: (Float) -> Unit,
    onRestart: () -> Unit,
    onShowFinished: () -> Unit,
    // FrameStrip
    project: Project,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onionEnabled: Boolean,
    onOnionChange: (Boolean) -> Unit,
    onionOpacity: Float,
    onOnionOpacityChange: (Float) -> Unit,
    flipbookPlaying: Boolean,
    onToggleFlipbook: () -> Unit,
    fps: Int,
    onCycleFps: () -> Unit,
    busy: Boolean,
    onSelect: (Int) -> Unit,
    onFrameActions: (Int) -> Unit,
    onAddBlank: () -> Unit,
    onAddDuplicate: () -> Unit,
    onAddFromPhoto: () -> Unit,
    onAddFromPose: () -> Unit,
    onAddSeveral: () -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    onTogglePlay: () -> Unit = {},
    progress: Float = 0f,
    onSeek: (Float) -> Unit = {},
    onSeekEnd: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var lastStep by remember { mutableIntStateOf(-1) }
    var mode by remember { mutableStateOf(TimelineMode.DrawAlong) }
    var addMenu by remember { mutableStateOf(false) }
    val count = project.frames.size
    val current = project.currentFrameIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
    val timeStyle = MonoStyle

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = SketcherTokens.space8),
        shape = RoundedCornerShape(28.dp),
        color = SketcherTokens.colors.floatingSurface,
        contentColor = SketcherTokens.colors.onFloatingSurface,
        shadowElevation = SketcherTokens.elevationFloating,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(Modifier.padding(vertical = SketcherTokens.space4)) {
            PlaybackControls(
                durationSec = durationSec,
                onDurationChange = onDurationChange,
                onRestart = onRestart,
                onShowFinished = onShowFinished,
                playing = playing,
                onTogglePlay = onTogglePlay,
                progress = progress,
                onSeek = { v ->
                    val step = (v.coerceIn(0f, 1f) * SCRUB_STEPS).toInt()
                    if (step != lastStep) {
                        lastStep = step
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onSeek(v)
                },
                onSeekEnd = { lastStep = -1; onSeekEnd() },
                timeStyle = timeStyle,
                trailing = {
                    IconButton(
                        onClick = { onExpandedChange(!expanded) },
                        modifier = Modifier
                            .size(SketcherTokens.minTouchTarget)
                            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                    ) {
                        Icon(
                            if (expanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                            contentDescription = if (expanded) "Collapse frames" else "Expand frames",
                        )
                    }
                },
            )

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(
                    Modifier.padding(horizontal = SketcherTokens.space8),
                    verticalArrangement = Arrangement.spacedBy(SketcherTokens.space4),
                ) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val items = listOf(TimelineMode.DrawAlong to "Draw-along", TimelineMode.Flipbook to "Flipbook")
                        items.forEachIndexed { i, (m, label) ->
                            SegmentedButton(
                                selected = mode == m,
                                onClick = { mode = m },
                                shape = SegmentedButtonDefaults.itemShape(i, items.size),
                                icon = {},
                                modifier = Modifier.defaultMinSize(minHeight = SketcherTokens.minTouchTarget),
                            ) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Frames  ${FrameOps.counter(current, count)}",
                            style = timeStyle,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = "Frame ${current + 1} of $count" },
                        )
                        if (mode == TimelineMode.Flipbook) {
                            FpsPill(fps = fps, onClick = onCycleFps)
                            IconButton(
                                onClick = onToggleFlipbook,
                                modifier = Modifier.defaultMinSize(SketcherTokens.minTouchTarget, SketcherTokens.minTouchTarget),
                            ) {
                                Icon(
                                    if (flipbookPlaying) Icons.Default.Stop else Icons.Default.Slideshow,
                                    contentDescription = if (flipbookPlaying) "Stop playing frames" else "Play frames",
                                    tint = if (flipbookPlaying) scheme.primary else scheme.onSurface,
                                )
                            }
                        }
                        Box {
                            FilledIconButton(
                                onClick = { addMenu = true },
                                enabled = !busy,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = scheme.primary,
                                    contentColor = scheme.onPrimary,
                                ),
                                modifier = Modifier.defaultMinSize(SketcherTokens.minTouchTarget, SketcherTokens.minTouchTarget),
                            ) { Icon(Icons.Default.Add, contentDescription = "Add frame") }
                            DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                                DropdownMenuItem(text = { Text("Blank frame") }, onClick = { addMenu = false; onAddBlank() })
                                DropdownMenuItem(text = { Text("Duplicate frame") }, onClick = { addMenu = false; onAddDuplicate() })
                                DropdownMenuItem(text = { Text("From photo") }, onClick = { addMenu = false; onAddFromPhoto() })
                                DropdownMenuItem(text = { Text("From pose render") }, onClick = { addMenu = false; onAddFromPose() })
                                DropdownMenuItem(text = { Text("Several photos…") }, onClick = { addMenu = false; onAddSeveral() })
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SketcherTokens.space8),
                    ) {
                        FilterChip(
                            selected = onionEnabled,
                            onClick = { onOnionChange(!onionEnabled) },
                            label = { Text("Onion skin") },
                            modifier = Modifier.defaultMinSize(minHeight = SketcherTokens.minTouchTarget),
                        )
                        if (onionEnabled) {
                            Slider(
                                value = onionOpacity,
                                onValueChange = onOnionOpacityChange,
                                valueRange = 0.1f..0.6f,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics {
                                        contentDescription = "Onion skin strength"
                                        stateDescription = "${(onionOpacity * 100).roundToInt()} percent"
                                    },
                                colors = SliderDefaults.colors(
                                    thumbColor = scheme.primary,
                                    activeTrackColor = scheme.primary,
                                    inactiveTrackColor = scheme.surfaceContainerHighest,
                                ),
                            )
                        }
                    }

                    Thumbnails(project, current, count, busy, onSelect, onFrameActions)
                }
            }
        }
    }
}

/** Tappable FPS pill; shows a "GIF max 50 FPS" badge when the speed is above what GIF can play. */
@Composable
private fun FpsPill(fps: Int, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (fps > GIF_MAX_FPS) {
            Text(
                "GIF max $GIF_MAX_FPS FPS",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onTertiaryContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(scheme.tertiaryContainer)
                    .padding(horizontal = SketcherTokens.space8, vertical = SketcherTokens.space2),
            )
        }
        AssistChip(
            onClick = onClick,
            label = { Text("$fps fps", style = MonoStyle.copy(fontSize = 14.sp)) },
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .defaultMinSize(minHeight = SketcherTokens.minTouchTarget)
                .padding(horizontal = SketcherTokens.space4)
                .semantics { contentDescription = "Flipbook speed $fps frames per second. Tap to change" },
        )
    }
}
