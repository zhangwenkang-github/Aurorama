package com.zhangwenkang.cinefin.presentation.utils

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.paging.LoadState
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

internal class VideoGridScrollJournal(
    private val directory: File,
    private val maxFileBytes: Long = 256 * 1024,
) {
    fun append(entry: String) {
        val bytes = "$entry\n".toByteArray()
        if (bytes.size > maxFileBytes) return
        if (!directory.isDirectory && !directory.mkdirs()) return

        val current = File(directory, "video-grid-scroll.log")
        if (current.length() + bytes.size > maxFileBytes) {
            val previous = File(directory, "video-grid-scroll.previous.log")
            if ((previous.exists() && !previous.delete()) || !current.renameTo(previous)) return
        }
        current.appendBytes(bytes)
    }
}

private object VideoGridLogWriter {
    private data class Entry(val context: Context, val value: String)

    private val entries = Channel<Entry>(128, BufferOverflow.DROP_OLDEST)

    init {
        CoroutineScope(Dispatchers.IO).launch {
            for (entry in entries) {
                runCatching {
                    entry.context.getExternalFilesDir("diagnostics")?.let { folder ->
                        VideoGridScrollJournal(folder).append(entry.value)
                    }
                }
            }
        }
    }

    fun record(context: Context, value: String) {
        entries.trySend(Entry(context, value))
    }
}

internal class VideoGridScrollTrace(
    private val context: Context,
    private val routeTag: String,
    private val libraryTag: String,
) {
    fun event(name: String, detail: String) {
        VideoGridLogWriter.record(
            context,
            "${System.currentTimeMillis()} uptimeMs=${SystemClock.elapsedRealtime()} " +
                "route=$routeTag library=$libraryTag event=$name $detail",
        )
    }
}

private fun gridTraceTag(value: Any?): String = value?.hashCode()?.toUInt()?.toString(16) ?: "-"

@Composable
internal fun rememberVideoGridScrollTrace(libraryId: UUID?): VideoGridScrollTrace? {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    return remember(context, owner, libraryId) {
        libraryId?.let {
            VideoGridScrollTrace(
                context,
                gridTraceTag(navScrollKey(owner, "video")),
                gridTraceTag(it),
            )
        }
    }
}

private data class GridViewport(
    val firstIndex: Int,
    val offset: Int,
    val first: UUID?,
    val last: UUID?,
    val count: Int,
    val scrolling: Boolean,
    val retained: Boolean,
    val refresh: String,
) {
    fun logFields(): String =
        "index=$firstIndex offsetPx=$offset anchor=${gridTraceTag(first)} " +
            "end=${gridTraceTag(last)} count=$count scrolling=$scrolling " +
            "retained=$retained refresh=$refresh"
}

private fun LazyGridState.traceViewport(retained: Boolean, refresh: LoadState): GridViewport {
    val layout = layoutInfo
    val visible = layout.visibleItemsInfo
    return GridViewport(
        firstIndex = firstVisibleItemIndex,
        offset = firstVisibleItemScrollOffset,
        first = visible.firstOrNull { it.index == firstVisibleItemIndex }?.key as? UUID,
        last = visible.lastOrNull()?.key as? UUID,
        count = layout.totalItemsCount,
        scrolling = isScrollInProgress,
        retained = retained,
        refresh =
            when (refresh) {
                is LoadState.Loading -> "loading"
                is LoadState.NotLoading -> "ready"
                is LoadState.Error -> "error"
            },
    )
}

internal fun VideoGridScrollTrace.recordPosition(
    name: String,
    state: LazyGridState,
    retained: Boolean,
    refresh: LoadState,
    detail: String,
) {
    event(name, "${state.traceViewport(retained, refresh).logFields()} $detail")
}

@Composable
internal fun ObserveVideoGridScroll(
    trace: VideoGridScrollTrace,
    state: LazyGridState,
    retained: Boolean,
    refresh: () -> LoadState,
) {
    val owner = LocalLifecycleOwner.current
    val latestRetained = rememberUpdatedState(retained)
    val latestRefresh = rememberUpdatedState(refresh)
    fun viewport() = state.traceViewport(latestRetained.value, latestRefresh.value())

    DisposableEffect(trace, state, owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> trace.event("resume", viewport().logFields())
                Lifecycle.Event.ON_PAUSE -> trace.event("pause", viewport().logFields())
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(trace, state, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch {
                state.interactionSource.interactions.collect { interaction ->
                    val name =
                        when (interaction) {
                            is DragInteraction.Start -> "drag_start"
                            is DragInteraction.Stop -> "drag_stop"
                            is DragInteraction.Cancel -> "drag_cancel"
                            else -> return@collect
                        }
                    trace.event(name, viewport().logFields())
                }
            }
            var recorded: GridViewport? = null
            var recordedAt = 0L
            snapshotFlow { viewport() }
                .collect { current ->
                    val previous = recorded
                    val now = SystemClock.elapsedRealtime()
                    if (
                        previous?.scrolling == true &&
                            current.scrolling &&
                            current.retained == previous.retained &&
                            current.refresh == previous.refresh &&
                            current.count == previous.count &&
                            now - recordedAt < 250
                    ) {
                        return@collect
                    }
                    trace.event("viewport", current.logFields())
                    recorded = current
                    recordedAt = now
                }
        }
    }
}
