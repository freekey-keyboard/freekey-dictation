# Contract between FreeKey and FreeKey Dictation

FreeKey binds the service `org.freekey.dictation.Listen` with `BIND_AUTO_CREATE | BIND_INCLUDE_CAPABILITIES`. It binds only while the keyboard is shown, so the service may use the microphone. Both sides check that the other app is signed with the same key.

Messages are `Message`s through a `Messenger`, and `arg1` is the request id. Replies to an earlier request are ignored.

| From | `what` | Meaning |
|---|---|---|
| FreeKey | 1 START | Start listening; `replyTo` receives the answers |
| FreeKey | 2 STOP | Stop listening and write the last phrase |
| FreeKey | 3 CANCEL | Stop listening and write nothing more |
| Dictation | 12 PART | `text`: the phrase being said, so far; it replaces the previous PART |
| Dictation | 13 SEGMENT | `text`: a phrase ended by a pause, written for good. With no `text`, keep the last PART |
| Dictation | 10 TEXT | `text`: the last phrase; the request is over |
| Dictation | 11 FAILED | The microphone or the model failed; the request is over |

After 20 s of silence the service ends the request as if STOP had arrived.

The service is exported without a permission, because FreeKey holds none. Another app may bind it: it gets no answers, but while bound it keeps the process, and a loaded model, in memory.

FreeKey also checks that answers come from FreeKey Dictation's uid. A request that is answered neither TEXT nor FAILED within 60 s after STOP is treated as FAILED.

The activity `org.freekey.dictation.Ask` draws nothing. It asks for the microphone, or, with the boolean extra `uninstall`, asks the system to remove the app. From Android 14 it answers only callers that share their identity and are signed with the same key.

FreeKey reads the credits from the assets: `licenses/credits.txt` has one line per part (name, a tab, then a file name), and `licenses/<file name>.txt` holds that part's licence.
