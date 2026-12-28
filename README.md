<div align="center">

# AttendEase

**Offline-first Android attendance tracker built with Kotlin, Jetpack Compose & Room.**  
Track college lectures, calculate safe bunks, log extra classes, and lock edits with biometrics — zero ads, zero tracking.

[![Latest Release](https://img.shields.io/github/v/release/auth0r-09/AttendEase?style=for-the-badge&color=brightgreen)](https://github.com/auth0r-09/AttendEase/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/auth0r-09/AttendEase/total?style=for-the-badge&color=blue)](https://github.com/auth0r-09/AttendEase/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg?style=for-the-badge)](LICENSE)
![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)

<br />

<a href="https://github.com/auth0r-09/AttendEase/releases/latest">
  <img src="https://img.shields.io/badge/Download_APK-v2.0.0-2ea44f?style=for-the-badge&logo=android&logoColor=white" alt="Download AttendEase APK" height="40"/>
</a>

</div>

---

## Key Features

- **Smart Attendance Engine:** Deterministic percentage tracking with safe-bunk and recovery date predictions across theory and practical subjects.
- **Extra Class & Swap Support:** Log ad-hoc extra lectures directly on the **Today** screen alongside regular timetable slots, keeping `Day Prog` tallies in sync.
- **Clear Status Advisories:** Distinguishes `Borderline` (75–78%) from `On track • Attend next class for buffer` (>78% with zero bunk buffer).
- **Assessments & Activity Logs:** Zero-division guards on exam scores, clean integer formatting (e.g., `20/20 (100%)`), and unified `Substitute` / `Extra` labels.
- **Holiday & Biometric Controls:** Collapsed holiday views, optional fingerprint lock for edits via Android `BiometricPrompt`, and full recent activity history.
- **Offline & Private:** Zero ads, zero analytics, zero cloud servers. Read the full [Privacy Policy](PRIVACY.md).

---

## Screenshots

*(Add your screenshots to `docs/screenshots/` as `today.png`, `subjects.png`, and `calendar.png` to display them here.)*

| Today Screen | Subject Breakdown | Calendar & Logs |
| :---: | :---: | :---: |
| <img src="docs/screenshots/today.png" width="220" alt="Today Screen" /> | <img src="docs/screenshots/subjects.png" width="220" alt="Subject Breakdown" /> | <img src="docs/screenshots/calendar.png" width="220" alt="Calendar View" /> |

---

## Architecture

Built following modern Android **MVVM** and offline-first principles:

```mermaid
flowchart LR
    UI[Jetpack Compose UI] --> VM[ViewModel & StateFlow]
    VM --> Repo[Repository Layer]
    Repo --> DB[(Room SQLite DB)]
[![Android CI](https://github.com/auth0r-09/AttendEase/actions/workflows/android-ci.yml/badge.svg)](https://github.com/auth0r-09/AttendEase/actions/workflows/android-ci.yml)
