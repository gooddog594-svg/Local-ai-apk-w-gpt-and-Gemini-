# Local AI w GPT and Gemini
Phase 1 development preview. Kotlin/Compose UI, SQLite WAL message storage, draft persistence, provider labels and device RAM display. Provider selection does not invoke AI. No cloud traffic is implemented.

Build with JDK 17, Android SDK 35 and Gradle 8.9: `gradle :app:assembleDebug`. Alternatively push to GitHub and run Android build under Actions. No Gradle wrapper is included yet. Debug APK is not a production release.

Status: source authored, compilation and device testing not performed. Next: verify build, add persistence tests, integrate ARM64 llama.cpp, model import and memory pressure handling. Cloud providers, GitHub in-app integration, plugins and full crash recovery remain unimplemented. See SPEC.txt for requirements.
