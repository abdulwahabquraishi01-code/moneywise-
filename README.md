# MoneyWise by Kinetix Digital PVT LTD

Native Android starter project using Kotlin + Jetpack Compose.

## Firebase Android configuration
- Firebase project: `moneywise-a0506`
- Android package: `com.moneywise.android`
- Google Services Gradle plugin: `4.6.0`
- Firebase Authentication and Cloud Firestore SDK dependencies are included.
- The supplied `google-services.json` is placed at `app/google-services.json`.

## Build APK on GitHub
1. Upload the contents of this folder to the root of a GitHub repository.
2. Make sure the `app/google-services.json` file is included.
3. Open the repository's Actions tab.
4. Run **Build MoneyWise Android APK**.
5. Download the `MoneyWise-debug-apk` artifact from the completed workflow.

## Important
This starter configures the Firebase Android SDK and includes Auth/Firestore dependencies, but the current screen still uses demo figures. Firebase sign-in, user-specific Firestore reads/writes, and production security rules must be implemented and tested before treating balances or records as real. Do not store private keys, recovery phrases, service-account JSON files, or passwords in this Android app or repository.
