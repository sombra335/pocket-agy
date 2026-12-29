# Third-Party Licenses & Notices

Pocket AGY v2.2+ is a 100% pure-Java bare-metal Android wrapper with **zero bundled native binaries** (all legacy v1.x PRoot / Ubuntu shared libraries have been removed). No proprietary binaries or source code from Google LLC are included in this repository.

## Runtime Downloads (User-Initiated)

When the user taps **Install Engine** inside the app, the device fetches the following directly from upstream servers:

1. **Google Antigravity CLI (`agy` Android ARM64 binary)**
   - Fetched directly from Google's official Android ARM64 manifest and SHA-512 verified on-device, subject to Google's Terms of Service.
2. **Native Android ARM64 `adb` client**
   - Apache License 2.0 (`Apache-2.0`), Android Open Source Project (AOSP) platform-tools build (`rendiix/termux-adb-fastboot`).
3. **Mozilla / curl CA Certificates Bundle (`cacert.pem`)**
   - Mozilla Public License 2.0 (`MPL-2.0`), fetched from <https://curl.se/ca/cacert.pem>.
