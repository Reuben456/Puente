# Puente

Offline English ⇄ Spanish translator for Android that uses an on-device AI model to turn stiff literal translations into natural ones.

- Translates and detects language fully offline (ML Kit)
- Idiom phrasebook (~110 idioms and slang) so "break a leg" isn't translated word for word
- On-device LLM rewrite (Gemini Nano, or an imported Gemma model via MediaPipe) with casual/formal tone and Latin American or Spain Spanish
- Camera mode: live OCR with translations drawn over the text, plus an AI-polished photo mode

**Built with:** Kotlin · Jetpack Compose · ML Kit · MediaPipe LLM Inference · CameraX

## Build

```
./gradlew assembleRelease
```

Needs JDK 17 and the Android SDK (or open the folder in Android Studio).

For the AI rewrite on devices without Gemini Nano, download `gemma3-1b-it-int4.task` or `gemma-3n-E2B-it-int4.task` from Hugging Face and import it in Setup.
