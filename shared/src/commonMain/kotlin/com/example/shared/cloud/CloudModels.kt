package com.example.shared.cloud

import kotlinx.serialization.Serializable

@Serializable data class CloudPayload(
    val name: String, val icon: String, val color: Long, val goalValue: Int, val goalUnit: String,
    val frequency: String, val repeatDays: String? = null, val reminderTime: String? = null,
    val startTime: String? = null, val endTime: String? = null, val habitType: String,
    val createdAt: Long, val completions: List<CloudCompletion> = emptyList(), val logs: List<CloudLog> = emptyList(),
    val pauseFrom: String? = null, val pauseUntil: String? = null, val archivedFrom: String? = null,
    val plan: com.example.shared.domain.model.HabitPlan? = null,
)
@Serializable data class CloudCompletion(val date: String, val value: Int)
@Serializable data class CloudLog(val id: String, val actionTime: Long, val targetDate: String, val delta: Int, val newValue: Int)
@Serializable data class CloudChange(val id: String, val baseVersion: Long, val mutationId: String, val deleted: Boolean, val payload: CloudPayload? = null)
@Serializable data class CloudRecord(val id: String, val version: Long, val deleted: Boolean, val payload: CloudPayload? = null)
@Serializable data class CloudAccepted(val id: String, val mutationId: String, val version: Long)
@Serializable data class CloudRequest(val cursor: Long, val changes: List<CloudChange>)
@Serializable data class CloudResponse(val cursor: Long, val hasMore: Boolean = false, val records: List<CloudRecord>, val accepted: List<CloudAccepted>, val conflicts: List<CloudRecord>)
@Serializable data class CloudUser(val id: String, val email: String, val name: String)
@Serializable data class CloudAuthResult(val user: CloudUser, val accessToken: String)
@Serializable data class CloudAuthRequest(val email: String, val password: String, val name: String? = null)

enum class CloudPhase { LOCAL_ONLY, READY, SYNCING, OFFLINE, AUTH_REQUIRED, ERROR, CONFLICT }
enum class CloudError { AUTH, ENDPOINT, NETWORK, ACCOUNT_BOUND, SERVER, VALIDATION }
data class CloudStatus(val phase: CloudPhase = CloudPhase.LOCAL_ONLY, val email: String? = null,
    val pending: Int = 0, val conflicts: Int = 0, val lastSyncMillis: Long? = null, val error: CloudError? = null)
data class CloudRuntimeConfig(val allowLocalHttp: Boolean = false, val defaultEndpoint: String = "", val autoSync: Boolean = true)
interface CloudTokenVault { fun read(): String?; fun write(token: String?) }
class MemoryCloudTokenVault : CloudTokenVault {
    private var token: String? = null
    override fun read() = token
    override fun write(token: String?) { this.token = token }
}
