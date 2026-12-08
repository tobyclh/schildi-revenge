package chat.schildi.revenge.compose.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import kotlin.math.roundToInt

private data class AdaptiveSplitParentData(
    val maxWidth: Int?,
    val maxHeight: Int?,
    val weight: Int,
)

private data class AdaptiveSplitDataModifier(
    private val maxWidth: Int?,
    private val maxHeight: Int?,
    private val weight: Int,
) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = AdaptiveSplitParentData(maxWidth, maxHeight, weight)
}

const val WEIGHT_DEFAULT = 100
private val LocalPaneWidthOverridden = staticCompositionLocalOf { false }

data class AdaptiveSplitLayoutModifierPair(
    val outer: Modifier,
    val inner: Modifier,
    val weight: Int,
)

@Composable
fun prefWidthModifiers(
    maxWidthDp: Int,
    weight: Int = WEIGHT_DEFAULT,
): AdaptiveSplitLayoutModifierPair {
    return adaptiveLimitedSizeModifiers(
        maxWidth = if (LocalPaneWidthOverridden.current) Dp.Unspecified else maxWidthDp.dp,
        weight = weight,
    )
}

@Composable
fun adaptiveLimitedSizeModifiers(
    minWidth: Dp = Dp.Unspecified,
    minHeight: Dp = Dp.Unspecified,
    maxWidth: Dp = Dp.Unspecified,
    maxHeight: Dp = Dp.Unspecified,
    weight: Int = WEIGHT_DEFAULT,
): AdaptiveSplitLayoutModifierPair {
    val density = LocalDensity.current
    return AdaptiveSplitLayoutModifierPair(
        Modifier.reportAdaptiveLimitedSizeToParent(
            density = density,
            maxWidth = maxWidth,
            maxHeight = maxHeight,
            weight = weight,
        ),
        Modifier.sizeIn(
            minWidth = minWidth,
            minHeight = minHeight,
            maxWidth = maxWidth,
            maxHeight = maxHeight,
        ),
        weight = weight,
    )
}

@Stable
private fun Modifier.reportAdaptiveLimitedSizeToParent(
    density: Density,
    maxWidth: Dp = Dp.Unspecified,
    maxHeight: Dp = Dp.Unspecified,
    weight: Int = WEIGHT_DEFAULT,
): Modifier {
    return thenIf(maxWidth.isSpecified || maxHeight.isSpecified || weight != WEIGHT_DEFAULT) {
        AdaptiveSplitDataModifier(
            maxWidth = if (maxWidth.isSpecified) density.run { maxWidth.roundToPx() } else null,
            maxHeight = if (maxHeight.isSpecified) density.run { maxHeight.roundToPx() } else null,
            weight = weight,
        )
    }
}

private data class MeasureInfo(
    val index: Int,
    val measurable: Measurable,
    val data: AdaptiveSplitParentData?,
)

private fun MeasureInfo.weight(): Int = (data?.weight ?: WEIGHT_DEFAULT).coerceAtLeast(1)

/**
 * A Row-like layout that spaces children equally in the available width.
 * Children are rendered smaller than the equal size if they use the adaptiveLimitedSize() modifier with a width
 * smaller than the otherwise available space, to allow other children to grow bigger in return.
 */
