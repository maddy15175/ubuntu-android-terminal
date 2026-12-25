# Ubuntu Android Terminal

Run a **real Ubuntu Linux (24.04 LTS)** environment directly on your Android mobile device — **no root required**.

Powered by **PRoot** userspace chroot emulation, this app provides a fast terminal shell and optional **XFCE4 Desktop GUI** via VNC.

## Features

- **Real Ubuntu 24.04 LTS (ARM64)** — Full `apt` package manager, Python, Node.js, Git, GCC, SSH, and standard Linux tools.
- **No Root Required** — Runs safely inside the app's private storage using PRoot.
- **Built-in Terminal Emulator** — Dark-theme terminal view with quick keys (`Ctrl`, `Esc`, `Tab`, `Up`, `Down`, `Clear`).
- **Optional GUI Desktop** — One-command XFCE4 + TigerVNC setup for connecting with any Android VNC viewer.
- **Automated APK Releases** — GitHub Actions builds and attaches APKs on every version tag (`v*`).

## Architecture

```
Android App (Kotlin)
 ├── MainActivity.kt         → Terminal UI, command input, quick action bar
 ├── UbuntuManager.kt        → Rootfs download, extraction, PRoot process runner
 └── assets/scripts/
      └── setup-ubuntu.sh    → Configures DNS, apt sources, and optional XFCE4/VNC
```

## Quick Start (Building Locally)

### Prerequisites
- Android Studio Hedgehog (2023.1.1) or newer
- JDK 17
- Android SDK 34 (API 24+ minimum)

### Build Debug APK
```bash
git clone https://github.com/maddy15175/ubuntu-android-terminal.git
cd ubuntu-android-terminal
gradle assembleDebug
```

The generated APK will be at:
```
app/build/outputs/apk/debug/app-debug.apk
```

## Using Ubuntu on Android

1. Install the APK from the [Releases](https://github.com/maddy15175/ubuntu-android-terminal/releases) page.
2. Open the app and tap **Setup Ubuntu**.
3. Once initialized, tap **Start Shell** to enter your Ubuntu terminal.
4. Run standard Ubuntu commands:
   ```bash
   apt update && apt upgrade -y
   apt install -y python3 git curl nano
   ```
5. *(Optional)* Install XFCE4 desktop:
   ```bash
   apt install -y xfce4 xfce4-goodies tigervnc-standalone-server
   vncserver :1 -geometry 1280x720
   ```
   Then connect with a VNC viewer app to `127.0.0.1:5901`.

## Creating a Release

Push a semantic version tag to trigger the automated GitHub Actions release workflow:

```bash
git tag v1.0.1
git push origin v1.0.1
```

## License

MIT License — see [LICENSE](LICENSE) for details.
