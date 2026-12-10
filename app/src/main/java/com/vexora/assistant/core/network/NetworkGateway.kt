package com.vexora.assistant.core.network

/**
 * Network implementation ko UI se alag rakhta hai.
 * Real HTTP client aglay backend step mein inject hoga.
 */
interface NetworkGateway {
    suspend fun get(path: String): String
    suspend fun post(path: String, body: String): String
}
