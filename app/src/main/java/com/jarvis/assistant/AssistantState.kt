package com.jarvis.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Process-wide state shared by the wake-word service, the assist screen and the agent. */
object AssistantState {
    /** True while a command is being handled; the wake-word loop releases the mic meanwhile. */
    val busy = MutableStateFlow(false)

    private val _status = MutableStateFlow("Idle")
    val status: StateFlow<String> = _status

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log

    fun setStatus(s: String) {
        _status.value = s
    }

    fun log(line: String) {
        _log.value = (_log.value + line).takeLast(200)
    }
}
