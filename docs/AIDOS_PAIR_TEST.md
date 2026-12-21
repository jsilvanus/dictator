# Dictator + Aidos Engine pair test (OnePlus 8)

The acceptance test for the pair: Dictator (`fi.italeino.aidos.dictator`) talking to Aidos Engine
(`fi.italeino.aidos.engine`) on one phone. It covers what no automated test can: the Binder
handshake, the approval notification, the microphone, and real models.

Automated cover, run before you start (no phone needed):

```
cd dictator-kotlin
gradle :dictator-android:testDebugUnitTest --tests '*AidosEnginePairTest*'
```

`AidosEnginePairTest` runs Dictator's `AidosProvider` (chat) and `AidosTranscriber` (the
microphone-free half of `AidosSpeechEngine`, dictation) through the real SDK client against a fake
Engine speaking API v1 over loopback HTTP (`sdk/CONTRACT.md`): approval states, SSE streaming,
token rotation with one silent re-handshake, engine errors, model choice. If this is red, fix it
before spending time on the phone. If it is green and the phone fails, the fault is in what the test
cannot reach (listed above), which narrows the search.

Record for every step: pass or fail, and for a fail the `adb logcat` lines (see "Logs").

## 0. Prerequisites

- OnePlus 8, USB debugging on, `adb devices` lists it.
- Engine APK (`fi.italeino.aidos.engine`), built on Bonum: `cd D:\aidos\engine`, `gradlew :androidapp:assembleDebug` with JBR 21.
- Dictator APK: `cd dictator-kotlin && gradle :dictator-android:assembleDebug`
  (needs the Aidos SDK client: `cd aidos/sdk && gradle :client:publishToMavenLocal`, JDK 17).
- On the phone, in Engine, one chat model (a small GGUF, about 1 GB) and one speech model
  (`whisper-tiny`, or `whisper-small` for Finnish). Models are downloaded inside Engine.
- Quiet room, English and Finnish sentences ready to read.

## 1. Install and first contact

1. `adb install -r <engine>.apk` then `adb install -r dictator-kotlin/dictator-android/build/outputs/apk/debug/dictator-android-debug.apk`.
2. **Open Engine once** and leave it running (its foreground notification should show). Engine's
   handshake service only binds while Engine's process is alive. Pass: Engine's model list shows both models.
3. Open Dictator, then Settings → *Aidos Engine* card → **Check again**.
   Pass: the card says "Approve Dictator in Aidos Engine (Connected Apps)…", and Engine posts **one** notification.
4. Tap Engine's notification (or open Engine → Connected Apps) and **Approve** Dictator.
5. Back in Dictator, **Check again**. Pass: "Aidos Engine is ready." and both model pickers list your models.
   Fail modes: "not installed, or not running" means Engine was not running (step 2);
   "Could not reach Aidos Engine" means the handshake succeeded but the loopback server did not answer within 4 s.

## 2. Chat (AidosProvider)

1. In Settings pick provider **Aidos**, model *Automatic* (`aidos:chat`) or your chat model.
2. Open a document, type a paragraph, open the AI sheet and ask "Summarise this in one sentence."
   Pass: text streams in word by word, no consent dialog (local provider), and a final answer remains.
3. Repeat with a specific model chosen in the picker. Pass: still answers.
4. Ask something long ("Write 300 words about autumn."). Pass: it streams to the end, no crash, Dictator stays responsive.

## 3. Dictation (AidosSpeechEngine)

1. Settings → Dictation engine → **Offline (Aidos Engine)**. Grant the microphone permission when asked.
2. Language English. Tap the mic, say: "Ask not what your country can do for you." Pause about a second.
   Pass: the banner shows "…" while you speak, and after the pause the sentence is inserted at the cursor.
   The first phrase can take several seconds while Engine loads the speech model; later ones are faster.
3. Say three phrases with pauses between them. Pass: they appear in spoken order, none missing or doubled.
4. Language Finnish (`fi-FI`), say "Tämä on testi." Pass: sensible Finnish text. `whisper-tiny` may
   be poor in Finnish; judge Finnish quality with `whisper-small` before calling it a bug.
5. Tap the mic off while a phrase is still being transcribed. Pass: the pending phrase still arrives, then dictation stops.

## 4. Failure paths (these are the product, test them)

| # | Do | Pass |
|---|---|---|
| 4.1 | In Engine → Connected Apps **revoke** Dictator, then ask the AI a question | Actionable message ("Allow it under Connected Apps"); **no** request goes to a cloud provider |
| 4.2 | Re-approve in Engine, ask again | Works without restarting Dictator (one silent re-handshake) |
| 4.3 | Force-stop Engine (`adb shell am force-stop fi.italeino.aidos.engine`), ask the AI | "not installed, or not running… Open Aidos Engine once" |
| 4.4 | Open Engine, wait, ask again | Works; the token and port changed, Dictator recovered by itself |
| 4.5 | Unload or delete the speech model in Engine, start Aidos dictation | "Aidos Engine has no speech model installed" |
| 4.6 | Airplane mode on, run steps 2 and 3 | Both still work (everything is loopback) |
| 4.7 | Start dictation with the mic permission denied | A clear message, no crash |

## 5. Logs

```
adb logcat -c
adb logcat -v time Napier:V AidosEngine:V ActivityManager:I *:S
```

Useful to attach for a fail: the Engine handshake lines, any `401`, and the `AudioRecord` lines for dictation.
Engine's own request log is on its Connected Apps screen (requests per app, SDK and API version).

## 6. Report

For each numbered step: pass or fail, device build number, Engine build, Dictator build, models used.
For each fail open an issue in jsilvanus/dictator (or jsilvanus/aidos if Engine misbehaved) and link it here.
Case 9 of Aidos's `docs/android-fgs-device-test.md` (second app, pending, approve, revoke → 401) is the
same trust flow as steps 1 and 4.1, so run it once and record in both places.
