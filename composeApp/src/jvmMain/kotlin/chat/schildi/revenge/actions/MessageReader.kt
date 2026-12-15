package chat.schildi.revenge.actions

import kotlinx.coroutines.flow.StateFlow

internal interface MessageReader {
    val reading: StateFlow<Boolean>
    fun read(body: String)
    fun stop()
}

internal expect fun messageReader(): MessageReader?
