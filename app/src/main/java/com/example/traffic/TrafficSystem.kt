package com.example.traffic

/** Contract reserved for Phase 3 urban AI traffic simulation. */
interface TrafficSystem {
    fun update(dt: Float)
    fun reset()
}
