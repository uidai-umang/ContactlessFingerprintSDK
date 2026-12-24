package app.gov.uidai.registration.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_captures")
data class PendingCaptureEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val residentPseudonymId: String,
    // "" for legacy resident captures. Added in DB version 7 (MIGRATION_6_7).
    @ColumnInfo(defaultValue = "") val participantId: String = "",
    val operatorId: String,
    val captureMode: String,
    val fingerType: String,
    val hand: String,
    val imageFilePath: String,
    val imageChecksum: String,
    val cameraModel: String,
    val cameraResolution: String,
    val deviceModel: String,
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val encryptedSessionKey: String,
    val iv: String,
    val hmac: String,
    val thumbprint: String
)