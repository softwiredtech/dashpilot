package com.softwiredtech.dashpilot.datasource

import com.softwiredtech.dashpilot.datamodel.dash.CanMessageRef

interface CanSignalSource {
    fun setAppCanMessages(messages: List<CanMessageRef>)
    // NaN when the message was not declared or no frame carrying the signal has arrived.
    fun getCanSignal(message: String, signal: String): Double
}
