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
