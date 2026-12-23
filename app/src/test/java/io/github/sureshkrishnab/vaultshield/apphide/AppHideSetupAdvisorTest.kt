package io.github.sureshkrishnab.vaultshield.apphide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppHideSetupAdvisorTest {

    @Test
    fun compute_notInstalled_startsOnStep1() {
        val snap = AppHideSetupAdvisor.compute(
            status = ShizukuStatus.NOT_INSTALLED,
            wasPreviouslyReady = false,
            androidSdkInt = 34
        )
        assertEquals(SetupStepState.CURRENT, snap.installStep)
        assertEquals(SetupStepState.PENDING, snap.startStep)
        assertEquals(SetupStepState.PENDING, snap.permissionStep)
        assertEquals(0, snap.completedStepsCount)
        assertEquals(1, snap.currentStepNumber)
        assertFalse(snap.isReady)
        assertFalse(snap.isPostRebootRestart)
        assertFalse(snap.supportsNativePrivateSpace)
    }

    @Test
    fun compute_notRunning_detectsFreshVsPostRebootAndAndroid15() {
        val fresh = AppHideSetupAdvisor.compute(
            status = ShizukuStatus.NOT_RUNNING,
            wasPreviouslyReady = false,
            androidSdkInt = 35
        )
        assertEquals(SetupStepState.COMPLETE, fresh.installStep)
        assertEquals(SetupStepState.CURRENT, fresh.startStep)
        assertEquals(SetupStepState.PENDING, fresh.permissionStep)
        assertEquals(1, fresh.completedStepsCount)
        assertFalse(fresh.isPostRebootRestart)
        assertTrue(fresh.supportsNativePrivateSpace)

        val rebooted = AppHideSetupAdvisor.compute(
            status = ShizukuStatus.NOT_RUNNING,
            wasPreviouslyReady = true,
            androidSdkInt = 35
        )
        assertTrue(rebooted.isPostRebootRestart)
        assertTrue(rebooted.supportsNativePrivateSpace)
    }

    @Test
    fun compute_permissionRequired_showsStep3Current() {
        val snap = AppHideSetupAdvisor.compute(
            status = ShizukuStatus.PERMISSION_REQUIRED,
            wasPreviouslyReady = false,
            androidSdkInt = 36
        )
        assertEquals(SetupStepState.COMPLETE, snap.installStep)
        assertEquals(SetupStepState.COMPLETE, snap.startStep)
        assertEquals(SetupStepState.CURRENT, snap.permissionStep)
        assertEquals(2, snap.completedStepsCount)
        assertEquals(3, snap.currentStepNumber)
        assertFalse(snap.isReady)
    }

    @Test
    fun compute_ready_marksAllComplete() {
        val snap = AppHideSetupAdvisor.compute(
            status = ShizukuStatus.READY,
            wasPreviouslyReady = true,
            androidSdkInt = 33
        )
        assertEquals(SetupStepState.COMPLETE, snap.installStep)
        assertEquals(SetupStepState.COMPLETE, snap.startStep)
        assertEquals(SetupStepState.COMPLETE, snap.permissionStep)
        assertEquals(3, snap.completedStepsCount)
        assertTrue(snap.isReady)
        assertFalse(snap.isPostRebootRestart)
        assertFalse(snap.supportsNativePrivateSpace)
    }
}
