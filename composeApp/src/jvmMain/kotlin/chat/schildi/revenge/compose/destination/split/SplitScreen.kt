package chat.schildi.revenge.compose.destination.split

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import chat.schildi.revenge.compose.DestinationContent
import chat.schildi.revenge.Destination
import chat.schildi.revenge.DestinationStateHolder
import chat.schildi.revenge.LocalDestinationState
import chat.schildi.revenge.actions.FocusRole
import chat.schildi.revenge.actions.HierarchicalKeyboardActionProvider
import chat.schildi.revenge.actions.LocalKeyboardActionHandler
import chat.schildi.revenge.actions.LocalKeyboardActionProvider
import chat.schildi.revenge.compose.components.AdaptiveColumn
import chat.schildi.revenge.compose.components.AdaptiveRow
import chat.schildi.revenge.compose.focus.FlatFocusContainer
import chat.schildi.revenge.compose.focus.rememberFocusId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlin.uuid.Uuid

@Composable
fun SplitHorizontal(
    destination: Destination.SplitHorizontal,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
) {
    AdaptiveRow(
        paneCount = 2,
        modifier = modifier.safeDrawingPadding().then(contentModifier).fillMaxSize(),
    ) {
        val primaryFocusId = rememberFocusId()
        val secondaryFocusId = rememberFocusId()
        PublishSplitDestinationTitle(
            destination,
            persistentListOf(primaryFocusId to destination.primary, secondaryFocusId to destination.secondary),
        )
        SplitScreenDestination(
            focusId = primaryFocusId,
            destinationHolder = destination.primary,
            destination = destination.primary.state.collectAsState().value.destination,
            actionProvider = splitKeyboardActionProvider(true),
            meta = MultiPaneMeta(
                childIndex = 0,
                parent = destination.destinationId,
                parentMeta = LocalMultiPaneMeta.current,
            ),
        )
        SplitScreenDestination(
            focusId = secondaryFocusId,
            destinationHolder = destination.secondary,
            destination = destination.secondary.state.collectAsState().value.destination,
            actionProvider = splitKeyboardActionProvider(false),
            meta = MultiPaneMeta(
                childIndex = 1,
                parent = destination.destinationId,
                parentMeta = LocalMultiPaneMeta.current,
            ),
        )
    }
}

@Composable
fun SplitVertical(
    destination: Destination.SplitVertical,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
) {
    AdaptiveColumn(
        paneCount = 2,
        modifier = modifier.safeDrawingPadding().then(contentModifier).fillMaxSize(),
    ) {
        val primaryFocusId = rememberFocusId()
        val secondaryFocusId = rememberFocusId()
        PublishSplitDestinationTitle(
            destination,
            persistentListOf(primaryFocusId to destination.primary, secondaryFocusId to destination.secondary),
        )
        SplitScreenDestination(
            focusId = primaryFocusId,
            destinationHolder = destination.primary,
            destination = destination.primary.state.collectAsState().value.destination,
            actionProvider = splitKeyboardActionProvider(true),
            meta = MultiPaneMeta(
                childIndex = 0,
                parent = destination.destinationId,
                parentMeta = LocalMultiPaneMeta.current,
            ),
        )
        SplitScreenDestination(
            focusId = secondaryFocusId,
            destinationHolder = destination.secondary,
            destination = destination.secondary.state.collectAsState().value.destination,
            actionProvider = splitKeyboardActionProvider(false),
            meta = MultiPaneMeta(
                childIndex = 1,
                parent = destination.destinationId,
                parentMeta = LocalMultiPaneMeta.current,
            ),
        )
    }
}

@Composable
fun SplitScreenDestination(
    focusId: Uuid,
    destinationHolder: DestinationStateHolder,
    destination: Destination,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    actionProvider: HierarchicalKeyboardActionProvider,
    meta: MultiPaneMeta,
) {
    FlatFocusContainer(
        LocalDestinationState provides destinationHolder,
        LocalKeyboardActionProvider provides actionProvider,
        LocalMultiPaneMeta provides meta,
        role = FocusRole.NESTING_DESTINATION_ROOT_CONTAINER,
        focusId = focusId,
        modifier = modifier,
    ) { modifier ->
        DestinationContent(destination, modifier.then(contentModifier))
    }
}

@Composable
fun PublishSplitDestinationTitle(
    destination: Destination,
    panes: ImmutableList<Pair<Uuid, DestinationStateHolder>>,
    preferredTitleDestinationIndex: Int = 0,
) {
    val parent = LocalDestinationState.current
    val hasPublishedTitle = remember(parent, destination) { mutableStateOf(false) }
    val focused = LocalKeyboardActionHandler.current.currentFocusedNestingDestinations
        .collectAsState(persistentListOf()).value
    val titles = panes.map { (focusId, holder) ->
        val state = holder.state.collectAsState().value
        focusId to (state.titleOverride ?: state.destination.title)
    }
    val focusedTitle = titles.firstOrNull { (focusId, _) -> focusId in focused }?.second
    val title = focusedTitle
        ?: titles.getOrNull(preferredTitleDestinationIndex)?.second
        ?: titles.firstNotNullOfOrNull { it.second }
    LaunchedEffect(parent, destination, title) {
        if (title != null) hasPublishedTitle.value = true
        if (hasPublishedTitle.value) {
            parent?.publishTitle(title) { it == destination }
        }
    }
}
