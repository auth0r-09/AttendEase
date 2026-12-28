# AttendEase

Offline-first Android attendance tracker built with **Kotlin**, **Jetpack Compose**, and **Room**.

[![Latest Release](https://img.shields.io/github/v/release/auth0r-09/AttendEase)](https://github.com/auth0r-09/AttendEase/releases/latest)

## Features
- **Smart Attendance Engine:** Accurate percentage tracking with safe-bunk and recovery date predictions across theory and practical subjects.
- **Extra Class & Swap Support:** Log ad-hoc extra lectures directly on the **Today** screen alongside regular timetable slots, keeping `Day Prog` tallies and visible cards in sync.
- **Clear Status Advisories:** Distinguishes `Borderline` (75–78%) from `On track • Attend next class for buffer` (>78% with zero bunk buffer), with natural singular/plural wording.
- **Assessments & Activity Logs:** Zero-division guards on exam scores, clean integer formatting (e.g., `20/20 (100%)`), and unified `Substitute` / `★ Extra` labels.
- **Holiday & Biometric Controls:** Collapsed holiday views, optional fingerprint lock for edits, and full recent activity history.

## Download
Grab the latest signed APK from the **[Releases page](https://github.com/auth0r-09/AttendEase/releases/latest)**.

## Tech Stack
- Kotlin
- Jetpack Compose
- Room (local-first storage)
