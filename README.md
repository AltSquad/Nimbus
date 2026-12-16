# Gemini for Android (Material 3 Expressive)

Native Android client for Gemini built with Jetpack Compose, Material 3 Expressive design tokens, and Android 12+ Monet dynamic color.

Нативный Android-клиент для Gemini на базе Jetpack Compose, Material 3 Expressive и динамических цветов Monet (Android 12+).

## Features / Возможности

- **Material 3 Expressive & Monet**: Dynamic color palettes on Android 12+ (`dynamicDarkColorScheme` / `dynamicLightColorScheme`), rich tonal fallback palettes, optional pure black AMOLED dark mode, expressive rounded shapes, and spring-based motion specs.
- **Encrypted Session Storage**: `CookieVault` persists Google session cookies using `EncryptedSharedPreferences` with safe fallback, supporting raw `Cookie` headers, JSON cookie exports (EditThisCookie / Cookie-Editor), and Netscape `cookies.txt`.
- **Local Persistence**: Thread-safe JSON storage for chat sessions and app settings via `kotlinx.serialization`.
- **Network Debug Inspector**: In-memory ring buffer capturing recent requests and responses for diagnostics.

## Tech Stack / Стек

- Kotlin 2.0.21, Coroutines, Kotlinx Serialization
- Jetpack Compose (BOM `2024.12.01`) + Material 3 (`1.3.1`)
- OkHttp 4, Coil Compose, AndroidX Security Crypto, AndroidX WebKit
- Min SDK 26 (Android 8.0), Target & Compile SDK 35 (Android 15)

## Build / Сборка

```bash
gradle assembleDebug --no-daemon
```

APK output path: `app/build/outputs/apk/debug/app-debug.apk`
