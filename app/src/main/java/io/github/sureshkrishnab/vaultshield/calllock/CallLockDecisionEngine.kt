package io.github.sureshkrishnab.vaultshield.calllock

/**
 * Pure Kotlin state machine for Incoming Call Locker.
 * Never intercepts outgoing calls; always dismisses overlay on IDLE or OFFHOOK
 * to prevent stuck overlays or interfering with emergency calls (112/911).
 */
object CallLockDecisionEngine {

    enum class CallAction {
        SHOW_OVERLAY,
        DISMISS_OVERLAY,
        NO_OP
    }

    enum class PhoneCallState {
        IDLE,
        RINGING,
        OFFHOOK
    }

    fun evaluate(
        callLockEnabled: Boolean,
        hasOverlayPermission: Boolean,
        state: PhoneCallState,
        isOverlayCurrentlyShown: Boolean
    ): CallAction {
        return when (state) {
            PhoneCallState.RINGING -> {
                if (callLockEnabled && hasOverlayPermission && !isOverlayCurrentlyShown) {
                    CallAction.SHOW_OVERLAY
                } else {
                    CallAction.NO_OP
                }
            }
            PhoneCallState.IDLE,
            PhoneCallState.OFFHOOK -> {
                if (isOverlayCurrentlyShown) {
                    CallAction.DISMISS_OVERLAY
                } else {
                    CallAction.NO_OP
                }
            }
        }
    }

    fun parseTelephonyState(extraState: String?): PhoneCallState {
        return when (extraState) {
            "RINGING" -> PhoneCallState.RINGING
            "OFFHOOK" -> PhoneCallState.OFFHOOK
            else -> PhoneCallState.IDLE
        }
    }
}
