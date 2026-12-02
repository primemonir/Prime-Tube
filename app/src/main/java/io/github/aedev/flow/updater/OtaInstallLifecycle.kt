package io.github.aedev.flow.updater

/** Small deterministic state machine so installer outcomes survive UI/process recreation. */
internal object OtaInstallLifecycle {
    enum class State { IDLE, SESSION_CREATED, SUBMITTED, WAITING_FOR_USER, SUCCEEDED, CANCELLED, REJECTED, TIMED_OUT }
    enum class Event { CREATE, COMMIT, USER_CONFIRMATION, SUCCESS, USER_CANCEL, REJECT, TIMEOUT, PROCESS_DEATH }

    fun transition(current: State, event: Event): State = when (event) {
        Event.CREATE -> State.SESSION_CREATED
        Event.COMMIT -> if (current == State.SESSION_CREATED) State.SUBMITTED else current
        Event.USER_CONFIRMATION -> if (current == State.SUBMITTED || current == State.WAITING_FOR_USER) State.WAITING_FOR_USER else current
        Event.SUCCESS -> if (current == State.SUBMITTED || current == State.WAITING_FOR_USER) State.SUCCEEDED else current
        Event.USER_CANCEL -> if (current == State.SUBMITTED || current == State.WAITING_FOR_USER) State.CANCELLED else current
        Event.REJECT -> if (current == State.SUBMITTED || current == State.WAITING_FOR_USER) State.REJECTED else current
        Event.TIMEOUT -> if (current == State.SESSION_CREATED || current == State.SUBMITTED || current == State.WAITING_FOR_USER) State.TIMED_OUT else current
        // PackageInstaller owns the committed session; after process death we resume observing it.
        Event.PROCESS_DEATH -> when (current) {
            State.SESSION_CREATED -> State.REJECTED
            State.SUBMITTED -> State.WAITING_FOR_USER
            else -> current
        }
    }
}
