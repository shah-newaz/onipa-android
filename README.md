<div align="center">

> 🙏 **Onipa is based on [GPT Mobile](https://github.com/taewan-p/gpt_mobile) by [Taewan Park](https://github.com/Taewan-P) and its contributors.**
> A huge thank you for building such a great app and sharing it as open source! 🎉💚🚀

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="./images/logo-dark.png">
  <img width="200" height="200" alt="Onipa logo" src="./images/logo.png">
</picture>

# Onipa

## Multi-provider AI chat, image generation and optional on-device agents for Android.

<p>
  <img alt="Platform: Android 12+" src="https://img.shields.io/badge/Platform-Android%2012%2B-006A6A.svg"/>
  <img alt="100% Kotlin" src="https://img.shields.io/badge/Kotlin-100%25-4B0082.svg"/>
  <a href="./LICENSE"><img alt="License: Source-Available" src="https://img.shields.io/badge/License-Source--Available-FFA90A.svg"/></a>
</p>

</div>

## Screenshots

<div align="center">

<img alt="Onipa start screen, a chat, the PIN lock and dark mode" src="./images/screenshots.webp">

</div>

## Features

### 💬 Chat

- **Chat with multiple models at once** and compare their answers to the same question
- Replies stream in live, with Markdown, highlighted code blocks, and math formulas
- Attach images to a message, including several at once, for models that can see
- Edit your messages and the replies, retry an answer, and step through its earlier revisions
- Follow a model's reasoning in a collapsible thinking section
- Copy a reply, select part of it, or copy a single code block
- Search, rename, duplicate and delete chats, and export a chat as Markdown
- AI-generated chat titles on devices that support AICore (beta)
- Choose a different model per provider for a single chat
- Terminal-style **Up/Down sent message history** in the composer (configurable limit in Settings, default 10, with toggle and clear option)

### 🔌 Providers

- Uses the official API of each platform
- Supported platforms:
  - OpenAI GPT
  - Anthropic Claude
  - Google Gemini
  - Groq
  - Mistral
  - OpenRouter
  - Ollama
  - Any other OpenAI-compatible endpoint
  - Local models that run on the phone
- Custom API URLs and custom models are supported
- Set up several profiles for the same platform, each with its own key, model and settings
- Customize the system prompt, temperature, top p (nucleus sampling) and timeout. Set the timeout to 0 to turn it off.
- Turn on extended thinking and choose the thinking effort, per profile or per chat
- Adjust Gemini's safety settings

### 🎨 Image generation

- Shows images generated through the OpenAI Responses API directly in the chat, including several images and text in one reply
- Attach one or more reference images to guide the result
- Open an image in full screen, zoom in to its full resolution, and save it to your gallery
- Supports PNG, JPEG and WebP
- Generated images are stored on the phone with the chat

### 📱 Local models

- Download a model from the built-in catalog and chat with it on the phone, with no API key or network needed
- Runs on the NPU, GPU or CPU with [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM). Auto picks the best one your device and model support.
- Customize top-k, max tokens and the accelerator
- See download progress and storage use, with warnings for low memory and metered connections
- Download gated models from Hugging Face with an access token

### 🛠️ Optional agent tools per provider profile

- Native tool calling with OpenAI, OpenAI-compatible/Groq, Anthropic, and Gemini
- Firecrawl, Perplexity, or Exa web search and hardened URL reading
- MCP Streamable HTTP servers with public, bearer, or OAuth authentication
- Parallel runs, persistent traces, cancellation, and foreground progress
- Runs continue while you leave the chat, and a notification tells you when they finish
- Connected tools stay off until you assign them to a profile

### 🧠 Long conversations

- Compacts a long conversation so it keeps fitting in the model's context window, automatically or when you ask
- Detects the context window where possible, or lets you enter it
- Resumable replies can continue after a connection drop when you use the official OpenAI API

### 🌐 Private isolated browser

- Built-in **Browser** button right above **New Chat** on the home screen
- Uses an isolated embedded `WebView` that **never shares history, cookies, or sessions** with system browsers
- Starts on a blank page (`about:blank`) with a Material 3 pill address bar and bottom navigation toolbar
- **Private in-memory tabs**: open, switch, and close tabs (or close all) from the tab counter badge; tabs are cleared when closed or leaving the browser
- **Long-press context menu** for images and links: open, **open in new private tab**, **save image (encrypted)**, and copy URL
- **Private browsing history** sheet: view, jump to, delete individual entries, or **Clear all** (permanently deletes URL history, cookies, site storage, and cache)

### 🗂️ Encrypted private file manager

- Built-in **File Manager** button right above **New Chat** on the home screen
- Downloads from Onipa's browser are encrypted with **AES-256-GCM** using an **Android Keystore** key and saved inside private app storage (`filesDir/private_downloads/`), with encrypted index metadata — invisible to Android file managers and `MediaStore`
- Supports **all file types** with original filenames preserved, proper extensions from `Content-Type`, and automatic duplicate numbering (`name(1).ext`, `name(2).ext`, ...)
- **List view by default** with a **grid/thumbnail toggle** (image thumbnails for images only; file-type icons for everything else)
- **Permanent delete only** (no trash), per file or all at once
- The chat attachment button opens **Onipa Private Files** by default, with a **Browse system** option to launch the standard Android file picker

### 🔒 Privacy and security

- Chat history is **only saved locally**
- **PIN lock**: protect the app with its own 4-digit PIN, asked for every time you open or return to it, or after 30 seconds of inactivity
  - The lock screen hides everything, while replies and downloads keep running in the background
  - Repeated wrong PINs are slowed down
  - A forgotten PIN can't be recovered. The only way back in is to clear the app's storage or reinstall it, which deletes your chats.
- Credentials are encrypted with Android Keystore and excluded from backup/export
- During chats, requests go only to selected model providers and assigned tools. Opening a profile's Tools dialog may contact every saved MCP server for discovery and may include its bearer or OAuth credential.

### ✨ Design

- [Material You](https://m3.material.io/) style UI, Icons
  - **Papyrus** light theme enabled by default, with **Default** theme option, dark mode, and system dynamic theming **without Activity restart**
- A light and a dark version of the Onipa logo and app icon
- Per app language setting for Android 13+
- 100% Kotlin, Jetpack Compose, Single Activity, [Modern App Architecture](https://developer.android.com/topic/architecture#modern-app-architecture) in Android developers documentation

## Agent documentation

See [Agent tools, privacy, and security](docs/agent-tools.md).

## Build

You need JDK 17 or newer, the Android SDK (platform 37, build tools 37.0.0) and, for the bundled NPU libraries, NDK 28.2.13676358.

```bash
python3 scripts/prepare_npu_runtime.py   # optional: NPU support for local models
./gradlew assembleDebug                  # debug APK
./gradlew assembleRelease                # unsigned release APK
./gradlew test                           # unit tests
```

The application ID is `com.onipa.app`. An update installs only over a build signed with the same key.

## Contributions

External pull requests are not accepted — only **Issues** are open for bug reports, feature requests, and feedback. See [CONTRIBUTING.md](./CONTRIBUTING.md) or [open an issue](https://github.com/shah-newaz/onipa-android/issues/new/choose).

## License

Onipa Android is based on [GPT Mobile](https://github.com/taewan-p/gpt_mobile) by [Taewan Park](https://github.com/Taewan-P) and its contributors, with full credit preserved. Modifications and releases are copyright (c) 2027 A B M Shahnewaz Rifat under the **Onipa Android Source-Available License (Verbatim Redistribution Only)** — see [LICENSE](./LICENSE) for details.
