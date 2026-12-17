package com.tangkinhcac.app.feature.profile

import com.tangkinhcac.app.data.model.UserAccount
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.ProfileImageKind
import com.tangkinhcac.app.data.repository.ProfileImageRepository
import com.tangkinhcac.app.data.repository.ProfileImageUpload
import com.tangkinhcac.app.feature.community.CommunityTestAuth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileViewModelTest {
    private val original =
        UserAccount(
            7,
            "Reader",
            "reader",
            "1990-01-01",
            "0900000000",
            "reader@test.example",
            "reader",
            false,
            avatarUrl = "https://example.test/old-avatar",
            coverUrl = "https://example.test/old-cover",
        )
    private val updated =
        original.copy(
            avatarUrl = "https://example.test/new-avatar",
            coverUrl = "https://example.test/new-cover",
        )
    private val auth = DeferredAuth()
    private val images = FakeImages()
    private val model = ProfileViewModel(auth, images)

    @Test fun `selection is only a preview and confirmation sends a single upload of the chosen kind`() {
        assertFalse(model.beginUpload())
        model.choose(ProfileImageKind.COVER)
        model.select("content://photos/cover")
        assertEquals(0, images.calls)
        assertTrue(model.beginUpload())
        assertFalse(model.beginUpload())
        model.upload(ProfileImageUpload(byteArrayOf(1), "image/png"))
        model.upload(ProfileImageUpload(byteArrayOf(1), "image/png"))
        model.choose(ProfileImageKind.AVATAR)
        assertEquals(1, images.calls)
        assertEquals(ProfileImageKind.COVER, images.kind)
        assertTrue(model.state.value.isUploading)
    }

    @Test fun `success adopts server URLs and failure retains the old user and selected photo`() {
        model.load()
        auth.done?.invoke(AuthRepository.CurrentUserResult.Success(original))
        model.select("content://photos/avatar")
        assertTrue(model.beginUpload())
        model.upload(ProfileImageUpload(byteArrayOf(1), "image/png"))
        images.done?.invoke(ProfileImageRepository.Result.Failure(ProfileImageRepository.Error.NETWORK))
        assertEquals(original, model.state.value.user)
        assertEquals("content://photos/avatar", model.state.value.selectedUri)
        assertEquals(0, model.state.value.uploadVersion)
        assertTrue(model.beginUpload())
        model.upload(ProfileImageUpload(byteArrayOf(1), "image/png"))
        images.done?.invoke(ProfileImageRepository.Result.Success(updated))
        assertEquals(updated, model.state.value.user)
        assertEquals(null, model.state.value.selectedUri)
        assertEquals(1, model.state.value.uploadVersion)
        assertFalse(model.state.value.isUploading)
    }

    @Test fun `late user reads cannot overwrite a successful upload`() {
        model.load()
        model.select("content://photos/avatar")
        model.beginUpload()
        model.upload(ProfileImageUpload(byteArrayOf(1), "image/png"))
        images.done?.invoke(ProfileImageRepository.Result.Success(updated))
        auth.done?.invoke(AuthRepository.CurrentUserResult.Success(original))
        assertEquals(updated, model.state.value.user)
    }

    @Test fun `rate limited uploads retain selection and block immediate retries`() {
        model.select("content://photos/avatar")
        model.beginUpload()
        model.upload(ProfileImageUpload(byteArrayOf(1), "image/png"))
        images.done?.invoke(ProfileImageRepository.Result.Failure(ProfileImageRepository.Error.RATE_LIMITED, 60))
        model.select("content://photos/another-avatar")
        assertFalse(model.beginUpload())
        assertEquals(ProfileImageRepository.Error.RATE_LIMITED, model.state.value.error)
        assertEquals("content://photos/another-avatar", model.state.value.selectedUri)
        assertEquals(1, images.calls)
    }

    @Test fun `invalid files and cancelled preparation can be retried without losing selection`() {
        model.select("content://photos/avatar")
        model.beginUpload()
        model.invalidImage()
        assertEquals(ProfileImageRepository.Error.INVALID_IMAGE, model.state.value.error)
        assertTrue(model.beginUpload())
        model.cancelPreparation()
        assertFalse(model.state.value.isUploading)
        assertEquals("content://photos/avatar", model.state.value.selectedUri)
        assertEquals(0, images.calls)
    }

    @Test fun `invalid image links refresh user data once per URL without looping`() {
        model.refreshImage("https://example.test/old-avatar")
        auth.done?.invoke(AuthRepository.CurrentUserResult.Success(original))
        repeat(5) { model.refreshImage("https://example.test/old-avatar") }
        assertEquals(1, auth.calls)
        model.refreshImage("https://example.test/new-avatar")
        assertEquals(2, auth.calls)
    }

    private class DeferredAuth : AuthRepository by CommunityTestAuth() {
        var calls = 0
        var done: ((AuthRepository.CurrentUserResult) -> Unit)? = null

        override fun getCurrentUser(onResult: (AuthRepository.CurrentUserResult) -> Unit) {
            calls++
            done = onResult
        }
    }

    private class FakeImages : ProfileImageRepository {
        var calls = 0
        var kind: ProfileImageKind? = null
        var done: ((ProfileImageRepository.Result) -> Unit)? = null

        override fun upload(
            kind: ProfileImageKind,
            image: ProfileImageUpload,
            done: (ProfileImageRepository.Result) -> Unit,
        ) {
            calls++
            this.kind = kind
            this.done = done
        }

        override suspend fun image(url: String): ByteArray = byteArrayOf()
    }
}
