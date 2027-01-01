# v0.2.2 physical-phone checks

Use one main phone, one employee phone, and a separate customer phone. These checks send real SMS and can incur carrier charges.

1. Update both existing installations using the USB command. Do not uninstall. Confirm v0.2.2 appears at the top and saved questions/settings remain.
2. On a fresh setup: main phone enters two numbers and taps Start receptionist. Employee pastes the main phone's connection code and taps Connect and start. Verify SMS permission prompts and automatic employee availability.
3. On existing paired phones, tap Start on each. Use Check my phone → Test connection. Confirm the phones answer and display On / Phones connected. Wrong codes should give a useful connection error.
4. From the third/customer phone, send an SMS (not RCS/chat) to the main number. Confirm the Incoming SMS timestamp changes, one greeting is sent, the request appears automatically on the employee phone, and main shows Employee received.
5. On employee, open a request, type a reply and tap Send reply. Confirm the customer sees the main number as sender. Use two customers and reply in reverse order to verify routing.
6. Stop working on employee. After the main phone receives the availability notice, send a new question. It should stay saved on main. Start employee again; it should forward once.
7. Send long/multipart and Spanish/Korean SMS. Duplicate Android delivery of the same timestamp/body should not duplicate a question. Deliberately sending the same text again at a different time should create a separate question.
8. Confirm JOIN, STOP and HELP work. A promotion requires main-phone approval and includes automatically subscribed customers. Existing OUT/STOP customers must stay excluded. Confirm a later service inquiry does not re-subscribe them; JOIN can explicitly re-subscribe them. STOP cancels queued promotions, but cannot recall SMS already submitted to the carrier.
9. Test airplane mode/no signal and an unset default SMS SIM. The app must record a useful error, not silently discard it. Failed or unknown sends are not automatically resent; a later new customer question may queue a new greeting after a definite failed greeting. SUBMITTING remains unknown.
10. Test Check my phone → Copy status for help. It must contain neither a pairing secret nor customer message text.
11. Force-stop/reopen and reboot/open each phone. Verify background SMS, persisted queue, consent and requests on the specific handset/carrier.

Local automated checks cannot prove carrier delivery, USB driver compatibility, or handset background behavior. Record phone model, Android version, SIM and observed results.
