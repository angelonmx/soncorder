package com.angelonmx.soncorder.domain.recorder

import com.angelonmx.soncorder.data.recorder.observers.ControlObserver
import com.angelonmx.soncorder.data.recorder.observers.IncomingCallObserver
import com.angelonmx.soncorder.data.recorder.observers.LowBatteryObserver
import com.angelonmx.soncorder.data.recorder.observers.LowStorageObserver
import com.angelonmx.soncorder.recorder.domain.events.SystemEvent
import com.angelonmx.soncorder.recorder.domain.events.SystemEventObserver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.merge
import javax.inject.Inject

class UnitedSystemEventObserver @Inject constructor(
    val controlObserver: ControlObserver,
    val lowBatteryObserver: LowBatteryObserver,
    val lowStorageObserver: LowStorageObserver,
    val incomingCallObserver: IncomingCallObserver,
) : SystemEventObserver {

    val observers = listOf(
        controlObserver,
        lowBatteryObserver,
        lowStorageObserver,
        incomingCallObserver,
    )

    override val eventsFlow: Flow<SystemEvent>
        get() = observers.map { it.eventsFlow }.merge()

}
