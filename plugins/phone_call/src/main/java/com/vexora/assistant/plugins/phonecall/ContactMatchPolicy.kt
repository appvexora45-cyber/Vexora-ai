package com.vexora.assistant.plugins.phonecall

data class ContactMatch(val displayName: String, val number: String)

sealed interface ContactMatchResolution {
    data object NotFound : ContactMatchResolution
    data class Resolved(val contact: ContactMatch) : ContactMatchResolution
    data class Ambiguous(val matches: List<ContactMatch>) : ContactMatchResolution
}

object ContactMatchPolicy {
    private fun normalize(value: String) = value.trim().lowercase().replace(Regex("\\s+"), " ")

    fun matchingCandidates(query: String, candidates: List<ContactMatch>): List<ContactMatch> {
        val exact = candidates.filter { normalize(it.displayName) == normalize(query) }
        val selected = if (exact.isNotEmpty()) exact else candidates.filter { normalize(it.displayName).contains(normalize(query)) }
        return selected.distinctBy { normalize(it.displayName) to it.number.filter(Char::isDigit) }
    }

    fun resolve(query: String, candidates: List<ContactMatch>): ContactMatchResolution {
        val matches = matchingCandidates(query, candidates)
        return when (matches.size) {
            0 -> ContactMatchResolution.NotFound
            1 -> ContactMatchResolution.Resolved(matches.single())
            else -> ContactMatchResolution.Ambiguous(matches)
        }
    }
}
