package com.angelonmx.soncorder.recorder.domain.events

import kotlinx.coroutines.flow.Flow

interface SystemEventObserver {

    val eventsFlow: Flow<SystemEvent>

}
