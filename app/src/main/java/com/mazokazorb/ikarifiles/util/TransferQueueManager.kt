package com.mazokazorb.ikarifiles.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class TransferStatus {
    QUEUED,
    RUNNING,
    DONE,
    FAILED,
    CANCELLED
}

data class TransferTask(
    val id: Int,
    val label: String,
    val totalBytes: Long = 0L,
    val doneBytes: Long = 0L,
    val status: TransferStatus = TransferStatus.QUEUED,
    val error: String? = null,
    val cancelFlag: AtomicBoolean = AtomicBoolean(false),
    val retryBlock: (suspend (onProgress: (Long) -> Unit, cancelFlag: AtomicBoolean) -> Unit)? = null
)

/**
 * Lightweight app-wide background transfer queue shared across local Explorer
 * and FTP Client. Execution is serialized via [executionMutex] so single-socket
 * FTP connections never race on concurrent uploads/downloads.
 */
object TransferQueueManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val executionMutex = Mutex()
    private val nextId = AtomicInteger(1)

    private val _tasks = MutableStateFlow<List<TransferTask>>(emptyList())
    val tasks: StateFlow<List<TransferTask>> = _tasks.asStateFlow()

    fun enqueue(
        label: String,
        totalBytes: Long = 0L,
        work: suspend (onProgress: (Long) -> Unit, cancelFlag: AtomicBoolean) -> Unit
    ): Int {
        val id = nextId.getAndIncrement()
        val task = TransferTask(
            id = id,
            label = label,
            totalBytes = totalBytes,
            status = TransferStatus.QUEUED,
            retryBlock = work
        )
        _tasks.update { it + task }
        runTask(id)
        return id
    }

    private fun runTask(id: Int) {
        val snapshot = _tasks.value.firstOrNull { it.id == id } ?: return
        val block = snapshot.retryBlock ?: return
        snapshot.cancelFlag.set(false)
        _tasks.update { list ->
            list.map { if (it.id == id) it.copy(status = TransferStatus.QUEUED, doneBytes = 0L, error = null) else it }
        }
        scope.launch {
            executionMutex.withLock {
                val current = _tasks.value.firstOrNull { it.id == id } ?: return@withLock
                if (current.cancelFlag.get()) {
                    _tasks.update { list ->
                        list.map { if (it.id == id) it.copy(status = TransferStatus.CANCELLED) else it }
                    }
                    return@withLock
                }
                _tasks.update { list ->
                    list.map { if (it.id == id) it.copy(status = TransferStatus.RUNNING, doneBytes = 0L, error = null) else it }
                }
                val result = runCatching {
                    block({ done ->
                        _tasks.update { list ->
                            list.map { if (it.id == id) it.copy(doneBytes = done) else it }
                        }
                    }, current.cancelFlag)
                }
                _tasks.update { list ->
                    list.map {
                        if (it.id != id) it
                        else when {
                            it.cancelFlag.get() -> it.copy(status = TransferStatus.CANCELLED)
                            result.isSuccess -> it.copy(
                                status = TransferStatus.DONE,
                                doneBytes = if (it.totalBytes > 0L) it.totalBytes else it.doneBytes
                            )
                            else -> it.copy(
                                status = TransferStatus.FAILED,
                                error = result.exceptionOrNull()?.localizedMessage ?: "Error"
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancel(id: Int) {
        _tasks.value.firstOrNull { it.id == id }?.cancelFlag?.set(true)
        _tasks.update { list ->
            list.map {
                if (it.id == id && it.status == TransferStatus.QUEUED) it.copy(status = TransferStatus.CANCELLED)
                else it
            }
        }
    }

    fun retry(id: Int) {
        runTask(id)
    }

    fun clearFinished() {
        _tasks.update { list ->
            list.filter { it.status == TransferStatus.QUEUED || it.status == TransferStatus.RUNNING }
        }
    }
}
