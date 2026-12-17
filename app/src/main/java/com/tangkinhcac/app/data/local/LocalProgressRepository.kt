package com.tangkinhcac.app.data.local

import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.local.dao.BookProgressDao
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.ProgressRepository
import com.tangkinhcac.app.data.repository.ReaderFailure
import com.tangkinhcac.app.data.repository.ReaderLoadException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class LocalProgressRepository(
    private val dao: BookProgressDao,
    private val tokens: AuthTokenStore,
    private val auth: AuthRepository,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : ProgressRepository {
    private val writes = Channel<BookProgress>(Channel.UNLIMITED)
    private val pending = ConcurrentHashMap<Triple<Long, String, ProgressKind>, BookProgress>()
    private val _hasSaveError = MutableStateFlow(false)
    override val hasSaveError = _hasSaveError.asStateFlow()

    init {
        // One application-owned writer preserves checkpoint order after a screen or player closes.
        scope.launch {
            for (progress in writes) {
                try {
                    dao.upsert(progress)
                    pending.remove(Triple(progress.userId, progress.bookId, progress.kind), progress)
                    _hasSaveError.value = false
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    _hasSaveError.value = true
                }
            }
        }
    }

    override suspend fun accountId(): Long {
        tokens.accountId?.takeIf { it > 0 }?.let { return it }
        return suspendCancellableCoroutine { continuation ->
            auth.getCurrentUser { result ->
                if (!continuation.isActive) return@getCurrentUser
                when (result) {
                    is AuthRepository.CurrentUserResult.Success -> continuation.resume(result.user.id)
                    AuthRepository.CurrentUserResult.Unauthenticated ->
                        continuation.resumeWithException(ReaderLoadException(ReaderFailure.SIGN_IN))
                    is AuthRepository.CurrentUserResult.Failure ->
                        continuation.resumeWithException(ReaderLoadException(ReaderFailure.NETWORK))
                }
            }
        }
    }

    override suspend fun get(
        userId: Long,
        bookId: String,
        kind: ProgressKind,
    ): BookProgress? =
        if (tokens.accountId == userId) {
            pending[Triple(userId, bookId, kind)] ?: dao.get(userId, bookId, kind)
        } else {
            null
        }

    override fun observe(
        userId: Long,
        kind: ProgressKind,
        limit: Int,
    ) = if (tokens.accountId == userId) dao.observe(userId, kind, limit) else flowOf(emptyList())

    override fun save(progress: BookProgress) {
        if (tokens.accountId != progress.userId) return
        require(progress.userId > 0 && progress.bookId.isNotBlank() && progress.chapterId.isNotBlank())
        require(progress.chapterCount > 0 && progress.chapterIndex in 0 until progress.chapterCount)
        require(progress.duration >= 0 && progress.position in 0..progress.duration)
        require(progress.fraction.isFinite() && progress.fraction in 0f..1f)
        require(progress.speed.isFinite() && progress.speed > 0)
        pending[Triple(progress.userId, progress.bookId, progress.kind)] = progress
        if (writes.trySend(progress).isFailure) _hasSaveError.value = true
    }
}
