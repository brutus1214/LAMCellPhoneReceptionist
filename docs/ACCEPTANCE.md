# Physical-phone acceptance test

Use your main phone, paired employee phone, and a separate customer phone. Verify SIM defaults and set SMS rather than RCS/chat. These tests send real texts and can incur carrier charges.

1. Keep receptionist paused: incoming SMS does not trigger replies. Enable both phones, pair, mark employee available.
2. Customer sends a question. Confirm main stores the full message and sends one greeting. Confirm employee receives the same reference and customer number.
3. Employee replies from the request screen. Confirm customer sees the main phone's number as the sender. Verify Outbox status on both phones.
4. Use two customers simultaneously and answer in reverse order. Confirm each gets the correct reply.
5. Mark employee unavailable, send another customer question, then mark available. Confirm saved request forwards once.
6. Send two identical customer messages intentionally at different times. They should remain separate requests. A duplicate Android broadcast of the same timestamp/body should not create another request.
7. Send Spanish/Korean and a long multipart SMS. Confirm readable content and correct routing.
8. Submit a social link from employee. Confirm it stays pending on main; no customer receives it before approval.
9. Use one JOIN customer and one ordinary customer. Approve a promotion and confirm only JOIN receives it. Verify repeated taps on the same approved draft do not queue a second campaign.
10. Queue a promotion, then send STOP before it submits. Verify cancellation. STOP cannot recall an already submitted SMS. Confirm HELP and opt-in/out confirmations.
11. Turn airplane mode on, queue a reply, then inspect failure/unknown state. Do not assume automatic retry. Check partial-message behavior and carrier receipt status.
12. Reboot, open the app, and verify queue/history persist. Test background reception on each specific handset with screen off and battery optimization settings.
13. Run the USB installer on each phone. Repeat the install with the same signed APK and confirm customer records are preserved.
14. Change pairing code on one phone only: employee commands should have no effect. Restore matching codes and renew availability.

Record handset model, Android version, carrier, SIM slot and observed delays. This project cannot verify physical SMS, USB drivers or carrier behavior in the build workspace.
