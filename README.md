<h1 align="center">
  <img src="docs/icon.png" width="128" alt=""><br>
  FreeKey Dictation
</h1>

<p align="center">Dictation for <a href="https://github.com/freekey-keyboard/freekey">FreeKey</a>. You speak, it writes, without Internet.<br>Now available for Italian.</p>

<p align="center"><a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22org.freekey.dictation.it%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Ffreekey-keyboard%2Ffreekey-dictation%22%2C%22author%22%3A%22Revdep%22%2C%22name%22%3A%22FreeKey%20Dictation%22%7D"><img alt="Get it on Obtainium" src="docs/badge_obtainium.png" height="36"></a></p>

It is currently in **beta**, for Android 9 and later on arm64; see [Releases](../../releases) for the latest version.

## Features

- **Dictation**: press the microphone on FreeKey and speak.
- **Live text**: the words appear while you speak.
- **Inside FreeKey**: no app to open, everything is in the settings of the keyboard.

## Privacy

No Internet, no recordings. It is a separate app so that only this one can use the microphone.

## Build

JDK 17 and Android SDK 35: `./fetch-model.sh`, then `./gradlew assembleRelease`. FreeKey talks to it only if both are
signed with the same key.

The libraries in `app/src/main/jniLibs` are sherpa-onnx (commit 46cd86d) built by its `build-android-arm64-v8a.sh` with
`SHERPA_ONNX_ANDROID_PLATFORM=android-28` and `patches/cohere-from-assets.patch`. How the two apps talk is in
[CONTRACT.md](CONTRACT.md).

## Credits

- Model: [Cohere Transcribe 2.0 Nano](https://huggingface.co/csukuangfj/sherpa-onnx-cohere-transcribe-2.0-nano-int8) by Cohere (Apache 2.0)
- Engine: [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) by k2-fsa (Apache 2.0)
- Runtime: [ONNX Runtime](https://github.com/microsoft/onnxruntime) by Microsoft (MIT)
- Badge: [Obtainium](https://github.com/ImranR98/Obtainium) (GPL-3.0)
- Other libraries: [licenses](app/src/main/assets/licenses)

License: [GPL-3.0](LICENSE)
