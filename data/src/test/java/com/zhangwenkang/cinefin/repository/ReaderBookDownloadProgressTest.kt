package com.zhangwenkang.cinefin.repository

import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBookDownloadProgressTest {

    @Test
    fun `Room progress reaches caller and final one is last`() = runBlocking {
        val tasks = MutableStateFlow<List<BookDownloadTask>>(emptyList())
        val progress = mutableListOf<Float>()
        val firstProgress = CompletableDeferred<Unit>()
        val nextProgress = CompletableDeferred<Unit>()
        val file = File.createTempFile("reader-download", ".book")
        try {
            tasks.value = listOf(taskAt(25))

            val actual =
                withTimeout(1_000) {
                    awaitBookDownloadWithProgress(
                        tasks = tasks,
                        itemId = ITEM_ID,
                        onProgress = {
                            progress += it
                            if (it == 0.25f) firstProgress.complete(Unit)
                            if (it == 0.75f) nextProgress.complete(Unit)
                        },
                        awaitDownload = {
                            firstProgress.await()
                            tasks.value = listOf(taskAt(75))
                            nextProgress.await()
                            file
                        },
                    )
                }

            assertEquals(file, actual)
            assertEquals(listOf(0.25f, 0.75f, 1f), progress)

            tasks.value = listOf(taskAt(10))
            yield()
            assertEquals(1f, progress.last())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `shared task cancellation becomes retryable IOException while caller is active`() {
        val managerCancellation = CancellationException("书籍下载已暂停")

        val error =
            assertThrows(IOException::class.java) {
                runBlocking {
                    awaitBookDownloadWithProgress(
                        tasks = MutableStateFlow<List<BookDownloadTask>>(emptyList()),
                        itemId = ITEM_ID,
                        onProgress = {},
                        awaitDownload = { throw managerCancellation },
                    )
                }
            }

        assertTrue(error.message.orEmpty().contains("暂停或取消"))
        // Coroutine stack-trace recovery may wrap the original IOException in a copy.
        assertTrue(generateSequence(error.cause) { it.cause }.any { it === managerCancellation })
    }

    @Test
    fun `caller cancellation is preserved without cancelling shared download`() {
        val started = CompletableDeferred<Unit>()
        val sharedDownload = CompletableDeferred<File>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val waiting = scope.async {
                awaitBookDownloadWithProgress(
                    tasks = MutableStateFlow<List<BookDownloadTask>>(emptyList()),
                    itemId = ITEM_ID,
                    onProgress = {},
                    awaitDownload = {
                        started.complete(Unit)
                        sharedDownload.await()
                    },
                )
            }
            runBlocking { withTimeout(1_000) { started.await() } }

            waiting.cancel(CancellationException("页面已关闭"))

            assertThrows(CancellationException::class.java) { runBlocking { waiting.await() } }
            assertTrue(sharedDownload.isActive)
            sharedDownload.complete(File("shared-download.book"))
        } finally {
            scope.cancel()
        }
    }

    private fun taskAt(percent: Int): BookDownloadTask =
        BookDownloadTask(
            itemId = ITEM_ID,
            downloadedBytes = percent.toLong(),
            totalBytes = 100L,
            updatedAtEpochMillis = percent.toLong(),
        )

    private companion object {
        val ITEM_ID: UUID = UUID.fromString("11111111-1111-4111-8111-111111111111")
    }
}
