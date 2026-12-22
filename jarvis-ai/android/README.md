# JARVIS AI Android — alpha 1

This is the first installable Android client scaffold. It includes a Compose chat UI, Russian speech-to-text through the Android speech-recognition service, local app-launch commands, and an HTTP connection to the JARVIS Core server.

## Build
Open this folder in Android Studio, allow Gradle sync, then choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

The GitHub Actions workflow also builds a debug APK and attaches it to each successful workflow run.

## Local server connection
- Android emulator: `http://10.0.2.2:3000`
- Physical phone: use the computer's LAN IPv4 address, e.g. `http://192.168.1.20:3000`, and ensure both devices share Wi-Fi and Windows Firewall allows Node.js on the private network.
- The server must listen on `0.0.0.0` for a phone on the LAN. Do not expose this development server directly to the public internet.

App-opening commands run on-device and do not need the server. Chat requests need the server. The app does not silently execute arbitrary shell commands.
