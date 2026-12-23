package io.github.sureshkrishnab.vaultshield.apphide

/**
 * Pure Kotlin state advisor for the 3-step guided App Hiding setup wizard (v1.3.0).
 * Keeps UX progression, reboot-restart detection, and Android 15+ Private Space
 * availability 100% unit-testable on the JVM without Android dependencies.
 */
enum class SetupStepState {
    COMPLETE,
    CURRENT,
    PENDING
}

data class HideSetupSnapshot(
    val installStep: SetupStepState,
    val startStep: SetupStepState,
    val permissionStep: SetupStepState,
    val isReady: Boolean,
    val isPostRebootRestart: Boolean,
    val supportsNativePrivateSpace: Boolean,
    val currentStepNumber: Int,
    val completedStepsCount: Int
)

object AppHideSetupAdvisor {
    const val ANDROID_PRIVATE_SPACE_MIN_SDK = 35

    fun compute(
        status: ShizukuStatus,
        wasPreviouslyReady: Boolean,
        androidSdkInt: Int
    ): HideSetupSnapshot {
        val supportsPrivateSpace = androidSdkInt >= ANDROID_PRIVATE_SPACE_MIN_SDK
        return when (status) {
            ShizukuStatus.NOT_INSTALLED -> HideSetupSnapshot(
                installStep = SetupStepState.CURRENT,
                startStep = SetupStepState.PENDING,
                permissionStep = SetupStepState.PENDING,
                isReady = false,
                isPostRebootRestart = false,
                supportsNativePrivateSpace = supportsPrivateSpace,
                currentStepNumber = 1,
                completedStepsCount = 0
            )
            ShizukuStatus.NOT_RUNNING -> HideSetupSnapshot(
                installStep = SetupStepState.COMPLETE,
                startStep = SetupStepState.CURRENT,
                permissionStep = SetupStepState.PENDING,
                isReady = false,
                isPostRebootRestart = wasPreviouslyReady,
                supportsNativePrivateSpace = supportsPrivateSpace,
                currentStepNumber = 2,
                completedStepsCount = 1
            )
            ShizukuStatus.PERMISSION_REQUIRED -> HideSetupSnapshot(
                installStep = SetupStepState.COMPLETE,
                startStep = SetupStepState.COMPLETE,
                permissionStep = SetupStepState.CURRENT,
                isReady = false,
                isPostRebootRestart = false,
                supportsNativePrivateSpace = supportsPrivateSpace,
                currentStepNumber = 3,
                completedStepsCount = 2
            )
            ShizukuStatus.READY -> HideSetupSnapshot(
                installStep = SetupStepState.COMPLETE,
                startStep = SetupStepState.COMPLETE,
                permissionStep = SetupStepState.COMPLETE,
                isReady = true,
                isPostRebootRestart = false,
                supportsNativePrivateSpace = supportsPrivateSpace,
                currentStepNumber = 3,
                completedStepsCount = 3
            )
        }
    }
}
