<p align="center">
  <img src="assets/logo/aszsd_monogram.svg" alt="ASZSD Monogram" width="300" />
</p>

# Remind

> **Device Compatibility:** Built **exclusively for Samsung Galaxy S24**. Not supported or intended for other devices.

> **Location**: `D:\PortfolioHub\Remind`
> **Stack**: Android App
> **Harness**: `harness/` (junction to Shared UI & Motion Harness)

---

## What this is

Remind is a native Android voice-reminder assistant built exclusively for Samsung Galaxy S24. Hold the side power button (as Default Digital Assistant), speak a reminder, and Remind transcribes and rewrites it into a short clear sentence with an extracted exact alarm time. If no time is spoken, it saves the note immediately with a red exclamation mark so it is never lost and offers 1-tap quick times. It supports BYOK cloud Transcriber and Rewrite APIs (OpenAI/Groq or Gemini) with automatic fallback to on-device live streaming speech recognition, a deterministic offline rephraser/time parser, and Android offline TTS confirmations. Scheduled alarms use `AlarmManager.setAlarmClock`, full-screen lock-screen presentation, selectable ringtones, Snooze, and optional silent/vibrate bypass. Note: alarms use credential-encrypted storage (not Direct Boot), so after a phone reboot they reschedule upon first unlock.

## Build / test / run

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
# Device install (requires explicit approval per DEPLOYER.md):
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## Resume from another session

```powershell
D:\PortfolioHub\hub.bat status          # every project, live state + next action
D:\PortfolioHub\hub.bat post -Days 14   # what changed, for the LinkedIn post
```

The agent contract is `AGENTS.md`; task-to-skill routes live in `SKILLS.md` (add `BUGS.md` / `LOOPS.md` when regressions or releases start).
