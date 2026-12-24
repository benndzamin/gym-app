package com.benndzamin.gymapp.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class GymAccessTest {
    private fun screen(state: AccountState) = state.homeScreen()

    @Test
    fun newPersonHasNoGymUntilPayment() {
        assertEquals(HomeScreen.NO_GYM, screen(AccountState()))
        assertEquals(HomeScreen.MEMBER, screen(AccountState(homeGymStatus = GymStatus.ACTIVE)))
    }

    @Test
    fun ownerWaitsForApproval() {
        assertEquals(HomeScreen.REQUEST_PENDING, screen(AccountState(requestStatus = RequestStatus.PENDING)))
        assertEquals(HomeScreen.REQUEST_REJECTED, screen(AccountState(requestStatus = RequestStatus.REJECTED)))
        assertEquals(
            HomeScreen.OWNER,
            screen(AccountState(staffRole = StaffRole.OWNER, staffGymStatus = GymStatus.ACTIVE, requestStatus = RequestStatus.APPROVED)),
        )
    }

    @Test
    fun workComesBeforeMembership() {
        val state = AccountState(staffRole = StaffRole.WORKER, staffGymStatus = GymStatus.ACTIVE, homeGymStatus = GymStatus.ACTIVE)
        assertEquals(HomeScreen.WORKER, screen(state))
    }

    @Test
    fun blockedGymAndAccount() {
        assertEquals(HomeScreen.GYM_BLOCKED, screen(AccountState(homeGymStatus = GymStatus.BLOCKED)))
        assertEquals(HomeScreen.GYM_BLOCKED, screen(AccountState(staffRole = StaffRole.OWNER, staffGymStatus = GymStatus.BLOCKED)))
        assertEquals(HomeScreen.ACCOUNT_BLOCKED, screen(AccountState(isBlocked = true, homeGymStatus = GymStatus.ACTIVE)))
        assertEquals(GymStatus.BLOCKED, GymStatus.fromKey(null))
    }

    @Test
    fun membershipContinuesFromCurrentEnd() {
        val day = 24L * 60 * 60 * 1000
        assertEquals(100 * day..130 * day, membershipPeriod(100 * day, null, 30))
        assertEquals(100 * day..130 * day, membershipPeriod(100 * day, 80 * day, 30))
        assertEquals(110 * day..140 * day, membershipPeriod(100 * day, 110 * day, 30))
    }
}
