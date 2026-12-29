# Digital Postcard

Single-screen Android companion app (Kotlin + Jetpack Compose + Material 3) for composing `240 × 320` Polaroid-style postcards, encoding them on-device to big-endian RGB565 (`rgb565be`), uploading them to AWS S3 via Cognito Identity Pool guest credentials, and tracking delivery/read receipts from a paired ESP32 + 2.4" SPI TFT (`ILI9341` / `ST7789`) frame.

## 1. Configure AWS & Device Constants

Edit [`app/src/main/java/com/digitalpostcard/config/DeviceConfig.kt`](app/src/main/java/com/digitalpostcard/config/DeviceConfig.kt):

```kotlin
const val DEVICE_ID = "frame-01"
const val AWS_REGION = "ap-south-1"
const val S3_BUCKET = "your-actual-bucket-name"
const val COGNITO_POOL_ID = "ap-south-1:your-pool-id"
```

No static IAM Access Keys or Secret Keys are stored anywhere in the app.

## 2. Enable Firebase Cloud Messaging (FCM)

The project compiles and runs **without** `google-services.json`. All `FirebaseMessaging` calls are guarded by `FirebaseApp.getApps(context).isNotEmpty()`, and the `com.google.gms.google-services` plugin is applied conditionally in `app/build.gradle.kts`.

To activate push receipts:
1. Add an Android app with package name `com.digitalpostcard` in the Firebase Console.
2. Download `google-services.json` and place it at `app/google-services.json`.
3. Rebuild and install the app.

## 3. Minimum Least-Privilege Cognito Guest IAM Policy

Attach this inline policy to your Cognito Identity Pool **Unauthenticated Role**:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": "s3:PutObject",
      "Resource": [
        "arn:aws:s3:::YOUR_S3_BUCKET_NAME/incoming/frame-01/*",
        "arn:aws:s3:::YOUR_S3_BUCKET_NAME/config/frame-01-sender-fcm.json"
      ]
    },
    {
      "Effect": "Allow",
      "Action": "s3:GetObject",
      "Resource": "arn:aws:s3:::YOUR_S3_BUCKET_NAME/status/frame-01-latest.json"
    }
  ]
}
```

## 4. Backend Contracts (Lambda A & Lambda B)

- **Lambda A (S3 → MQTT):** Triggered only by `s3:ObjectCreated:*` under `incoming/frame-01/`. Writes `status/frame-01-latest.json` (`{"postcard_id":"...","status":"uploaded","ts":...}`) and publishes retained MQTT message to `postcard/frame-01/inbox`.
- **Lambda B (IoT Rule → FCM):** Triggered by MQTT acks on `postcard/frame-01/ack`. Updates `status/frame-01-latest.json` (`delivered` / `seen`), reads the sender token from `config/frame-01-sender-fcm.json`, and sends an FCM HTTP v1 data message (`postcard_id`, `status`, `ts`).
  - `delivered`: silent data-only update (no notification).
  - `seen`: updates DataStore and posts a notification on channel `postcard_receipts`.

## 5. Build & Test

```bash
./gradlew testDebugUnitTest assembleDebug
```
