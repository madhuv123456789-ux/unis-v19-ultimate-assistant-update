package com.unis.assistant

enum class AssistantState { 
    IDLE, WAKE_DETECTED, OVERLAY_SHOWN, LISTENING, PROCESSING, EXECUTING, SPEAKING, ERROR, STOPPED,
    INCOMING_CALL, ANNOUNCING_CALLER, CALL_LISTENING, CALL_PROCESSING, CALL_ACTIVE, CALL_ENDED 
}
interface StateChangeListener { fun onAssistantStateChanged(oldState: AssistantState, newState: AssistantState) }
object AssistantStateManager {
    private val listeners = mutableSetOf<StateChangeListener>()
    @Volatile private var currentState = AssistantState.IDLE
    @JvmStatic fun getState(): AssistantState = currentState
    @JvmStatic @Synchronized fun addListener(listener: StateChangeListener) { listeners.add(listener) }
    @JvmStatic @Synchronized fun removeListener(listener: StateChangeListener) { listeners.remove(listener) }
    @JvmStatic @Synchronized fun updateState(newState: AssistantState) {
        if (currentState == newState) return
        val old = currentState; currentState = newState
        listeners.toList().forEach { try { it.onAssistantStateChanged(old, newState) } catch (_: Exception) {} }
    }
}
