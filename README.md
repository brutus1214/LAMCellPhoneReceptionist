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

## Simple setup (v0.2.0)

**Update both phones by rerunning the same USB command. Do not uninstall.** The signed update preserves settings, customer requests and consent records.

On the main phone:

1. Choose **This is the MAIN phone**. Enter the store number and employee number.
2. Tap **Start receptionist** and allow SMS access when Android asks.
3. Tap **Connect employee phone → Copy connection code**. Share this code privately with the employee.

On the employee phone:

1. Choose **This is the EMPLOYEE phone**.
2. Paste the connection code from the main phone and tap **Connect and start**. Allow SMS access.
3. Starting also marks the employee available. There is no separate Save, Enable or Available step.

Previously configured phones keep their connection. Open **Messages → Start** on both phones. If either needs to be connected again, use **More → Change phone setup** and paste a new code.

The main screen has three sections: **Messages**, **Offers**, **More**. Requests and status refresh automatically. Tap a request, type a reply and tap **Send reply**. Use **More → Check my phone** for diagnostics; technical delivery records are under **Text delivery / errors**.

## If regular Messages receives a text but the receptionist does not answer

1. Test from a separate customer phone. The paired employee number is reserved for app replies; ordinary texts from that number do not create customer greetings. Use **Test connection** to check the two paired phones.
2. Open **Check my phone**. Check SMS access and tap **Start**.
3. Send a **Text message / SMS** from the customer phone. RCS/chat messages are not SMS and do not reach this app. The **Incoming SMS** timestamp shows whether Android delivered an SMS to the receptionist, even if the receptionist was stopped.
4. Check Android's default SMS SIM and mobile service. The app now uses the selected SMS subscription and shows carrier send-error details.
5. Tap **Test connection to other phone** with both phones started. A signed reply confirms matching setup and SMS exchange. A test times out after 45 seconds; it is not proof the phone is offline.
6. Check **Text delivery / errors** for a failed or unknown greeting. Failed/unknown sends are not automatically resent. Once sending is fixed, a new customer SMS can queue a new greeting if the previous greeting failed.
7. On the main phone, reopen a saved request and use **Send this request to employee again** if it was stuck in the older app. This does not send another customer greeting. Both phones should be updated first.

Both phones need active SMS service, power, signal, and background use allowed. Use the correct default text-message SIM on dual-SIM phones. Android force-stop prevents reception until the app is reopened. Availability expires after 12 hours; tap **Start** again at the next shift. The employee's Stop button sends a not-working notice while leaving the transport able to answer connection checks.

## Customer greeting (v0.2.1)

The main phone now greets customers with: **Thank you for texting LA Mart 6! An employee will reply here.**

The once-per-customer-per-24-hours greeting limit is unchanged. Updating only the main phone is sufficient for this text change; employee version 0.2.0 remains compatible.

## Customer workflow

- Customer texts the main number; the main phone stores the full message and customer number locally. A greeting is queued at most once per customer per 24 hours.
- Each customer message receives an eight-character request reference. Follow-up messages are separate requests, preventing ambiguity when multiple customers text together.
- If the employee is available, the main phone forwards a signed relay SMS. If unavailable, requests wait locally and forward when availability is received.
- The employee opens the request, types a reply, and sends it to the main phone. The main phone validates the paired sender, pairing code and request reference, then queues a customer SMS from the main SIM.
- The main phone can also reply directly from the app.
- A message over 10,000 characters is saved in full on the main phone, but only the first 10,000 characters are relayed. Check the main phone for unusually long requests.

Both phones' existing SMS inboxes may show encoded `LAM1|...` relay messages. The app receives SMS through Android's broadcast API; it does not replace the system SMS/MMS application. Only replies sent inside the employee app use the relay.

## Promotions and customer records (v0.2.2)

Every customer who texts the main phone is saved and automatically subscribed to the promotional audience. Existing inquiry-only customers are also subscribed during the update. Existing OUT/STOP opt-outs remain off.

- **OUT**, STOP, STOPALL, UNSUBSCRIBE, CANCEL, END, QUIT, REVOKE and OPT OUT stop ads and cancel that customer's queued promotions. The contact and service history stay saved.
- Later service questions do not reverse an opt-out. **JOIN** explicitly restarts promotions after an opt-out.
- **HELP** explains customer service and the unsubscribe/rejoin keywords.
- The employee submits a Facebook, Instagram or TikTok link and message. Main reviews the audience and approves a single campaign, as before.
- Subscription status is checked when queuing and immediately before each SMS submission. Already submitted texts cannot be recalled.

Automatic subscription is stored separately from explicit marketing consent. The app does not mark an inquiry as JOIN or fabricate consent evidence. Customers and CSV exports distinguish automatic subscriptions, recorded JOIN replies, and opt-outs. The send preview identifies automatically added contacts with no recorded marketing consent; the operator remains responsible for any required permission and carrier conditions before sending ads.

Only the main phone needs this update. Employee versions 0.2.0 and 0.2.1 remain compatible. The short LA Mart 6 greeting and once-per-24-hours greeting limit are unchanged.

## Outbox and reliability

SQLite stores requests, messages, consent, drafts and an outgoing queue. WorkManager processes the queue after incoming SMS and app actions, with a periodic recovery check. It deliberately paces SMS submission. Android/carrier delays can be longer, especially in battery-saving modes.

`QUEUED` = waiting; `SUBMITTING` = submitted to Android, awaiting part callbacks or result unknown; `SENT` = all parts accepted by phone/carrier; `FAILED` = one or more parts failed or submission raised an error; an explanation now appears next to the record; `CANCELLED` = not submitted. SENT is **not** proof of customer delivery or reading. A FAILED multipart message may be partially delivered. Failed/unknown messages are not automatically resent; check with the recipient before manually creating a new reply. Cancelling a queued employee relay does not reset that ticket's routed flag; handle that request directly on the main phone.

The paired phone number and an HMAC-SHA256 signature authenticate relay commands. PING/PONG connection checks and employee receipt acknowledgments make routing visible. UUID deduplication and a 24-hour validity window reject repeated/stale relay commands. Clocks should be automatic on both phones. **SMS is not end-to-end encrypted**; Base64 is encoding, not encryption. The pairing code stays in app-private storage, backups are disabled, and app screenshots are blocked. Changing role/phone numbers/pairing code pauses reception and cancels queued sends. Historical records stay on the device: use fresh installations for role changes between production phones.

## Build

Open this folder in Android Studio, let Gradle sync, then build the APK. Or with JDK 17+ and Android SDK 35:

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. Use a stable **release signing key** for repeat USB updates; do not distribute a newly signed debug APK for each update. See [release setup](docs/RELEASE.md).

## Scope and test limits

Version 0.2.2 supports one main phone and one changeable employee phone. It does not record/transcribe calls, handle MMS/RCS, add AI replies, or sync to the cloud. Customers can be exported as CSV from the Customers tab; conversation/consent-event exports are not yet included. Send tests as **SMS**, not RCS/chat. A physical two-phone/carrier test is required before relying on it operationally; see [acceptance steps](docs/ACCEPTANCE.md). Do not use it for emergencies or sensitive customer information.
