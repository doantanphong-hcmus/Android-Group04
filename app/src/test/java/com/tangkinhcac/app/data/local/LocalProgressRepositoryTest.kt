package com.tangkinhcac.app.data.local

import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.local.dao.BookProgressDao
import com.tangkinhcac.app.data.model.BookProgress
import com.tangkinhcac.app.data.model.ProgressKind
import com.tangkinhcac.app.data.model.RegistrationRequest
import com.tangkinhcac.app.data.model.SocialProvider
import com.tangkinhcac.app.data.repository.AuthRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalProgressRepositoryTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val tokens =
        object : AuthTokenStore {
            override var token: String? = "token"
            override var accountId: Long? = 1L

            override fun save(token: String): Boolean {
                this.token = token
                accountId = null
                return true
            }

            override fun clear() {
                token = null
                accountId = null
            }
        }
    private val auth =
        object : AuthRepository {
            override val hasAuthenticatedUser = false

            override fun getCurrentUser(onResult: (AuthRepository.CurrentUserResult) -> Unit) {
                onResult(AuthRepository.CurrentUserResult.Unauthenticated)
            }

            override fun signIn(
                email: String,
                password: String,
                onResult: (AuthRepository.SignInResult) -> Unit,
            ) = error("Unused")

            override fun signInWithProvider(
                provider: SocialProvider,
                providerToken: String,
                onResult: (AuthRepository.SignInResult) -> Unit,
            ) = error("Not used")

            override fun registerAccount(
                request: RegistrationRequest,
                onResult: (AuthRepository.RegistrationResult) -> Unit,
            ) = error("Unused")

            override fun signOut(onResult: (AuthRepository.SignOutResult) -> Unit) = error("Unused")
        }
    private val dao = FakeProgressDao()
    private val repository = LocalProgressRepository(dao, tokens, auth, scope)
    private val entry =
        BookProgress(1, "book", ProgressKind.READING, "Book", "chapter", "Chapter", 0, 1, 20, 100, 0.2f, false, 1)

    @After fun tearDown() {
        scope.cancel()
    }

    @Test fun `checkpoints replace a book position in order and survive a repository recreation`() =
        runBlocking {
            repository.save(entry)
            repository.save(entry.copy(position = 80, fraction = 0.8f, updatedAt = 2))
            val reopened = LocalProgressRepository(dao, tokens, auth, scope)
            assertEquals(80L, reopened.get(1, "book", ProgressKind.READING)?.position)
            assertEquals(1, reopened.observe(1, ProgressKind.READING, 20).first().size)
        }

    @Test fun `reopening immediately sees the newest checkpoint while disk writes are pending`() =
        runBlocking {
            val gate = CompletableDeferred<Unit>()
            dao.writeGate = gate
            repository.save(entry)
            repository.save(entry.copy(position = 80, fraction = 0.8f, updatedAt = 2))
            assertEquals(80L, repository.get(1, "book", ProgressKind.READING)?.position)
            gate.complete(Unit)
            assertEquals(80L, repository.get(1, "book", ProgressKind.READING)?.position)
        }

    @Test fun `accounts and reading versus listening remain separate`() =
        runBlocking {
            repository.save(entry)
            repository.save(entry.copy(kind = ProgressKind.LISTENING, position = 50))
            tokens.accountId = 2
            repository.save(entry.copy(position = 90))
            assertNull(repository.get(1, "book", ProgressKind.READING))
            assertTrue(repository.observe(1, ProgressKind.READING, 20).first().isEmpty())
            repository.save(entry.copy(userId = 2, position = 60))
            assertEquals(60L, repository.get(2, "book", ProgressKind.READING)?.position)
            tokens.accountId = 1
            assertEquals(20L, repository.get(1, "book", ProgressKind.READING)?.position)
            assertEquals(50L, repository.get(1, "book", ProgressKind.LISTENING)?.position)
        }

    @Test fun `history is ordered by last activity and bounded by the requested page`() =
        runBlocking {
            repeat(25) { index -> repository.save(entry.copy(bookId = "book-$index", updatedAt = index.toLong())) }
            val first = repository.observe(1, ProgressKind.READING, 20).first()
            assertEquals(20, first.size)
            assertEquals("book-24", first.first().bookId)
            assertEquals(25, repository.observe(1, ProgressKind.READING, 40).first().size)
        }

    @Test fun `storage failure is visible and a later checkpoint can recover`() =
        runBlocking {
            dao.fail = true
            repository.save(entry)
            assertTrue(repository.hasSaveError.value)
            dao.fail = false
            repository.save(entry.copy(position = 70))
            assertFalse(repository.hasSaveError.value)
            assertEquals(70L, repository.get(1, "book", ProgressKind.READING)?.position)
        }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid positions cannot enter local storage`() {
        repository.save(entry.copy(position = -1))
    }

    private class FakeProgressDao : BookProgressDao {
        private val entries = MutableStateFlow(emptyList<BookProgress>())
        var fail = false
        var writeGate: CompletableDeferred<Unit>? = null

        override suspend fun upsert(progress: BookProgress) {
            writeGate?.await()
            check(!fail)
            entries.value = entries.value.filterNot {
                it.userId == progress.userId && it.bookId == progress.bookId && it.kind == progress.kind
            } + progress
        }

        override suspend fun get(
            userId: Long,
            bookId: String,
            kind: ProgressKind,
        ) = entries.value.firstOrNull { it.userId == userId && it.bookId == bookId && it.kind == kind }

        override fun observe(
            userId: Long,
            kind: ProgressKind,
            limit: Int,
        ): Flow<List<BookProgress>> =
            entries.map { rows ->
                rows.filter { it.userId == userId && it.kind == kind }.sortedByDescending { it.updatedAt }.take(limit)
            }
    }
}
