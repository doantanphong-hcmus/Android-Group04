package com.tangkinhcac.app.feature.community

import com.tangkinhcac.app.data.model.CommunityProfile
import com.tangkinhcac.app.data.repository.BackendCommunityRepository
import com.tangkinhcac.app.data.repository.CommunityError
import com.tangkinhcac.app.data.repository.CommunityResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityFollowViewModelTest {
    private val gateway = FakeCommunityGateway().apply { deferFollow = true }
    private val model = CommunityFollowViewModel(BackendCommunityRepository(gateway))

    @Test fun `follow taps are deduplicated and only server confirmation changes the badge`() {
        model.identify(1)
        model.follow(7) {}
        model.follow(7) {}
        assertEquals(1, gateway.followCalls)
        assertTrue(7L in model.state.value.busy)
        assertNull(model.state.value.following[7])
        gateway.followCallback?.invoke(CommunityResult.Success(CommunityProfile(gateway.author, 33, 2, true)))
        assertTrue(model.state.value.following[7] == true)
        assertTrue(
            model.state.value.busy
                .isEmpty(),
        )
        model.follow(7) {}
        assertEquals(1, gateway.followCalls)
    }

    @Test fun `failed follows can retry without claiming success`() {
        model.identify(1)
        var failure: CommunityResult.Failure? = null
        model.follow(7) { failure = it }
        gateway.followCallback?.invoke(CommunityResult.Failure(CommunityError.NETWORK))
        assertEquals(CommunityError.NETWORK, failure?.reason)
        assertFalse(model.state.value.following[7] == true)
        assertTrue(
            model.state.value.busy
                .isEmpty(),
        )
        model.follow(7) {}
        assertEquals(2, gateway.followCalls)
    }

    @Test fun `self follow and unresolved accounts never call the server`() {
        model.follow(7) {}
        model.identify(7)
        model.follow(7) {}
        assertEquals(0, gateway.followCalls)
    }

    @Test fun `switching accounts ignores the previous accounts pending follow`() {
        model.identify(1)
        model.follow(7) {}
        model.identify(2)
        gateway.followCallback?.invoke(CommunityResult.Success(CommunityProfile(gateway.author, 33, 2, true)))
        assertEquals(2L, model.state.value.userId)
        assertTrue(
            model.state.value.following
                .isEmpty(),
        )
        assertTrue(
            model.state.value.busy
                .isEmpty(),
        )
    }

    @Test fun `server rate limits stop repeated follow requests`() {
        model.identify(1)
        model.follow(7) {}
        gateway.followCallback?.invoke(CommunityResult.Failure(CommunityError.RATE_LIMIT, retryAfterSeconds = 60))
        var failure: CommunityResult.Failure? = null
        model.follow(8) { failure = it }
        assertEquals(1, gateway.followCalls)
        assertEquals(CommunityError.RATE_LIMIT, failure?.reason)
    }
}
