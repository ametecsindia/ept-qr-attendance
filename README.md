# EPT QR Attendance (Android) — v1.2.0

The SmartEPT employee app for QR attendance: the employee activates their phone once, then punches IN/OUT by scanning the QR code on the office entrance screen. Location is checked against the Office set up in SmartEPT → QR Attendance → Offices.

It talks to the QR Attendance module in SmartEPT Admin (`https://<your server>/api/qronex/v1/*`).

- Package: `com.ametecs.smartept.qr`
- Android 7.0+ (minSdk 24), targetSdk 35, Kotlin, Gradle 8.9
- No server address is built in. The employee types it in the **Company** field, exactly as in the activation email (`https://<server>/<company code>`). Release builds accept HTTPS only.

## How an employee gets started

1. Admin: SmartEPT console → **QR Attendance → Employees** → **Activation code** for the employee. The employee gets an email with three lines: Company, Employee code, Activation code (single use, expires in 72 hours).
2. Employee installs EPT QR Attendance and opens it.
3. **Activate this phone** screen: type Company (the full `https://…/…` line from the email), Employee code, Activation code → **Activate**.
4. If phone approval is on, the app shows an **approval code**. Admin: **QR Attendance → Devices** → open the phone → check the code matches → **Approve** (and bind office/gate if needed).
5. Home screen → **Punch** → allow camera + location → scan the entrance QR → result screen with the security checks.

**Dashboard** tab (1.1.0): the employee's SmartEPT web portal (Employee Self-Service) inside the app — **no login**. It opens only while the phone is approved and the employee is punched IN; after punching OUT nothing is shown. Needs the SmartEPT Admin server change `POST /api/qronex/v1/portal-session` (07-Nov-2026). Only employee logins (role Employee) are opened this way. File downloads from the portal (Excel/PDF) don't work inside the app yet.

**My day** card on Home (1.2.0): today's QR IN/OUT, agent sign-in/out, Present / Active / Idle / Away / Break / Meeting, each break with start–end, break time taken vs left per Lunch / Tea / Other (the shift's limits), and idle spells. Same day ledger as the Productivity report; refreshes every minute while Home is open. Shown only while punched IN. Needs the server change `GET /api/qronex/v1/my-day`.

Other tabs: **Attendance** (last 30 days, hours per day), **Requests** (work remotely, fix a missed punch), **Profile** (phone status, sign out).

## Build the APK (Android Studio)

1. **File → Open** → this folder (`ept-qr-attendance`), wait for Gradle sync.
2. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
3. The file is `app\build\outputs\apk\debug\app-debug.apk` → copy to `C:\SmartEPT-Releases\6-Mobile-Apps\EPT-QR-Attendance\v1.2.0\EPT-QR-Attendance-1.2.0-debug.apk`.

Testing against a PC server over plain `http://` works only in the debug build.

## Build for Google Play (signed .aab)

1. **Build → Generate Signed App Bundle or APK… → Android App Bundle → Next**.
2. Key store `C:\Users\MPS\SmartEPT-Signing\play-upload.jks`, alias `upload` (first time: **Create new…**). Back up the file and its passwords; every update must use the same key.
3. **release → Create**. The bundle is copied automatically to `C:\SmartEPT-Releases\6-Mobile-Apps\EPT-QR-Attendance\v<version>\EPT-QR-Attendance-<version>-release.aab`.
4. Raise `versionCode` and `versionName` in `app/build.gradle` before every upload.
