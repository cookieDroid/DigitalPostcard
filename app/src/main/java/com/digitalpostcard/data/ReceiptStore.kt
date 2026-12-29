package com.digitalpostcard.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

enum class ReceiptStatus(val rank: Int, val wireValue: String, val label: String) {
    QUEUED(0, "queued", "Queued"),
    UPLOADED(1, "uploaded", "Uploaded"),
    DELIVERED(2, "delivered", "Delivered"),
    SEEN(3, "seen", "Seen");

    companion object {
        fun fromWireValue(value: String?): ReceiptStatus? {
            if (value.isNullOrBlank()) return null
            return entries.firstOrNull { it.wireValue.equals(value.trim(), ignoreCase = true) }
        }
    }
}

data class PostcardReceipt(
    val postcardId: String = "",
    val title: String = "",
    val subtitle: String = "",
    val status: ReceiptStatus = ReceiptStatus.QUEUED,
    val updatedAt: Long = 0L,
    val lastError: String? = null
)

/**
 * Pure, unit-testable monotonic receipt state machine.
 */
object ReceiptStateMachine {

    fun createQueued(
        postcardId: String,
        title: String,
        subtitle: String,
        nowEpochSeconds: Long
    ): PostcardReceipt = PostcardReceipt(
        postcardId = postcardId,
        title = title.trim().uppercase(Locale.ROOT),
        subtitle = subtitle.trim().uppercase(Locale.ROOT),
        status = ReceiptStatus.QUEUED,
        updatedAt = nowEpochSeconds,
        lastError = null
    )

    /**
     * Applies an incoming status update from WorkManager, FCM, or S3 status JSON.
     * - If local [PostcardReceipt.postcardId] is blank (fresh install), hydrate from incoming.
     * - Otherwise apply ONLY IF incoming postcardId matches local AND incoming status rank >= local status rank.
     */
    fun applyUpdate(
        current: PostcardReceipt,
        incomingPostcardId: String,
        incomingStatus: ReceiptStatus,
        incomingTimestamp: Long
    ): PostcardReceipt {
        if (incomingPostcardId.isBlank()) return current

        if (current.postcardId.isBlank()) {
            return PostcardReceipt(
                postcardId = incomingPostcardId,
                title = current.title,
                subtitle = current.subtitle,
                status = incomingStatus,
                updatedAt = incomingTimestamp,
                lastError = null
            )
        }

        if (incomingPostcardId != current.postcardId) {
            return current
        }

        if (incomingStatus.rank < current.status.rank) {
            return current
        }

        return current.copy(
            status = incomingStatus,
            updatedAt = maxOf(current.updatedAt, incomingTimestamp),
            lastError = null
        )
    }

    fun applyError(
        current: PostcardReceipt,
        postcardId: String,
        errorMessage: String
    ): PostcardReceipt {
        if (current.postcardId.isNotBlank() && current.postcardId != postcardId) {
            return current
        }
        return current.copy(lastError = errorMessage)
    }
}

private val Context.receiptDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "postcard_receipt_prefs"
)

class ReceiptStore(private val context: Context) {

    private object Keys {
        val POSTCARD_ID = stringPreferencesKey("postcard_id")
        val TITLE = stringPreferencesKey("title")
        val SUBTITLE = stringPreferencesKey("subtitle")
        val STATUS = stringPreferencesKey("status")
        val UPDATED_AT = longPreferencesKey("updated_at")
        val LAST_ERROR = stringPreferencesKey("last_error")
    }

    val receiptFlow: Flow<PostcardReceipt> = context.receiptDataStore.data.map { prefs ->
        val statusWire = prefs[Keys.STATUS]
        PostcardReceipt(
            postcardId = prefs[Keys.POSTCARD_ID].orEmpty(),
            title = prefs[Keys.TITLE].orEmpty(),
            subtitle = prefs[Keys.SUBTITLE].orEmpty(),
            status = ReceiptStatus.fromWireValue(statusWire) ?: ReceiptStatus.QUEUED,
            updatedAt = prefs[Keys.UPDATED_AT] ?: 0L,
            lastError = prefs[Keys.LAST_ERROR]
        )
    }

    suspend fun markQueued(
        postcardId: String,
        title: String,
        subtitle: String,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ) {
        val queued = ReceiptStateMachine.createQueued(
            postcardId = postcardId,
            title = title,
            subtitle = subtitle,
            nowEpochSeconds = nowEpochSeconds
        )
        context.receiptDataStore.edit { prefs ->
            prefs[Keys.POSTCARD_ID] = queued.postcardId
            prefs[Keys.TITLE] = queued.title
            prefs[Keys.SUBTITLE] = queued.subtitle
            prefs[Keys.STATUS] = queued.status.wireValue
            prefs[Keys.UPDATED_AT] = queued.updatedAt
            prefs.remove(Keys.LAST_ERROR)
        }
    }

    suspend fun applyStatus(
        postcardId: String,
        status: ReceiptStatus,
        timestampEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ) {
        context.receiptDataStore.edit { prefs ->
            val current = PostcardReceipt(
                postcardId = prefs[Keys.POSTCARD_ID].orEmpty(),
                title = prefs[Keys.TITLE].orEmpty(),
                subtitle = prefs[Keys.SUBTITLE].orEmpty(),
                status = ReceiptStatus.fromWireValue(prefs[Keys.STATUS]) ?: ReceiptStatus.QUEUED,
                updatedAt = prefs[Keys.UPDATED_AT] ?: 0L,
                lastError = prefs[Keys.LAST_ERROR]
            )
            val next = ReceiptStateMachine.applyUpdate(
                current = current,
                incomingPostcardId = postcardId,
                incomingStatus = status,
                incomingTimestamp = timestampEpochSeconds
            )
            if (next != current) {
                prefs[Keys.POSTCARD_ID] = next.postcardId
                prefs[Keys.TITLE] = next.title
                prefs[Keys.SUBTITLE] = next.subtitle
                prefs[Keys.STATUS] = next.status.wireValue
                prefs[Keys.UPDATED_AT] = next.updatedAt
                prefs.remove(Keys.LAST_ERROR)
            }
        }
    }

    suspend fun setError(postcardId: String, message: String) {
        context.receiptDataStore.edit { prefs ->
            val currentId = prefs[Keys.POSTCARD_ID].orEmpty()
            if (currentId.isBlank() || currentId == postcardId) {
                prefs[Keys.LAST_ERROR] = message
            }
        }
    }
}
