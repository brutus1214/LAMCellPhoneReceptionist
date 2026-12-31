# LAM CellPhone Receptionist

Kotlin Android app, SMS-first. Install the same APK on the main and employee phones, then select a role. Android 8.0+ and active SMS service are required on both phones. No backend or call forwarding is used.

## USB installation on Windows

Once the GitHub release is published, open PowerShell and run:

```powershell
irm https://raw.githubusercontent.com/brutus1214/LAMCellPhoneReceptionist/main/setup.ps1 | iex
```

1. On the phone: enable Developer options (tap Build number seven times), then USB debugging.
2. Connect **one** unlocked phone with a USB data cable. Accept the phone's USB debugging prompt.
3. Run the command. It downloads Google's Android platform tools if needed, verifies the release APK's SHA-256 checksum, installs/updates the app, and opens it.
4. Repeat with the second phone. No Android Studio is needed for installation.

The script can also install a downloaded local APK:

```powershell
powershell -ExecutionPolicy Bypass -File .\setup.ps1 -ApkPath .\LAMReceptionist.apk
```

The installer does not bypass permission prompts, change your messaging app, erase app data, or automatically grant SMS access. Approve SMS access on the phone. For USB driver problems, use your phone manufacturer's official Windows driver. macOS/Linux users can use `adb install -r LAMReceptionist.apk`.

## Set up both phones

1. Select **Main Phone** on the business phone and **Employee Phone** on the employee phone.
2. On both phones, enter the same main number and employee number. Phone numbers are entered privately; they are not in this repository.
3. Generate a pairing code on the main phone; enter the same code on the employee phone. Keep it private. Save setup on both phones.
4. Grant SMS/notification permissions and enable the receptionist on both phones. Choose the correct default SMS SIM in Android on dual-SIM phones.
5. On the employee phone, tap **Available / renew shift**. Availability lasts 12 hours after the main phone receives it; renew at each shift. Tap **Unavailable** at shift end.
6. Keep both phones powered on with reception and background use allowed. Open the app once after installation/reboot; Android force-stop disables reception until reopened.

## Customer workflow

- Customer texts the main number; the main phone stores the full message and customer number locally. A greeting is queued at most once per customer per 24 hours.
- Each customer message receives an eight-character request reference. Follow-up messages are separate requests, preventing ambiguity when multiple customers text together.
- If the employee is available, the main phone forwards a signed relay SMS. If unavailable, requests wait locally and forward when availability is received.
- The employee opens the request, types a reply, and sends it to the main phone. The main phone validates the paired sender, pairing code and request reference, then queues a customer SMS from the main SIM.
- The main phone can also reply directly from the app.
- A message over 10,000 characters is saved in full on the main phone, but only the first 10,000 characters are relayed. Check the main phone for unusually long requests.

Both phones' existing SMS inboxes may show encoded `LAM1|...` relay messages. The app receives SMS through Android's broadcast API; it does not replace the system SMS/MMS application. Only replies sent inside the employee app use the relay.

## Promotions and customer records

Customers are stored by normalized E.164 phone number, with promotional consent, consent timestamp, consent history and original keyword text. A customer inquiry never opts someone into marketing.

- **JOIN** explicitly subscribes to LA Mart promotional texts/social links.
- **STOP**, STOPALL, UNSUBSCRIBE, CANCEL, END, QUIT, REVOKE and OPT OUT unsubscribe and cancel queued promotions for that customer.
- **HELP** gives service/keyword instructions. START and ordinary “yes” do not opt someone in.
- Employee submits an HTTPS Facebook, Instagram or TikTok link plus a message to the main phone. Main phone previews the message and recipient numbers, then approves a single send.
- Main checks consent when queuing and again immediately before carrier submission. Already submitted SMS cannot be recalled.

This build uses the customer's explicit keyword replies as consent evidence. Before using it for a live campaign, confirm your carrier permits business/promotional SMS from the SIM and review your business's consent wording and sending practices. Personal-plan carrier spam limits still apply.

## Outbox and reliability

SQLite stores requests, messages, consent, drafts and an outgoing queue. WorkManager processes the queue after incoming SMS and app actions, with a periodic recovery check. It deliberately paces SMS submission. Android/carrier delays can be longer, especially in battery-saving modes.

`QUEUED` = waiting; `SUBMITTING` = submitted to Android, awaiting part callbacks or result unknown; `SENT` = all parts accepted by phone/carrier; `FAILED` = one or more parts failed or submission raised an error; `CANCELLED` = not submitted. SENT is **not** proof of customer delivery or reading. A FAILED multipart message may be partially delivered. Failed/unknown messages are not automatically resent; check with the recipient before manually creating a new reply. Cancelling a queued employee relay does not reset that ticket's routed flag; handle that request directly on the main phone.

The paired phone number and an HMAC-SHA256 signature authenticate relay commands. UUID deduplication and a 24-hour validity window reject repeated/stale relay commands. Clocks should be automatic on both phones. **SMS is not end-to-end encrypted**; Base64 is encoding, not encryption. The pairing code stays in app-private storage, backups are disabled, and app screenshots are blocked. Changing role/phone numbers/pairing code pauses reception and cancels queued sends. Historical records stay on the device: use fresh installations for role changes between production phones.

## Build

Open this folder in Android Studio, let Gradle sync, then build the APK. Or with JDK 17+ and Android SDK 35:

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. Use a stable **release signing key** for repeat USB updates; do not distribute a newly signed debug APK for each update. See [release setup](docs/RELEASE.md).

## Scope and test limits

Version 0.1.0 supports one main phone and one changeable employee phone. It does not record/transcribe calls, handle MMS/RCS, add AI replies, or sync to the cloud. Customers can be exported as CSV from the Customers tab; conversation/consent-event exports are not yet included. Send tests as **SMS**, not RCS/chat. A physical two-phone/carrier test is required before relying on it operationally; see [acceptance steps](docs/ACCEPTANCE.md). Do not use it for emergencies or sensitive customer information.
