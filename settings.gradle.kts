pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "VEXORA"
include(":app", ":core:plugin-api", ":plugins:torch", ":plugins:security", ":plugins:device-actions", ":plugins:phone_call", ":plugins:sms", ":plugins:app_launcher", ":plugins:accessibility", ":plugins:device_control", ":plugins:local_notes_vault", ":plugins:low_data_web_fetcher")