@Composable
fun AdaptiveRow(
    paneCount: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val minPaneWidth = with(density) { 120.dp.toPx() }
    val reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl
    var paneFractions by rememberSaveable { mutableStateOf<FloatArray?>(null) }
    val currentFractions = paneFractions?.takeIf { it.size == paneCount }
    // A manual width takes precedence over destination caps, including in nested panes.
    val widthOverridden = LocalPaneWidthOverridden.current || (paneCount > 1 && currentFractions != null)
    val resizeBounds = remember(paneCount) { PaneResizeBounds() }
    AdaptiveSplitLayout(
        maxDimension = { this.maxWidth },
        maxConstraint = { this.maxWidth },
        dimension = { this.width },
        adjustConstraints = { copy(minWidth = 0, maxWidth = it) },
        placeOffset = { IntOffset(it, 0) },
        dividerSize = 12.dp,
        dividerConstraints = { Constraints.fixed(it, maxHeight) },
        modifier = modifier,
        content = { CompositionLocalProvider(LocalPaneWidthOverridden provides widthOverridden, content = content) },
        dividers = {
            repeat((paneCount - 1).coerceAtLeast(0)) { index ->
                val dragState = rememberDraggableState { delta ->
                    val width = resizeBounds.width
                    if (width > 0) {
                        val fractions = paneFractions?.takeIf { it.size == paneCount } ?: resizeBounds.initialFractions
                        val start = fractions[index]
                        val end = fractions[index + 1]
                        val minimum = minPaneWidth / width
                        val movement = (delta / width).coerceIn(
                            -(start - minimum).coerceAtLeast(0f),
                            (end - minimum).coerceAtLeast(0f),
                        )
                        if (movement != 0f) {
                            paneFractions = fractions.copyOf().apply {
                                this[index] = start + movement
                                this[index + 1] = end - movement
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .horizontalResizePointerIcon()
                        .draggable(dragState, Orientation.Horizontal, reverseDirection = reverseDirection),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.fillMaxHeight().width(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                }
            }
        },
        paneFractions = currentFractions,
        resizeBounds = resizeBounds,
    )
}

// Measurement data used by the drag callback. Update it during layout without triggering recomposition.
private class PaneResizeBounds {
    var width: Int = 0
    var initialFractions: FloatArray = floatArrayOf()
}

internal expect fun Modifier.horizontalResizePointerIcon(): Modifier

/**
 * A Column-like layout that spaces children equally in the available height.
 * Children are rendered smaller than the equal size if they use the adaptiveLimitedSize() modifier with a height
 * smaller than the otherwise available space, to allow other children to grow bigger in return.
 */
@Composable
fun AdaptiveColumn(
    paneCount: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AdaptiveSplitLayout(
        maxDimension = { this.maxHeight },
        maxConstraint = { this.maxHeight },
        dimension = { this.height },
        adjustConstraints = { copy(minHeight = 0, maxHeight = it) },
        placeOffset = { IntOffset(0, it) },
        dividerSize = 1.dp,
        dividerConstraints = { Constraints.fixed(maxWidth, it) },
        modifier = modifier,
        content = content,
        dividers = {
            repeat((paneCount - 1).coerceAtLeast(0)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    )
}

/**
 * A layout that spaces children equally in either a row or column layout fashion (depending on passed parameters),
 * but renders children smaller if they use the adaptiveLimitedSize() modifier with a dimension smaller than the
 * otherwise available space, to allow other children to grow bigger in return.
 */
@Composable
private fun AdaptiveSplitLayout(
    maxDimension: AdaptiveSplitParentData.() -> Int?,
    maxConstraint: Constraints.() -> Int,
    dimension: Placeable.() -> Int,
    adjustConstraints: Constraints.(Int) -> Constraints,
    placeOffset: (Int) -> IntOffset,
    dividerSize: Dp,
    dividerConstraints: Constraints.(Int) -> Constraints,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
    dividers: @Composable () -> Unit,
    paneFractions: FloatArray? = null,
    resizeBounds: PaneResizeBounds? = null,
) {
    Layout(
        modifier = modifier,
        contents = listOf(content, dividers),
    ) { (measurables, dividerMeasurables), constraints ->
        if (measurables.isEmpty()) {
            return@Layout layout(constraints.maxWidth, constraints.maxHeight) {}
        }
        if (measurables.size == 1) {
            val item = measurables.first().measure(constraints)
            return@Layout layout(constraints.maxWidth, constraints.maxHeight) {
                item.placeRelative(0, 0)
            }
        }
        val items =
            measurables.mapIndexed { index, measurable ->
                MeasureInfo(
                    index,
                    measurable,
                    measurable.parentData as? AdaptiveSplitParentData,
                )
            }

        val availableDimension = constraints.maxConstraint()
        val dividerExtent = if (dividerMeasurables.isEmpty()) 0 else {
            dividerSize.roundToPx().coerceAtMost(availableDimension / (2 * dividerMeasurables.size))
        }
        val maxConstraint = availableDimension - dividerExtent * dividerMeasurables.size
        var fixedRenderedSum = 0
        var itemsRenderedDynamically = items
        while (true) {
            val dynamicWeightSum = itemsRenderedDynamically.sumOf { it.weight() }
            val dynamicAvailableSpace = maxConstraint - fixedRenderedSum
            val canProvideMoreSpace =
                itemsRenderedDynamically.filter { info ->
                    val dimension = info.data?.maxDimension()
                    val weightedSplitChunk =
                        ((dynamicAvailableSpace.toLong() * info.weight()) / dynamicWeightSum).toInt()
                    dimension != null && dimension < weightedSplitChunk
                }
            if (canProvideMoreSpace.isEmpty()) {
                break
            } else {
                itemsRenderedDynamically = itemsRenderedDynamically - canProvideMoreSpace.toSet()
                fixedRenderedSum += canProvideMoreSpace.sumOf { it.data?.maxDimension() ?: 0 }
                if (itemsRenderedDynamically.isEmpty()) {
                    break
                }
            }
        }

        val itemIndicesToRenderDynamically = itemsRenderedDynamically.map { it.index }.toSet()

        val fixedSpace =
            items.sumOf { item ->
                item.data?.maxDimension()?.takeIf { item.index !in itemIndicesToRenderDynamically } ?: 0
            }
        val dynamicSpace = maxConstraint - fixedSpace
        val dynamicWeightSum = itemsRenderedDynamically.sumOf { it.weight() }
        val defaultSizes = items.map { item ->
            if (item.index in itemIndicesToRenderDynamically) {
                ((dynamicSpace.toLong() * item.weight()) / dynamicWeightSum).toInt()
            } else {
                item.data?.maxDimension() ?: 0
            }
        }
        val fractions = paneFractions?.takeIf { it.size == items.size }
        // Keep the default spacing until a divider is moved.
        val halfPadding = if (fractions == null && itemIndicesToRenderDynamically.isEmpty()) {
            dynamicSpace / items.size / 2
        } else {
            0
        }
        if (resizeBounds != null) {
            resizeBounds.width = maxConstraint
            if (fractions == null) {
                val total = (defaultSizes.sum() + 2 * halfPadding * items.size).coerceAtLeast(1)
                resizeBounds.initialFractions = FloatArray(items.size) {
                    (defaultSizes[it] + 2 * halfPadding).toFloat() / total
                }
            }
        }
        var fractionOffset = 0f
        var previousBoundary = 0
        val measuredItems = items.map { item ->
            val size = if (fractions == null) {
                defaultSizes[item.index]
            } else {
                fractionOffset += fractions[item.index]
                val boundary = if (item.index == items.lastIndex) maxConstraint else (fractionOffset * maxConstraint).roundToInt()
                (boundary - previousBoundary).also { previousBoundary = boundary }
            }
            val itemConstraints = if (fractions == null) {
                constraints.adjustConstraints(size.coerceAtLeast(1))
            } else {
                // Explicit widths let the divider keep its position even for wrap-content destinations.
                constraints.copy(minWidth = size, maxWidth = size)
            }
            item.measurable.measure(itemConstraints)
        }
        val measuredDividers = dividerMeasurables.map {
            it.measure(constraints.dividerConstraints(dividerExtent))
        }

        layout(constraints.maxWidth, constraints.maxHeight) {
            var offset = 0
            measuredItems.forEachIndexed { index, item ->
                item.placeRelative(placeOffset(offset + halfPadding))
                offset += item.dimension() + halfPadding * 2
                measuredDividers.getOrNull(index)?.let { divider ->
                    divider.placeRelative(placeOffset(offset))
                    offset += dividerExtent
                }
            }
        }
    }
}
