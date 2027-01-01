# Build verification — 2026-12-31

Version 0.1.0, package `com.lamart.receptionist`, Android 8.0+ (minimum API 26), target API 35.

`testDebugUnitTest lintDebug assembleRelease` passed with JDK 17.

- com.lamart.receptionist.ProtocolTest: 13 passed
- com.lamart.receptionist.StoreTest: 10 passed
- PowerShell installer: 6 mocked scenarios passed (success, missing device, multiple devices, unauthorized device, bad checksum, incompatible install).
- Android lint: zero errors; remaining warnings concern synchronous preference writes, English UI strings, the pinned WorkManager dependency and required telephony hardware.
- Release APK signature verified with Android apksigner (v2).

Certificate SHA-256: `32bb518bbcd5977773aec545a97970acb804fb0f3b32906c0b95eb352f81aba7`.

Physical USB, SIM/carrier SMS delivery, handset power management and permission behavior have not been tested in this workspace. Follow ACCEPTANCE.md before operational use. The public repository is https://github.com/brutus1214/LAMCellPhoneReceptionist. See its Releases page for the signed installation package.

## Version 0.2.0 — 2027-01-01

`testDebugUnitTest lintDebug assembleRelease` passed. All 46 tests passed, including simplified setup screens, SMS diagnostics, signed connection checks, employee request acknowledgments, duplicate handling, greeting failure recovery, consent and upgrade migration. Android lint reported zero errors. The release APK retains the original signing certificate and increments versionCode from 1 to 2.

The v1-to-v2 database migration preserves customer consent, saved requests and delivery records. Actual phone/carrier behavior still needs to be checked on the user's devices. The USB installer is unchanged and downloads the latest published release.

## Version 0.2.1 — 2027-01-01

Shortened the greeting to LA Mart 6 and added OUT as a promotional unsubscribe keyword. All 47 tests passed and Android lint reported zero errors. Existing marketing consent and the 24-hour greeting limit are preserved. Employee version 0.2.0 remains compatible.

## Version 0.2.2 — 2027-01-01

All 55 tests passed and Android lint reported zero errors. Customers are automatically subscribed to promotions through a separate promoEnabled field; inquiry-only contacts are included without changing their recorded consent. Database v3 preserves previous OUT/STOP opt-outs and historical consent/timestamps. Tests cover migration, later service inquiries remaining opted out, JOIN re-subscription, queued-ad cancellation and audience selection. Employee 0.2.0/0.2.1 remains compatible.
