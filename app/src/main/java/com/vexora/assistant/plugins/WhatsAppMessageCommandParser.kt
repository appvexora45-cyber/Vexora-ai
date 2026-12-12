package com.vexora.assistant.plugins

/** A voice/typed request to compose and send a WhatsApp message through the visible UI. */
data class WhatsAppMessageRequest(val recipient: String, val message: String)

object WhatsAppMessageCommandParser {
    private val natural = Regex(
        """(?i)^\s*(?:please\s+)?(?:whatsapp(?:\s+(?:par|pe))?\s+)?(.+?)\s+ko\s+(.+?)\s+message\s+(?:bhejo|bhej(?:\s+do|\s+dena)?|send(?:\s+it)?|kar(?:\s+do|\s+dena)?|likh(?:\s+do)?)\s*[.!?]*$"""
    )
    private val labelled = Regex(
        """(?i)^\s*(?:whatsapp(?:\s+(?:par|pe))?\s+)?(.+?)\s+ko\s+(?:message|msg)\s+(?:bhejo|bhej(?:\s+do|\s+dena)?|send|kar(?:\s+do|\s+dena)?)\s*[:,-]\s*(.+?)\s*[.!?]*$"""
    )
    private val english = Regex(
        """(?i)^\s*(?:send|whatsapp)\s+(?:a\s+)?message\s+to\s+(.+?)\s*[:,-]\s*(.+?)\s*[.!?]*$"""
    )

    fun parse(raw: String): WhatsAppMessageRequest? {
        val value = raw.trim()
        val match = natural.matchEntire(value) ?: labelled.matchEntire(value) ?: english.matchEntire(value) ?: return null
        val recipient = match.groupValues[1].trim()
        val message = match.groupValues[2].trim()
        if (recipient.isBlank() || message.isBlank()) return null
        if (recipient.length > 100 || message.length > 2000) return null
        if (recipient.any { it == '\n' || it == '\r' }) return null
        return WhatsAppMessageRequest(recipient, message)
    }
}
