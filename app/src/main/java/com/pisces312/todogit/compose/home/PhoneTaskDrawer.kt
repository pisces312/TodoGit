package com.pisces312.todogit.compose.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pisces312.todogit.R
import com.pisces312.todogit.filters.CaldavFilter
import com.pisces312.todogit.filters.Filter
import kotlin.math.abs

internal enum class DrawerSide(val inward: Int, val alignment: Alignment) {
    Left(1, AbsoluteAlignment.CenterLeft),
    Right(-1, AbsoluteAlignment.CenterRight),
}

internal class PhoneTaskDrawerState {
    enum class Stage { Closed, QuickLists, Full }

    var stage by mutableStateOf(Stage.Closed)
        private set
    var side by mutableStateOf(DrawerSide.Left)
        private set
    var returnToQuickLists by mutableStateOf(false)
        private set

    fun showQuickLists(from: DrawerSide) {
        side = from
        stage = Stage.QuickLists
    }

    fun showFull(from: DrawerSide = side) {
        side = from
        returnToQuickLists = stage == Stage.QuickLists
        stage = Stage.Full
    }

    fun back() {
        if (returnToQuickLists) {
            stage = Stage.QuickLists
            returnToQuickLists = false
        } else {
            close()
        }
    }

    fun close() {
        stage = Stage.Closed
        returnToQuickLists = false
    }
}

@Composable
internal fun PhoneTaskDrawer(
    state: PhoneTaskDrawerState,
    swipeEnabled: Boolean,
    canStartSwipe: () -> Boolean,
    keyboardVisible: Boolean,
    lists: List<CaldavFilter>,
    selected: Filter?,
    onSelect: (Filter) -> Unit,
    onLeavingFull: () -> Unit,
    fullContent: @Composable (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val stage = state.stage
    val closed = stage == PhoneTaskDrawerState.Stage.Closed
    val quickOpen = stage == PhoneTaskDrawerState.Stage.QuickLists
    val fullOpen = stage == PhoneTaskDrawerState.Stage.Full
    val requestBack = {
        if (fullOpen) onLeavingFull()
        state.back()
    }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val systemGestures = WindowInsets.systemGestures
    val leftInset = systemGestures.getLeft(density, layoutDirection)
    val rightInset = systemGestures.getRight(density, layoutDirection)
    val mayOpen by rememberUpdatedState(canStartSwipe)
    var previewSide by remember(state) { mutableStateOf<DrawerSide?>(null) }
    var visibleSide by remember(state) { mutableStateOf(DrawerSide.Left) }
    var previewWidth by remember(state) { mutableStateOf(0.dp) }
    val preview = previewSide
    val closeLabel = stringResource(R.string.task_list_drawer_close)
    val fullLabel = stringResource(R.string.task_list_drawer_full)

    BoxWithConstraints(modifier = Modifier.fillMaxSize().clipToBounds()) {
        val quickWidth = maxWidth / 2
        val showQuickPanel = quickOpen || state.returnToQuickLists
        val panelSide = preview ?: if (!closed) state.side else visibleSide
        val quickVisibleWidth by animateDpAsState(
            targetValue = when {
                preview != null -> previewWidth.coerceIn(0.dp, quickWidth)
                showQuickPanel -> quickWidth
                else -> 0.dp
            },
            animationSpec = if (preview != null) snap() else tween(200),
            label = "quickListsWidth",
        )

        val openSwipe = if (closed && swipeEnabled) Modifier.pointerInput(state, leftInset, rightInset) {
            val gap = 4.dp.toPx()
            val stripWidth = 36.dp.toPx()
            detectDrawerSwipe(
                startSide = { x ->
                    when {
                        x - leftInset in gap..(gap + stripWidth) -> DrawerSide.Left
                        size.width - rightInset - x in gap..(gap + stripWidth) -> DrawerSide.Right
                        else -> null
                    }
                },
                canStart = { mayOpen() },
                allowOutward = false,
                onDrag = { side, distance ->
                    visibleSide = side
                    previewSide = side
                    previewWidth = distance.toDp()
                },
                onSwipe = { side, _ -> state.showQuickLists(side) },
                onEnd = { previewSide = null },
            )
        } else Modifier

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(openSwipe)
                .then(if (!closed) Modifier.semantics { hideFromAccessibility() } else Modifier),
        ) {
            content()
        }

        if (quickVisibleWidth > 0.dp || quickOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        MaterialTheme.colorScheme.scrim.copy(
                            alpha = .32f * (quickVisibleWidth / quickWidth.coerceAtLeast(1.dp)),
                        )
                    )
                    .then(
                        if (quickOpen) Modifier
                            .clickable(onClickLabel = closeLabel, onClick = state::close)
                        else Modifier.semantics { hideFromAccessibility() }
                    )
            )
            QuickListsPanel(
                lists = lists,
                selected = selected,
                interactive = quickOpen,
                side = panelSide,
                onSelect = onSelect,
                onExpand = { state.showFull() },
                modifier = Modifier
                    .align(panelSide.alignment)
                    .width(quickWidth)
                    .fillMaxHeight()
                    .absoluteOffset(x = (quickVisibleWidth - quickWidth) * panelSide.inward)
                    .then(
                        if (quickOpen) Modifier.pointerInput(state, panelSide) {
                            detectDrawerSwipe(
                                startSide = { panelSide },
                                canStart = { true },
                                allowOutward = true,
                                onSwipe = { _, distance ->
                                    if (distance > 0f) state.showFull() else state.close()
                                },
                            )
                        } else Modifier
                    ),
            )
        }

        AnimatedVisibility(
            visible = fullOpen,
            enter = slideInHorizontally { width -> -width * state.side.inward },
            exit = slideOutHorizontally { width -> -width * state.side.inward },
        ) {
            Surface(
                modifier = Modifier.fillMaxSize().semantics {
                    paneTitle = fullLabel
                    dismiss {
                        requestBack()
                        true
                    }
                },
            ) {
                fullContent(fullOpen)
            }
        }

        // Register after the task list so Back dismisses the visible overlay before list history.
        if (!closed) {
            BackHandler(enabled = !keyboardVisible, onBack = requestBack)
        }
    }
}

