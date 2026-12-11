# VEXORA branding asset map

This guide maps the four canonical SVG definitions to native Android and Web/PWA entry points. The SVGs at the requested canonical paths are the source of truth; platform-specific copies and wrappers exist only where a platform needs a local asset or native drawable.

| Asset | Purpose | Wired into |
|---|---|---|
| assets/branding/vexora-logo.svg | Full VEXORA AI mark | Android sign-in branding via identical local asset app/src/main/assets/vexora-logo.svg; Web/PWA social preview via web/icons/vexora-logo.svg |
| assets/branding/vexora-launcher-icon.svg | Launcher mark reference | Android adaptive foreground app/src/main/res/drawable/vexora_icon_foreground.xml; adaptive icon declaration app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml |
| assets/branding/vexora-splash-logo.svg | Splash artwork | Android splash via identical local asset app/src/main/assets/vexora-splash-logo.svg and SplashScreen.kt |
| web/icons/vexora.svg | Compact Web/PWA mark | Web favicon, compact header, PWA manifest and service-worker shell cache |

## Screen inventory alignment

- Android Splash: docs/screens/android/SplashScreen.md
- Android sign-in: docs/screens/android/LoginScreen.md
- Android chat header: docs/screens/android/ChatScreen.md
- Android workspace header: docs/screens/android/SidebarScreen.md
- Web/PWA header and command center: docs/screens/web/AssistantScreen.md

The remaining screen specifications retain their existing screen-specific scope. Screens without a full-brand header or startup surface do not need an extra logo instance. Android launcher XML is a native VectorDrawable rendition of the supplied launcher SVG because Android resource XML cannot directly load SVG files. The original SVG remains checked in as the visual source of truth.

The PWA service-worker cache key is versioned with the icon replacement so installed clients fetch the updated artwork.
