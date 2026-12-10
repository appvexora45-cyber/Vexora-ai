package com.vexora.assistant.core.navigation

/**
 * App destinations ko yahan define karein; screen implementation app layer mein rahegi.
 * Naya plugin add karne ke liye main navigation ko feature implementation se couple na karein.
 */
sealed interface VexoraDestination {
    data object Assistant : VexoraDestination
    data object Settings : VexoraDestination
}
