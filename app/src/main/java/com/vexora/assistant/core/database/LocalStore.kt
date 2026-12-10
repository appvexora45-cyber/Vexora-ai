package com.vexora.assistant.core.database

/**
 * Local persistence contract. Room/DataStore implementation baad ke data step mein add hogi.
 */
interface LocalStore {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
    suspend fun remove(key: String)
}
