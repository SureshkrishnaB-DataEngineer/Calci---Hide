package io.github.sureshkrishnab.vaultshield.calllock

import org.junit.Assert.assertEquals
import org.junit.Test

class CallLockDecisionEngineTest {

    @Test
    fun ringingWithPermissions_showsOverlay() {
        assertEquals(
            CallLockDecisionEngine.CallAction.SHOW_OVERLAY,
            CallLockDecisionEngine.evaluate(
                callLockEnabled = true,
                hasOverlayPermission = true,
                state = CallLockDecisionEngine.PhoneCallState.RINGING,
                isOverlayCurrentlyShown = false
            )
        )
    }

    @Test
    fun ringingWithoutOverlayPermissionOrDisabled_noOp() {
        assertEquals(
            CallLockDecisionEngine.CallAction.NO_OP,
            CallLockDecisionEngine.evaluate(
                callLockEnabled = true,
                hasOverlayPermission = false,
                state = CallLockDecisionEngine.PhoneCallState.RINGING,
                isOverlayCurrentlyShown = false
            )
        )
        assertEquals(
            CallLockDecisionEngine.CallAction.NO_OP,
            CallLockDecisionEngine.evaluate(
                callLockEnabled = false,
                hasOverlayPermission = true,
                state = CallLockDecisionEngine.PhoneCallState.RINGING,
                isOverlayCurrentlyShown = false
            )
        )
    }

    @Test
    fun idleAndOffhook_alwaysDismissVisibleOverlay() {
        assertEquals(
            CallLockDecisionEngine.CallAction.DISMISS_OVERLAY,
            CallLockDecisionEngine.evaluate(
                callLockEnabled = true,
                hasOverlayPermission = true,
                state = CallLockDecisionEngine.PhoneCallState.IDLE,
                isOverlayCurrentlyShown = true
            )
        )
        assertEquals(
            CallLockDecisionEngine.CallAction.DISMISS_OVERLAY,
            CallLockDecisionEngine.evaluate(
                callLockEnabled = true,
                hasOverlayPermission = true,
                state = CallLockDecisionEngine.PhoneCallState.OFFHOOK,
                isOverlayCurrentlyShown = true
            )
        )
    }

    @Test
    fun parseTelephonyState_mapsSafelyToIdleOnUnknown() {
        assertEquals(
            CallLockDecisionEngine.PhoneCallState.RINGING,
            CallLockDecisionEngine.parseTelephonyState("RINGING")
        )
        assertEquals(
            CallLockDecisionEngine.PhoneCallState.OFFHOOK,
            CallLockDecisionEngine.parseTelephonyState("OFFHOOK")
        )
        assertEquals(
            CallLockDecisionEngine.PhoneCallState.IDLE,
            CallLockDecisionEngine.parseTelephonyState(null)
        )
    }
}
