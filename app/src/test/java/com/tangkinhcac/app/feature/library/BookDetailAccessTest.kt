package com.tangkinhcac.app.feature.library

import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.UserAccount
import com.tangkinhcac.app.data.repository.AuthRepository.CurrentUserResult
import com.tangkinhcac.app.data.repository.AuthRepository.SessionFailureReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookDetailAccessTest {
    private fun member(isVip: Boolean) =
        UserAccount(
            id = 4L,
            fullName = "VIP Member",
            username = "vipmember",
            birthDate = "1990-01-01",
            phoneNumber = "+84900000011",
            email = "vip@example.test",
            role = "reader",
            isVip = isVip,
        )

    @Test
    fun `only vip members open vip books`() {
        assertNull(vipAccessMessage(CurrentUserResult.Success(member(isVip = true))))
        assertEquals(
            R.string.book_detail_vip_required,
            vipAccessMessage(CurrentUserResult.Success(member(isVip = false))),
        )
    }

    @Test
    fun `expired session or failed check never opens a vip book`() {
        assertEquals(R.string.book_detail_sign_in_required, vipAccessMessage(CurrentUserResult.Unauthenticated))
        assertEquals(
            R.string.book_detail_access_check_failed,
            vipAccessMessage(CurrentUserResult.Failure(SessionFailureReason.NETWORK)),
        )
    }
}
