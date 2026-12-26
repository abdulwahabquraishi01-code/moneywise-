# MoneyWise Android v1.2.0 — combined project

**Brand:** MoneyWise by Kinetix Digital PVT LTD  
**Application ID:** `com.moneywise.android`

## Included
- Firebase email/password registration and login
- Email verification gate for email/password accounts
- Password reset email
- Google Credential Manager sign-in (requires Firebase/Google OAuth setup)
- Firestore user profile and income/expense records
- Overview, transactions, reports, monthly budget and savings goal
- Wallets screen for manually recording cash, bank and mobile-wallet accounts
- Web3Auth Client ID and JWKS endpoint shown as reference information only
- Company tab with Kinetix Digital PVT LTD information, logo, services, BasicEarnPK link and contact links
- GitHub Actions workflow to build and upload a debug APK

## Important limitations
This version does **not** connect to live cryptocurrency wallets, sign blockchain transactions, transfer money, or link directly to banks/mobile-money providers. Wallet entries are manual records only. The Web3Auth values are informational references; no Web3Auth SDK is initialized. Never enter a seed phrase, private key or recovery phrase into this app.

## Firebase setup before testing
1. In Firebase Console, enable Email/Password and Google Authentication.
2. Register Android package `com.moneywise.android`.
3. Add the app's SHA-1 and SHA-256 fingerprints.
4. Put the **Web application OAuth client ID** in `app/src/main/res/values/strings.xml` as `google_web_client_id`.
5. Replace `app/google-services.json` with the current file for the same Firebase project/package if necessary.
6. Create Firestore and publish `FIRESTORE_RULES.txt`.

The included `google-services.json` is carried over from the supplied project archive. Its Firebase project and package must be checked before building.

## Build
Requirements: JDK 17, Android SDK 34 and Gradle 8.9. From this project directory run:

```bash
gradle assembleDebug
```

The debug APK is created at `app/build/outputs/apk/debug/app-debug.apk`. Alternatively, push to the `main` branch and download the `moneywise-debug-apk` artifact from GitHub Actions.

## Firestore data
- `users/{uid}` — user profile and monthly budget
- `users/{uid}/entries/{entryId}` — income and expense records

Rules restrict access to the authenticated user's own documents. Review rules before production use.
