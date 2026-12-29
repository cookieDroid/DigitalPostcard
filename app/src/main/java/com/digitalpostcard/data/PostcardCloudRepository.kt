package com.digitalpostcard.data

import aws.sdk.kotlin.services.cognitoidentity.CognitoIdentityClient
import aws.sdk.kotlin.services.cognitoidentity.model.GetCredentialsForIdentityRequest
import aws.sdk.kotlin.services.cognitoidentity.model.GetIdRequest
import aws.sdk.kotlin.services.s3.S3Client
import aws.sdk.kotlin.services.s3.model.GetObjectRequest
import aws.sdk.kotlin.services.s3.model.NoSuchKey
import aws.sdk.kotlin.services.s3.model.PutObjectRequest
import aws.smithy.kotlin.runtime.auth.awscredentials.Credentials
import aws.smithy.kotlin.runtime.auth.awscredentials.CredentialsProvider
import aws.smithy.kotlin.runtime.collections.Attributes
import aws.smithy.kotlin.runtime.content.ByteStream
import aws.smithy.kotlin.runtime.content.toByteArray
import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.log.AppLogger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.Instant
import java.util.Locale

data class RemoteStatusPayload(
    val postcardId: String,
    val status: ReceiptStatus,
    val timestampEpochSeconds: Long
)

interface PostcardCloudRepository {
    suspend fun uploadPostcard(
        postcardId: String,
        rgb565Bytes: ByteArray,
        title: String,
        subtitle: String,
        note: String
    )

    suspend fun fetchLatestStatus(): RemoteStatusPayload?

    suspend fun uploadFcmToken(fcmToken: String)

    suspend fun uploadDailyCard(
        key: String,
        rgb565Bytes: ByteArray,
        metadata: Map<String, String>
    )
}

/**
 * AWS Cognito Identity Pool guest credentials + S3 implementation.
 * Reads AWS region, bucket, pool ID, and device ID dynamically from [SettingsStore].
 */
class AwsPostcardCloudRepository(
    private val settingsStore: SettingsStore
) : PostcardCloudRepository {

    private val credentialsMutex = Mutex()
    private var cachedCredentials: Credentials? = null
    private var cachedIdentityId: String? = null
    private var cachedPoolKey: String? = null

    private suspend fun createS3Client(settings: AppSettings): S3Client {
        val poolKey = "${settings.awsRegion}|${settings.cognitoPoolId}"
        val provider = object : CredentialsProvider {
            override suspend fun resolve(attributes: Attributes): Credentials {
                return credentialsMutex.withLock {
                    val existing = cachedCredentials
                    val exp = existing?.expiration
                    val now = aws.smithy.kotlin.runtime.time.Instant.now()
                    if (existing != null &&
                        cachedPoolKey == poolKey &&
                        (exp == null || exp.epochSeconds - now.epochSeconds > 60)
                    ) {
                        return@withLock existing
                    }

                    CognitoIdentityClient {
                        region = settings.awsRegion
                    }.use { cognito ->
                        val id = if (cachedPoolKey == poolKey && cachedIdentityId != null) {
                            cachedIdentityId!!
                        } else {
                            cognito.getId(
                                GetIdRequest {
                                    identityPoolId = settings.cognitoPoolId
                                }
                            ).identityId.also {
                                cachedIdentityId = it
                                cachedPoolKey = poolKey
                            } ?: throw IllegalStateException("Cognito returned null identityId")
                        }

                        val creds = cognito.getCredentialsForIdentity(
                            GetCredentialsForIdentityRequest {
                                identityId = id
                            }
                        ).credentials
                            ?: throw IllegalStateException("Cognito returned null credentials")

                        val resolved = Credentials(
                            accessKeyId = creds.accessKeyId
                                ?: throw IllegalStateException("Missing Cognito accessKeyId"),
                            secretAccessKey = creds.secretKey
                                ?: throw IllegalStateException("Missing Cognito secretKey"),
                            sessionToken = creds.sessionToken,
                            expiration = creds.expiration
                        )
                        cachedCredentials = resolved
                        AppLogger.v("AWS", "Resolved Cognito credentials for region=${settings.awsRegion}")
                        resolved
                    }
                }
            }
        }

        return S3Client {
            region = settings.awsRegion
            credentialsProvider = provider
        }
    }

    override suspend fun uploadPostcard(
        postcardId: String,
        rgb565Bytes: ByteArray,
        title: String,
        subtitle: String,
        note: String
    ) {
        val settings = settingsStore.current()
        val objectKey = "${settings.incomingPrefix}/postcard-$postcardId.rgb565"
        val userMetadata = mapOf(
            "postcard_id" to postcardId,
            "title" to MetadataEncoder.encodeMetadataValue(title.uppercase(Locale.ROOT)),
            "subtitle" to MetadataEncoder.encodeMetadataValue(subtitle.uppercase(Locale.ROOT)),
            "note" to MetadataEncoder.encodeMetadataValue(note),
            "width" to DeviceConfig.CARD_W.toString(),
            "height" to DeviceConfig.CARD_H.toString(),
            "format" to "rgb565be"
        )

        createS3Client(settings).use { s3 ->
            s3.putObject(
                PutObjectRequest {
                    bucket = settings.s3Bucket
                    key = objectKey
                    contentType = "application/octet-stream"
                    metadata = userMetadata
                    body = ByteStream.fromBytes(rgb565Bytes)
                }
            )
        }
        AppLogger.i("AWS", "Uploaded postcard s3://${settings.s3Bucket}/$objectKey")
    }

    override suspend fun fetchLatestStatus(): RemoteStatusPayload? {
        val settings = settingsStore.current()
        return createS3Client(settings).use { s3 ->
            try {
                s3.getObject(
                    GetObjectRequest {
                        bucket = settings.s3Bucket
                        key = settings.statusKey
                    }
                ) { response ->
                    val raw = response.body?.toByteArray()?.decodeToString() ?: return@getObject null
                    val json = JSONObject(raw)
                    val postcardId = json.optString("postcard_id", "")
                    val statusWire = json.optString("status", "")
                    val status = ReceiptStatus.fromWireValue(statusWire) ?: return@getObject null
                    val ts = json.optLong("ts", Instant.now().epochSecond)
                    if (postcardId.isBlank()) return@getObject null
                    RemoteStatusPayload(
                        postcardId = postcardId,
                        status = status,
                        timestampEpochSeconds = ts
                    )
                }
            } catch (_: NoSuchKey) {
                null
            }
        }
    }

    override suspend fun uploadFcmToken(fcmToken: String) {
        val settings = settingsStore.current()
        val payload = JSONObject().apply {
            put("device_id", settings.deviceId)
            put("fcm_token", fcmToken)
            put("updated_at", Instant.now().epochSecond)
        }.toString()

        createS3Client(settings).use { s3 ->
            s3.putObject(
                PutObjectRequest {
                    bucket = settings.s3Bucket
                    key = settings.fcmTokenKey
                    contentType = "application/json"
                    body = ByteStream.fromString(payload)
                }
            )
        }
        AppLogger.i("AWS", "Uploaded FCM token to ${settings.fcmTokenKey}")
    }

    override suspend fun uploadDailyCard(
        key: String,
        rgb565Bytes: ByteArray,
        metadata: Map<String, String>
    ) {
        val settings = settingsStore.current()
        createS3Client(settings).use { s3 ->
            s3.putObject(
                PutObjectRequest {
                    bucket = settings.s3Bucket
                    this.key = key
                    contentType = "application/octet-stream"
                    this.metadata = metadata
                    body = ByteStream.fromBytes(rgb565Bytes)
                }
            )
        }
    }
}
