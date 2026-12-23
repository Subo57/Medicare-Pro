package com.example.data.remote

import androidx.annotation.Keep

/**
 * Type-safe local/sync organization models.
 */

@Keep
data class FsUserProfile(
    val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val activeOrgId: String = "",
    val defaultRole: String = "OWNER",
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class FsOrganization(
    val id: String = "",
    val orgCode: String = "",
    val name: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val contactEmail: String = "",
    val contactPhone: String = "",
    val gstin: String = "",
    val headOfficeAddress: String = "",
    val stateName: String = "Maharashtra",
    val defaultCurrency: String = "INR",
    val status: String = "ACTIVE",
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class FsOrgMember(
    val id: String = "",
    val orgId: String = "",
    val ownerUid: String = "",
    val memberUid: String = "",
    val memberUids: List<String> = emptyList(),
    val email: String = "",
    val displayName: String = "",
    val role: String = "CASHIER",
    val assignedBranchCodes: List<String> = emptyList(),
    val allBranches: Boolean = false,
    val active: Boolean = true,
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class FsBranch(
    val id: String = "",
    val orgId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val branchCode: String = "",
    val branchName: String = "",
    val address: String = "",
    val city: String = "",
    val stateName: String = "Maharashtra",
    val pincode: String = "",
    val contactNumber: String = "",
    val email: String = "",
    val gstin: String = "",
    val managerName: String = "",
    val operatingHours: String = "",
    val invoicePrefix: String = "",
    val status: String = "ACTIVE",
    val primary: Boolean = false,
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class FsSyncRecord(
    val id: String = "",
    val orgId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val branchCode: String = "MAIN",
    val entityType: String = "",
    val entityKey: String = "",
    val idempotencyKey: String = "",
    val deviceId: String = "",
    val operation: String = "CREATE",
    val payloadJson: String = "{}",
    val clientVersion: Long = 1L,
    val payloadHash: String = "",
    val updatedByUid: String = "",
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class FsSyncConflict(
    val id: String = "",
    val orgId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val branchCode: String = "MAIN",
    val entityType: String = "",
    val entityKey: String = "",
    val localSummary: String = "",
    val cloudSummary: String = "",
    val status: String = "OPEN",
    val resolvedBy: String = "",
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class FsStockTransfer(
    val id: String = "",
    val orgId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val transferNumber: String = "",
    val idempotencyKey: String = "",
    val sourceBranchCode: String = "",
    val destinationBranchCode: String = "",
    val status: String = "DRAFT",
    val totalItems: Long = 0L,
    val totalRequestedQty: Long = 0L,
    val totalReceivedQty: Long = 0L,
    val notes: String = "",
    val requestedBy: String = "",
    val approvedBy: String = "",
    val dispatchedBy: String = "",
    val receivedBy: String = "",
    val version: Long = 1L,
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class FsDeviceRegistration(
    val id: String = "",
    val orgId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val deviceId: String = "",
    val deviceName: String = "",
    val userUid: String = "",
    val userEmail: String = "",
    val branchCode: String = "MAIN",
    val appVersion: String = "1.0",
    val active: Boolean = true,
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

@Keep
data class FsOrganizationAuditLog(
    val id: String = "",
    val orgId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val branchCode: String = "ORG",
    val actorUid: String = "",
    val actorName: String = "",
    val actorRole: String = "OWNER",
    val module: String = "",
    val action: String = "",
    val summary: String = "",
    val createdAt: Long? = null
)
