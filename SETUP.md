# MoneyWise v1.2.0 setup guide

Brand: **MoneyWise by Kinetix Digital PVT LTD**  
Application ID: `com.moneywise.android`

## Firebase configuration
- Enable Email/Password and Google in Firebase Authentication.
- Register the Android app with package `com.moneywise.android`.
- Add SHA-1 and SHA-256 fingerprints in Firebase project settings.
- Configure Google OAuth and copy the **Web application OAuth client ID** into `app/src/main/res/values/strings.xml` (`google_web_client_id`).
- Confirm `app/google-services.json` belongs to the same Firebase project and Android package; download a fresh copy if needed.
- Create a Firestore database and publish `FIRESTORE_RULES.txt`.

## Features
- Email/password registration and login with email-verification gate
- Password reset and Google sign-in
- Cloud-synced income and expense records
- Overview, transactions, reports, monthly budget and savings goal
- Manual cash/bank/mobile-wallet recordkeeping
- Company tab for Kinetix Digital PVT LTD, including BasicEarnPK website link

## Wallet safety and scope
This build does not initialize Web3Auth or integrate live cryptocurrency wallets, signing, transfers, or direct bank/mobile-money linking. Wallet records are manual only. The displayed Web3Auth Client ID and JWKS URL are reference information, not a wallet connection. Never enter seed phrases or private keys.

## Build
JDK 17, Android SDK 34 and Gradle 8.9 are expected. Run `gradle assembleDebug` from the project root. The APK is at `app/build/outputs/apk/debug/app-debug.apk`.
