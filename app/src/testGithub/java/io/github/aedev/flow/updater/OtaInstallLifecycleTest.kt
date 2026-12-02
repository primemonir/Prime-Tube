package io.github.aedev.flow.updater

import org.junit.Assert.assertEquals
import org.junit.Test

class OtaInstallLifecycleTest {
    @Test fun userCanCancelSystemInstaller() {
        val submitted = OtaInstallLifecycle.transition(OtaInstallLifecycle.State.SESSION_CREATED, OtaInstallLifecycle.Event.COMMIT)
        assertEquals(OtaInstallLifecycle.State.CANCELLED, OtaInstallLifecycle.transition(submitted, OtaInstallLifecycle.Event.USER_CANCEL))
    }
    @Test fun installerTimeoutIsTerminal() {
        assertEquals(OtaInstallLifecycle.State.TIMED_OUT, OtaInstallLifecycle.transition(OtaInstallLifecycle.State.WAITING_FOR_USER, OtaInstallLifecycle.Event.TIMEOUT))
        assertEquals(OtaInstallLifecycle.State.TIMED_OUT, OtaInstallLifecycle.transition(OtaInstallLifecycle.State.TIMED_OUT, OtaInstallLifecycle.Event.SUCCESS))
    }
    @Test fun rejectedInstallIsTerminal() {
        assertEquals(OtaInstallLifecycle.State.REJECTED, OtaInstallLifecycle.transition(OtaInstallLifecycle.State.SUBMITTED, OtaInstallLifecycle.Event.REJECT))
    }
    @Test fun processDeathResumesCommittedSession() {
        assertEquals(OtaInstallLifecycle.State.WAITING_FOR_USER, OtaInstallLifecycle.transition(OtaInstallLifecycle.State.SUBMITTED, OtaInstallLifecycle.Event.PROCESS_DEATH))
    }
    @Test fun processDeathBeforeCommitAbandonsUncommittedSession() {
        assertEquals(OtaInstallLifecycle.State.REJECTED, OtaInstallLifecycle.transition(OtaInstallLifecycle.State.SESSION_CREATED, OtaInstallLifecycle.Event.PROCESS_DEATH))
    }
    @Test fun happyPathRequiresUserConfirmationThenSuccess() {
        val waiting = OtaInstallLifecycle.transition(OtaInstallLifecycle.State.SUBMITTED, OtaInstallLifecycle.Event.USER_CONFIRMATION)
        assertEquals(OtaInstallLifecycle.State.SUCCEEDED, OtaInstallLifecycle.transition(waiting, OtaInstallLifecycle.Event.SUCCESS))
    }
}
