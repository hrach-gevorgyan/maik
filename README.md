<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png" width="120" alt="maik icon">

# maik.

### An AI assistant that lives in your pocket — and works in airplane mode.

No internet. No account. No cloud. Your phone does the thinking.

[![Build](https://github.com/hrach-gevorgyan/maik/actions/workflows/build.yml/badge.svg)](https://github.com/hrach-gevorgyan/maik/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/hrach-gevorgyan/maik)](https://github.com/hrach-gevorgyan/maik/releases/latest)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-brightgreen)](#requirements)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue)](LICENSE)

**[⬇ Download the APK](https://github.com/hrach-gevorgyan/maik/releases/latest)**

</div>

---

## Why maik

You're on a plane. In a tunnel. Abroad with no data. Hiking out of range. That's
exactly when you need a quick answer — and exactly when every other AI app stops
working.

maik downloads a Google Gemma model once, then runs it **entirely on your phone**.
After that, the network is never used again. Ask anything, any time, anywhere.

> **Honest about what it is.** maik is a small model made to fit in a pocket. It is
> far weaker than ChatGPT, Gemini or Claude, it can be confidently wrong, and nothing
> it says is guaranteed. Check anything that matters. In return: it works with no
> signal, costs nothing to use, and nothing you type ever leaves the phone.

## What it does

| | |
|---|---|
| 💬 **Chat** | Ask anything. Answers stream in word by word. Stop any time and keep what was written. |
| ⚡ **One-tap follow-ups** | After an answer: *Shorter*, *More detail*, or *Translate* — no typing. |
| 📷 **Photos** | Point the camera at a sign, a menu or a label and ask about it. |
| 🎙️ **Voice** | Speak your question; have answers read aloud. |
| 🌍 **Your language** | Write in any language and maik answers in it. |
| 📋 **Copy · Read · Retry** | Right under every answer. Edit any question and ask again. |
| ✂️ **Short or Long** | One switch: quick answers, or full explanations. |
| 🔀 **Switch model per chat** | Tap the model chip at the top of any chat. |
| 💡 **Think** | Tap the bulb before a hard question. Slower, but worked out first. |
| 🔎 **Search** | Across all chats, and inside one. |
| 🗂️ **Your chats** | Search, pin, rename, share, back up to a file and restore. |
| 🚀 **Quick launch** | Home-screen shortcut and Quick Settings tile straight into a new question. |
| 🔋 **Save battery** | Uses fewer cores, and stops if the phone gets too hot. On by default. |
| 🌗 **Light & dark** | Follows your phone. |

## Two models: Smart and Fast

Pick one when you first open the app. You can download both and switch any time.

| | **Smart** | **Fast** |
|---|---|---|
| Model | Gemma 4 E4B | Gemma 4 E2B |
| Download | 3.7 GB, once | 2.6 GB, once |
| Answers | Better | Good for most questions |
| Speed | Slower | Quick |
| Photos | ✓ | ✓ |
| Memory | Needs 8 GB+ (default on 10 GB+ phones) | Any supported phone |

maik picks the right default for your phone. Both models are by Google, run on the
phone with Google's LiteRT-LM engine, and are Apache 2.0 licensed.

## Private by design

- **Nothing you type leaves the phone.** There is no server to send it to.
- **No account, no sign-in, no ads, no analytics, no crash reports.**
- **One network request, ever:** downloading the model from Hugging Face.
- **Chats and photos are kept out of Google's cloud backup.**
- Uninstall maik and everything is gone.

## Install

1. Download the APK from **[Releases](https://github.com/hrach-gevorgyan/maik/releases/latest)**.
2. Open it on your phone (allow "install unknown apps" if asked).
3. Choose **Smart** or **Fast**, tap **Download** — Wi-Fi recommended.
4. Done. Turn on airplane mode and try it.

> **Updating:** releases are currently debug-signed, so uninstall the old version
> before installing a new one (this clears chats — back them up first in Settings).
> [Why, and how this gets fixed.](docs/RELEASING.md#signing)

## Requirements

- Android **8.0** or newer, **64-bit (ARM64)**
- **~3.3 GB** free for Fast, **~4.6 GB** for Smart (the model plus room to prepare it)
- **8 GB RAM** or more for Smart. Fast runs on less.

## How it works

maik runs a `.litertlm` model with **[LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM)**
inside the app itself. A few things that make it work well on a phone:

- **Settings start from the maker's own**, tuned for steadier facts.
- **Smart guesses ahead** with a small built-in helper model, then checks the guess —
  same answers, fewer slow steps.
- **The model is given back when the phone needs memory**, and reloads on your next
  question.
- **Downloads resume** after interruptions and are checksum-verified before use.
- **Chats are saved safely** — a crash mid-save can't wipe your history.

The full story is in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## FAQ

**Is it really offline?** Yes. After the one-time download, turn on airplane mode —
everything keeps working.

**Why not just use ChatGPT?** Use it when you have signal. maik is for when you don't,
or when you'd rather nothing you type goes to a server.

**Why is it slower than online AI?** Your phone is doing the work that a data centre
full of GPUs does for online apps. Fast is quick; Smart takes longer but answers
better.

**Does it drain the battery?** Only while it is answering. Save battery (on by default) limits the load,
and the model is released when maik sits in the background.

**Why not Gemini Nano, which is built into Android?** Google doesn't let third-party
apps use it on most phones, including the Galaxy S24.
[The details.](docs/ARCHITECTURE.md#why-not-gemini-nano)

## For developers

```bash
git clone https://github.com/hrach-gevorgyan/maik.git
cd maik
./gradlew assembleDebug
```

Kotlin, Jetpack Compose, no DI framework, no network library. 100 unit tests, plus a
"golden" test that makes a real model answer on an emulator before every release.

| | |
|---|---|
| [ARCHITECTURE](docs/ARCHITECTURE.md) | How it's built, and why |
| [MODELS](docs/MODELS.md) | The models, their settings, how they're verified |
| [CONTRIBUTING](docs/CONTRIBUTING.md) | Build, test, house style |
| [RELEASING](docs/RELEASING.md) | Versions, tags, signing, CI |
| [TROUBLESHOOTING](docs/TROUBLESHOOTING.md) | When something goes wrong |
| [CHANGELOG](CHANGELOG.md) | What changed, in plain words |

## License

maik is [Apache 2.0](LICENSE). The Gemma 4 models are also Apache 2.0, by Google.

<div align="center">
<sub>

Typeface [Hanken Grotesk](https://github.com/hanken-design/HK-Grotesk), SIL OFL 1.1 ·
Models [Gemma 4 E4B](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm) and
[E2B](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm) via
[litert-community](https://huggingface.co/litert-community)

</sub>
</div>