@Composable
private fun QuickListsPanel(
    lists: List<CaldavFilter>,
    selected: Filter?,
    interactive: Boolean,
    side: DrawerSide,
    onSelect: (Filter) -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier,
) {
    val title = stringResource(R.string.task_list_drawer_quick)
    val localLists = stringResource(R.string.local_lists)
    val openedOnStart = (side == DrawerSide.Left) == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    val duplicateNames = remember(lists) {
        lists.groupingBy { it.title }.eachCount().filterValues { it > 1 }.keys
    }
    Surface(
        modifier = modifier.semantics {
            if (interactive) paneTitle = title else hideFromAccessibility()
        },
        tonalElevation = 3.dp,
    ) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 8.dp)) {
            LazyColumn(Modifier.weight(1f)) {
                items(lists, key = { it.calendar.id }) { list ->
                    val current = selected?.areItemsTheSame(list) == true
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .background(
                                if (current) MaterialTheme.colorScheme.secondaryContainer
                                else Color.Transparent,
                                MaterialTheme.shapes.small,
                            )
                            .selectable(
                                selected = current,
                                enabled = interactive,
                                role = Role.Button,
                                onClick = { onSelect(list) },
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Column {
                            Text(list.title, style = MaterialTheme.typography.bodyLarge)
                            if (list.title in duplicateNames) {
                                Text(
                                    list.account.name?.takeIf { it.isNotBlank() } ?: localLists,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
            TextButton(
                modifier = Modifier.align(if (openedOnStart) Alignment.Start else Alignment.End),
                enabled = interactive,
                onClick = onExpand,
            ) {
                Text(stringResource(R.string.task_list_drawer_full))
            }
        }
    }
}

private suspend fun PointerInputScope.detectDrawerSwipe(
    startSide: (Float) -> DrawerSide?,
    canStart: () -> Boolean,
    allowOutward: Boolean,
    onDrag: (DrawerSide, Float) -> Unit = { _, _ -> },
    onSwipe: (DrawerSide, Float) -> Unit,
    onEnd: () -> Unit = {},
) {
    val openDistance = 48.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val side = startSide(down.position.x) ?: return@awaitEachGesture
        var dragging = false
        if (!canStart()) return@awaitEachGesture
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed || !canStart()) break
                val delta = change.position - down.position
                val inwardDistance = delta.x * side.inward
                if (!change.pressed) {
                    if (dragging) {
                        change.consume()
                        if (abs(inwardDistance) >= openDistance) onSwipe(side, inwardDistance)
                    }
                    break
                }
                if (!dragging) {
                    val horizontal = abs(delta.x) > abs(delta.y) * 1.5f
                    if (!horizontal && abs(delta.y) > viewConfiguration.touchSlop) break
                    if (!horizontal || abs(delta.x) <= viewConfiguration.touchSlop) continue
                    if (!allowOutward && inwardDistance <= 0f) break
                    dragging = true
                }
                // Initial pass lets a recognized edge swipe cancel the embedded RecyclerView.
                change.consume()
                onDrag(side, inwardDistance)
            }
        } finally {
            if (dragging) onEnd()
        }
    }
}
