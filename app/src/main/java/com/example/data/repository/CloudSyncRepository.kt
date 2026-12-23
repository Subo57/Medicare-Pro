package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.data.local.*
import com.example.data.remote.*
import com.example.domain.RolePermissions
import com.example.domain.Stage7Constants
import com.example.domain.Stage7Result
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Local-first backup and multi-branch sync repository.
 * Preserves full JSON snapshot, local device archives, SAF export/import, and Google Drive export.
 */
class CloudSyncRepository(
    private val context: Context,
    private val database: AppDatabase
) {
    private val stage7Dao = database.stage7Dao()

    private data class LocalUser(val uid: String, val email: String)

    private fun currentUserOrNull(): LocalUser? {
        val prefs = context.getSharedPreferences("medicare_cloud_auth_prefs", Context.MODE_PRIVATE)
        val uid = prefs.getString("local_uid", null)?.trim().orEmpty()
        val email = prefs.getString("verified_email", null)?.trim().orEmpty()
        return if (uid.isNotBlank() || email.isNotBlank()) LocalUser(uid, email) else null
    }

    fun currentDeviceId(): String {
        val prefs = context.getSharedPreferences("medicare_cloud_prefs", Context.MODE_PRIVATE)
        val cached = prefs.getString("device_id", null)
        if (!cached.isNullOrBlank()) return cached
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        val generated = if (!androidId.isNullOrBlank()) "dev-$androidId" else "dev-${UUID.randomUUID()}"
        prefs.edit().putString("device_id", generated).apply()
        return generated
    }

    private fun deviceDisplayName(): String =
        listOfNotNull(Build.MANUFACTURER, Build.MODEL)
            .joinToString(" ")
            .trim()
            .ifBlank { "Android Device" }

    private fun deviceBackupDir(): File = File(context.filesDir, "device_backups").apply { mkdirs() }

    fun listDeviceBackups(): List<File> =
        deviceBackupDir().listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    /**
     * Builds a clean JSON snapshot of the user's pharmacy data (excluding passwords, PIN hashes,
     * and auth tokens) for private backup to their own Google account and/or device.
     */
    suspend fun buildPersonalSyncSnapshot(userEmail: String? = currentUserOrNull()?.email): PersonalSyncSnapshot =
        withContext(Dispatchers.IO) {
            val q = database.analyticsQueryDao()
            val settings = database.settingsDao().getSettingsOnce()
            val medicines = q.getAllMedicines()
            val batches = q.getAllBatches()
            val sales = q.getAllSalesInvoices()
            val purchases = q.getAllPurchaseInvoices()
            val suppliers = q.getAllSuppliers()
            val customers = database.customerDao().getAllCustomersOnce()
            val customerPayments = database.customerStage4Dao().getAllPaymentsOnce()
            val prescriptions = database.prescriptionDao().getAllPrescriptionsOnce()
            val reminders = database.prescriptionDao().getAllRemindersOnce()
            val expenses = database.expenseDao().getAllExpensesOnce()
            val employees = database.employeeDao().getAllEmployeesOnce()
            val branches = stage7Dao.getAllBranchesOnce()
            val now = System.currentTimeMillis()

            val root = JSONObject().apply {
                put("app", "MediCare Pro")
                put("schemaVersion", 7)
                put("syncedAtMillis", now)
                put("deviceId", currentDeviceId())
                put("deviceName", deviceDisplayName())
                put("ownerEmail", userEmail.orEmpty())
                put("pharmacyName", settings?.pharmacyName.orEmpty())
                put("branches", JSONArray().apply {
                    branches.forEach { b ->
                        put(JSONObject().apply {
                            put("branchCode", b.branchCode)
                            put("branchName", b.branchName)
                            put("city", b.city)
                            put("status", b.status)
                        })
                    }
                })
                put("medicines", JSONArray().apply {
                    medicines.forEach { m ->
                        put(JSONObject().apply {
                            put("id", m.id); put("name", m.name); put("genericName", m.genericName)
                            put("barcode", m.barcode); put("hsnCode", m.hsnCode); put("gstPercent", m.defaultGstPercent)
                            put("minStockLevel", m.minStockLevel); put("scheduleType", m.scheduleType)
                        })
                    }
                })
                put("batches", JSONArray().apply {
                    batches.forEach { b ->
                        put(JSONObject().apply {
                            put("id", b.id); put("medicineId", b.medicineId); put("batchNumber", b.batchNumber)
                            put("quantity", b.availableStock); put("mrp", b.mrp); put("sellingPrice", b.sellingPrice)
                            put("purchasePrice", b.purchasePrice); put("expiryDateMillis", b.expiryDateMillis)
                        })
                    }
                })
                put("salesInvoices", JSONArray().apply {
                    sales.forEach { s ->
                        put(JSONObject().apply {
                            put("invoiceNumber", s.invoiceNumber); put("customerName", s.customerName)
                            put("grandTotalPaise", s.grandTotalPaise); put("amountPaidPaise", s.amountPaidPaise)
                            put("paymentStatus", s.paymentStatus); put("createdAt", s.createdAt)
                        })
                    }
                })
                put("purchaseInvoices", JSONArray().apply {
                    purchases.forEach { p ->
                        put(JSONObject().apply {
                            put("purchaseEntryNumber", p.purchaseEntryNumber); put("supplierName", p.supplierName)
                            put("grandTotalPaise", p.grandTotalPaise); put("amountPaidPaise", p.amountPaidPaise)
                            put("paymentStatus", p.paymentStatus); put("purchaseDateMillis", p.purchaseDateMillis)
                        })
                    }
                })
                put("suppliers", JSONArray().apply {
                    suppliers.forEach { sp ->
                        put(JSONObject().apply {
                            put("name", sp.name); put("mobile", sp.mobile); put("gstin", sp.gstin)
                            put("currentBalancePaise", sp.currentBalancePaise)
                        })
                    }
                })
                put("customers", JSONArray().apply {
                    customers.forEach { c ->
                        put(JSONObject().apply {
                            put("id", c.id); put("name", c.name); put("mobile", c.mobile)
                            put("customerType", c.customerType); put("outstandingBalancePaise", c.outstandingBalancePaise)
                            put("creditLimitPaise", c.creditLimitPaise); put("isActive", c.isActive)
                        })
                    }
                })
                put("customerPayments", JSONArray().apply {
                    customerPayments.forEach { p ->
                        put(JSONObject().apply {
                            put("paymentNumber", p.paymentNumber); put("customerId", p.customerId)
                            put("amountPaise", p.amountPaise); put("paymentMode", p.paymentMode)
                        })
                    }
                })
                put("prescriptions", JSONArray().apply {
                    prescriptions.forEach { rx ->
                        put(JSONObject().apply {
                            put("prescriptionNumber", rx.prescriptionNumber); put("patientName", rx.patientName)
                            put("doctorName", rx.doctorName); put("category", rx.category); put("status", rx.status)
                        })
                    }
                })
                put("refillReminders", JSONArray().apply {
                    reminders.forEach { r ->
                        put(JSONObject().apply {
                            put("customerName", r.customerName); put("medicineName", r.medicineName)
                            put("reminderDateMillis", r.reminderDateMillis); put("status", r.status)
                        })
                    }
                })
                put("expenses", JSONArray().apply {
                    expenses.forEach { e ->
                        put(JSONObject().apply {
                            put("expenseNumber", e.expenseNumber); put("title", e.title)
                            put("categoryName", e.categoryName); put("amountPaise", e.amountPaise)
                        })
                    }
                })
                put("employees", JSONArray().apply {
                    employees.forEach { emp ->
                        put(JSONObject().apply {
                            put("employeeCode", emp.employeeCode); put("fullName", emp.fullName)
                            put("designation", emp.designation); put("monthlySalaryPaise", emp.monthlySalaryPaise)
                        })
                    }
                })
            }

            val totalRecords = medicines.size + batches.size + sales.size + purchases.size +
                suppliers.size + customers.size + customerPayments.size + prescriptions.size +
                reminders.size + expenses.size + employees.size + branches.size
            val summary = "${medicines.size} meds · ${sales.size} sales · ${purchases.size} purchases · ${customers.size} customers · ${suppliers.size} suppliers"
            PersonalSyncSnapshot(
                json = root.toString(),
                totalRecords = totalRecords,
                summary = summary,
                pharmacyName = settings?.pharmacyName.orEmpty(),
                createdAtMillis = now
            )
        }

    /**
     * Saves a local JSON backup directly onto this device and updates the GLOBAL sync checkpoint
     * so offline users always have their data saved when tapping Sync Now.
     */
    suspend fun saveBackupToDevice(
        updateCheckpoint: Boolean = true
    ): Result<DeviceBackupResult> = withContext(Dispatchers.IO) {
        try {
            val snap = buildPersonalSyncSnapshot(currentUserOrNull()?.email)
            val dir = deviceBackupDir()
            val latestFile = File(dir, "medicare_sync_latest.json")
            latestFile.writeText(snap.json, Charsets.UTF_8)
            val archiveFile = File(dir, "medicare_backup_${snap.createdAtMillis}.json")
            archiveFile.writeText(snap.json, Charsets.UTF_8)

            // Keep only the 5 newest timestamped archives alongside latest
            val archives = dir.listFiles { f -> f.name.startsWith("medicare_backup_") && f.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            archives.drop(5).forEach { runCatching { it.delete() } }

            if (updateCheckpoint) {
                val org = stage7Dao.getPrimaryOrganization() ?: run {
                    stage7Dao.ensureDefaultOrgAndBranchSeeded(database.settingsDao().getSettingsOnce())
                    stage7Dao.getPrimaryOrganization()!!
                }
                val prev = stage7Dao.getCheckpoint(org.id, "GLOBAL")
                stage7Dao.upsertCheckpoint(
                    SyncCheckpointEntity(
                        id = prev?.id ?: 0L,
                        orgId = org.id,
                        scopeKey = "GLOBAL",
                        lastPulledAtMillis = prev?.lastPulledAtMillis ?: 0L,
                        lastPushedAtMillis = snap.createdAtMillis,
                        lastSuccessfulSyncAtMillis = snap.createdAtMillis,
                        lastSyncedDocCount = snap.totalRecords,
                        lastSyncStatus = "LOCAL_SAVED",
                        lastError = null,
                        updatedAt = snap.createdAtMillis
                    )
                )
            }
            Result.success(
                DeviceBackupResult(
                    fileName = latestFile.name,
                    path = latestFile.absolutePath,
                    totalRecords = snap.totalRecords,
                    sizeBytes = latestFile.length(),
                    summary = snap.summary,
                    savedAtMillis = snap.createdAtMillis
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Exports the full pharmacy backup JSON to a user-selected device location (Downloads / Documents / Drive)
     * via Android's zero-permission Storage Access Framework.
     */
    suspend fun exportLatestBackupToUri(targetUri: Uri): Result<DeviceBackupResult> = withContext(Dispatchers.IO) {
        try {
            val snap = buildPersonalSyncSnapshot(currentUserOrNull()?.email)
            val bytes = snap.json.toByteArray(Charsets.UTF_8)
            val out = context.contentResolver.openOutputStream(targetUri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open selected folder for saving."))
            out.use { it.write(bytes); it.flush() }

            // Also update internal latest device copy + checkpoint
            val latestFile = File(deviceBackupDir(), "medicare_sync_latest.json")
            latestFile.writeBytes(bytes)
            val org = stage7Dao.getPrimaryOrganization() ?: run {
                stage7Dao.ensureDefaultOrgAndBranchSeeded(database.settingsDao().getSettingsOnce())
                stage7Dao.getPrimaryOrganization()!!
            }
            val prev = stage7Dao.getCheckpoint(org.id, "GLOBAL")
            stage7Dao.upsertCheckpoint(
                SyncCheckpointEntity(
                    id = prev?.id ?: 0L,
                    orgId = org.id,
                    scopeKey = "GLOBAL",
                    lastPulledAtMillis = prev?.lastPulledAtMillis ?: 0L,
                    lastPushedAtMillis = snap.createdAtMillis,
                    lastSuccessfulSyncAtMillis = snap.createdAtMillis,
                    lastSyncedDocCount = snap.totalRecords,
                    lastSyncStatus = "LOCAL_SAVED",
                    lastError = null,
                    updatedAt = snap.createdAtMillis
                )
            )
            Result.success(
                DeviceBackupResult(
                    fileName = "medicare_backup_${snap.createdAtMillis}.json",
                    path = targetUri.toString(),
                    totalRecords = snap.totalRecords,
                    sizeBytes = bytes.size.toLong(),
                    summary = snap.summary,
                    savedAtMillis = snap.createdAtMillis
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Creates a temporary JSON backup file in cache for sharing directly to Google Drive.
     */
    suspend fun createLatestBackupFile(): Result<File> = withContext(Dispatchers.IO) {
        try {
            val snap = buildPersonalSyncSnapshot(currentUserOrNull()?.email)
            val cacheDir = File(context.cacheDir, "backups").apply { mkdirs() }
            val file = File(cacheDir, "medicare_pro_backup_${System.currentTimeMillis()}.json")
            file.writeText(snap.json, Charsets.UTF_8)
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Launches an Android intent to upload or save the backup directly to the user's Google Drive account.
     */
    fun exportToGoogleDrive(activityContext: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            activityContext,
            "${activityContext.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "MediCare Pro Database Backup")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val driveIntent = Intent(sendIntent).apply {
            setPackage("com.google.android.apps.docs")
        }
        val target = if (activityContext.packageManager.resolveActivity(driveIntent, 0) != null) {
            driveIntent
        } else {
            Intent.createChooser(sendIntent, "Save to Google Drive Account")
        }
        activityContext.startActivity(target)
    }

    /**
     * Imports a previously exported full backup `.json` or `.csv` file from local device storage
     * (e.g. `Documents/Medicare Pro`) or Google Drive into the Room database idempotently.
     */
    suspend fun importBackupFromUri(sourceUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        val manager = com.example.utils.LocalDriveAutoBackupManager(context) { database }
        manager.restoreFromUri(sourceUri).map { it.totalRestored }
    }

    suspend fun importBackupWithSummaryFromUri(sourceUri: Uri): Result<com.example.utils.LocalRestoreResult> =
        withContext(Dispatchers.IO) {
            val manager = com.example.utils.LocalDriveAutoBackupManager(context) { database }
            manager.restoreFromUri(sourceUri)
        }

    private suspend fun importLegacyJsonBackupFromUri(sourceUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val stream = context.contentResolver.openInputStream(sourceUri)
                ?: return@withContext Result.failure(IllegalStateException("Unable to open selected backup file."))
            val jsonStr = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (jsonStr.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Selected backup file is empty."))
            }
            val root = JSONObject(jsonStr)
            var restoredCount = 0

            // 1. Branches - only import missing branches
            if (root.has("branches")) {
                val branchesArr = root.getJSONArray("branches")
                val org = stage7Dao.getPrimaryOrganization()
                val orgId = org?.id ?: 1L
                for (i in 0 until branchesArr.length()) {
                    val bObj = branchesArr.getJSONObject(i)
                    val code = bObj.optString("branchCode").trim().ifBlank { "BR_${i + 1}" }
                    val name = bObj.optString("branchName").trim().ifBlank { "Branch ${i + 1}" }
                    val city = bObj.optString("city", "Mumbai")
                    val status = bObj.optString("status", "ACTIVE")
                    val existing = stage7Dao.getBranchByCode(orgId, code)
                    if (existing == null) {
                        stage7Dao.insertBranch(
                            BranchEntity(
                                id = 0L,
                                orgId = orgId,
                                branchCode = code,
                                branchName = name,
                                city = city,
                                stateName = "Maharashtra",
                                isPrimary = i == 0,
                                status = status,
                                createdAt = System.currentTimeMillis(),
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        restoredCount++
                    }
                }
            }

            // 2. Customers - only import missing customers (match by mobile or name)
            if (root.has("customers")) {
                val arr = root.getJSONArray("customers")
                val existingCusts = database.customerDao().getAllCustomersOnce()
                val existingNames = existingCusts.map { it.name.trim().lowercase(java.util.Locale.ROOT) }.toMutableSet()
                val existingMobiles = existingCusts.filter { it.mobile.isNotBlank() }.map { it.mobile.trim() }.toMutableSet()

                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("name").trim()
                    val mobile = obj.optString("mobile").trim()
                    if (name.isNotBlank()) {
                        val nameKey = name.lowercase(java.util.Locale.ROOT)
                        val alreadyExists = nameKey in existingNames || (mobile.isNotBlank() && mobile in existingMobiles)
                        if (!alreadyExists) {
                            database.customerDao().insertCustomer(
                                CustomerEntity(
                                    id = 0L,
                                    name = name,
                                    mobile = mobile,
                                    customerType = obj.optString("customerType", "REGULAR"),
                                    outstandingBalancePaise = obj.optLong("outstandingBalancePaise", 0L),
                                    creditLimitPaise = obj.optLong("creditLimitPaise", 500000L),
                                    isActive = obj.optBoolean("isActive", true),
                                    createdAt = System.currentTimeMillis(),
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            existingNames.add(nameKey)
                            if (mobile.isNotBlank()) existingMobiles.add(mobile)
                            restoredCount++
                        }
                    }
                }
            }

            // 3. Suppliers - only import missing suppliers (match by name, mobile, or GSTIN)
            if (root.has("suppliers")) {
                val arr = root.getJSONArray("suppliers")
                val existingSuppliers = database.supplierDao().getAllSuppliersOnce()
                val existingNames = existingSuppliers.map { it.name.trim().lowercase(java.util.Locale.ROOT) }.toMutableSet()
                val existingMobiles = existingSuppliers.filter { it.mobile.isNotBlank() }.map { it.mobile.trim() }.toMutableSet()
                val existingGstins = existingSuppliers.filter { it.gstin.isNotBlank() }.map { it.gstin.trim().uppercase(java.util.Locale.ROOT) }.toMutableSet()

                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("name").trim()
                    val mobile = obj.optString("mobile").trim()
                    val gstin = obj.optString("gstin").trim().uppercase(java.util.Locale.ROOT)
                    if (name.isNotBlank()) {
                        val nameKey = name.lowercase(java.util.Locale.ROOT)
                        val alreadyExists = nameKey in existingNames ||
                            (mobile.isNotBlank() && mobile in existingMobiles) ||
                            (gstin.isNotBlank() && gstin in existingGstins)
                        if (!alreadyExists) {
                            database.supplierDao().insertSupplier(
                                SupplierEntity(
                                    id = 0L,
                                    name = name,
                                    mobile = mobile,
                                    gstin = gstin,
                                    currentBalancePaise = obj.optLong("currentBalancePaise", 0L),
                                    createdAt = System.currentTimeMillis(),
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            existingNames.add(nameKey)
                            if (mobile.isNotBlank()) existingMobiles.add(mobile)
                            if (gstin.isNotBlank()) existingGstins.add(gstin)
                            restoredCount++
                        }
                    }
                }
            }

            // 4. Medicines & Batches - only import missing items
            val existingMeds = database.medicineDao().getAllMedicinesOnce()
            val existingMedByName = existingMeds.associateBy { it.name.trim().lowercase(java.util.Locale.ROOT) }.toMutableMap()
            val existingMedByBarcode = existingMeds.filter { it.barcode.isNotBlank() }.associateBy { it.barcode.trim() }.toMutableMap()
            val medicineIdMap = mutableMapOf<Long, Long>()

            if (root.has("medicines")) {
                val arr = root.getJSONArray("medicines")
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val oldId = obj.optLong("id", 0L)
                    val name = obj.optString("name").trim()
                    val barcode = obj.optString("barcode").trim()
                    if (name.isNotBlank()) {
                        val nameKey = name.lowercase(java.util.Locale.ROOT)
                        val existing = existingMedByName[nameKey] ?: if (barcode.isNotBlank()) existingMedByBarcode[barcode] else null
                        if (existing != null) {
                            // Already present in inventory - do NOT insert duplicate! Link old ID to existing ID
                            if (oldId > 0L) medicineIdMap[oldId] = existing.id
                        } else {
                            // Missing medicine - insert only this missing item
                            val newMed = MedicineEntity(
                                id = 0L,
                                name = name,
                                genericName = obj.optString("genericName", ""),
                                brandName = obj.optString("brandName", ""),
                                manufacturer = obj.optString("manufacturer", "Standard Pharma"),
                                category = obj.optString("category", "General"),
                                composition = obj.optString("composition", ""),
                                strength = obj.optString("strength", ""),
                                dosageForm = obj.optString("dosageForm", "Tablet"),
                                packSize = obj.optString("packSize", "10s"),
                                hsnCode = obj.optString("hsnCode", "3004"),
                                defaultGstPercent = obj.optDouble("gstPercent", 12.0),
                                barcode = barcode,
                                minStockLevel = obj.optInt("minStockLevel", 10),
                                rackNumber = obj.optString("rackNumber", "A1"),
                                prescriptionRequired = obj.optBoolean("prescriptionRequired", false),
                                scheduleType = obj.optString("scheduleType", "OTC"),
                                createdAt = System.currentTimeMillis(),
                                updatedAt = System.currentTimeMillis()
                            )
                            val newId = database.medicineDao().insertMedicine(newMed)
                            val createdMed = newMed.copy(id = newId)
                            existingMedByName[nameKey] = createdMed
                            if (barcode.isNotBlank()) existingMedByBarcode[barcode] = createdMed
                            if (oldId > 0L) medicineIdMap[oldId] = newId
                            restoredCount++
                        }
                    }
                }
            }

            if (root.has("batches")) {
                val arr = root.getJSONArray("batches")
                val existingBatches = database.batchDao().getAllBatchesOnce()
                val existingBatchKeys = existingBatches.map {
                    Pair(it.medicineId, it.batchNumber.trim().lowercase(java.util.Locale.ROOT))
                }.toMutableSet()

                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val oldMedId = obj.optLong("medicineId", 0L)
                    val targetMedId = medicineIdMap[oldMedId] ?: oldMedId
                    val batchNumber = obj.optString("batchNumber").trim()
                    if (batchNumber.isNotBlank() && targetMedId > 0L) {
                        val batchKey = Pair(targetMedId, batchNumber.lowercase(java.util.Locale.ROOT))
                        if (batchKey !in existingBatchKeys) {
                            // Missing batch - restore only this missing batch into stocks
                            database.batchDao().insertBatch(
                                MedicineBatchEntity(
                                    id = 0L,
                                    medicineId = targetMedId,
                                    batchNumber = batchNumber,
                                    manufacturingDateMillis = obj.optLong("manufacturingDateMillis", System.currentTimeMillis() - 30L * 86400000L),
                                    expiryDateMillis = obj.optLong("expiryDateMillis", System.currentTimeMillis() + 180L * 86400000L),
                                    purchasePrice = obj.optDouble("purchasePrice", 35.0),
                                    mrp = obj.optDouble("mrp", 50.0),
                                    sellingPrice = obj.optDouble("sellingPrice", 45.0),
                                    gstPercent = obj.optDouble("gstPercent", 12.0),
                                    supplierName = obj.optString("supplierName", "Primary Distributor"),
                                    availableStock = obj.optInt("quantity", 100),
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            existingBatchKeys.add(batchKey)
                            restoredCount++
                        }
                    }
                }
            }

            // 5. Expenses - only import missing expenses
            if (root.has("expenses")) {
                val arr = root.getJSONArray("expenses")
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val title = obj.optString("title").trim()
                    val expNo = obj.optString("expenseNumber").trim().ifBlank { "EXP_${System.currentTimeMillis()}_$i" }
                    if (title.isNotBlank()) {
                        val alreadyExists = database.expenseDao().countByNumber(expNo) > 0
                        if (!alreadyExists) {
                            database.expenseDao().insertExpense(
                                ExpenseEntity(
                                    id = 0L,
                                    expenseNumber = expNo,
                                    title = title,
                                    categoryName = obj.optString("categoryName", "Operational"),
                                    amountPaise = obj.optLong("amountPaise", 0L),
                                    expenseDateMillis = obj.optLong("expenseDateMillis", System.currentTimeMillis()),
                                    paymentMode = "CASH",
                                    createdBy = "Backup Restore",
                                    createdAt = System.currentTimeMillis()
                                )
                            )
                            restoredCount++
                        }
                    }
                }
            }

            Result.success(restoredCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeCloudOrganizations(userId: String): Flow<Result<List<FsOrganization>>> =
        flowOf(Result.success(emptyList()))

    suspend fun ensureCloudOrgInitialized(): Result<OrganizationEntity> = withContext(Dispatchers.IO) {
        val existing = stage7Dao.getPrimaryOrganization()
        if (existing != null) Result.success(existing)
        else Result.failure(IllegalStateException("Organization not yet seeded."))
    }

    suspend fun syncNow(): Result<SyncCycleReport> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val backupResult = saveBackupToDevice(updateCheckpoint = true)
        val duration = System.currentTimeMillis() - started
        backupResult.map { res ->
            SyncCycleReport(
                pushedCount = 0,
                pulledCount = 0,
                conflictsDetected = 0,
                failedCount = 0,
                durationMs = duration,
                savedToEmail = currentUserOrNull()?.email.orEmpty(),
                savedRecordCount = res.totalRecords,
                savedToDevice = true
            )
        }
    }

    /**
     * Explicit user-driven conflict resolution (never silent overwrite).
     */
    suspend fun resolveConflict(
        conflictId: Long,
        resolution: String, // KEEP_LOCAL, ACCEPT_CLOUD, MERGE_NOTES
        note: String,
        actorName: String,
        actorRole: String
    ): Stage7Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canResolveSyncConflicts(actorRole)) {
            return@withContext Stage7Result.Error("Only Owners or Inventory Managers can resolve sync conflicts.")
        }
        val conflict = stage7Dao.getConflictById(conflictId)
            ?: return@withContext Stage7Result.Error("Conflict record not found.")
        if (conflict.status != "OPEN") {
            return@withContext Stage7Result.Error("This conflict has already been resolved.")
        }
        val now = System.currentTimeMillis()
        val mappedStatus = when (resolution.uppercase()) {
            "KEEP_LOCAL" -> "RESOLVED_LOCAL"
            "ACCEPT_CLOUD" -> "RESOLVED_CLOUD"
            "MERGE_NOTES" -> "MERGED"
            else -> return@withContext Stage7Result.Error("Invalid resolution option: $resolution")
        }

        stage7Dao.updateConflict(
            conflict.copy(
                status = mappedStatus,
                resolvedBy = actorName,
                resolutionNote = note.trim().ifBlank { "Resolved as $resolution" },
                resolvedAtMillis = now
            )
        )

        conflict.syncRecordId?.let { recId ->
            val rec = stage7Dao.getPendingOrFailedSyncRecords(200).firstOrNull { it.id == recId }
                ?: return@let
            val nextVer = maxOf(conflict.localVersion, conflict.cloudVersion) + 1
            if (mappedStatus == "RESOLVED_LOCAL" || mappedStatus == "MERGED") {
                val mergedPayload = if (mappedStatus == "MERGED" && note.isNotBlank()) {
                    runCatching {
                        JSONObject(rec.payloadJson).put("mergeNote", note.trim()).toString()
                    }.getOrDefault(rec.payloadJson)
                } else rec.payloadJson
                stage7Dao.updateSyncRecord(
                    rec.copy(
                        payloadJson = mergedPayload,
                        payloadHash = Stage7Constants.sha256Hex(mergedPayload),
                        clientVersion = nextVer,
                        syncStatus = "PENDING",
                        lastError = null,
                        updatedAt = now
                    )
                )
            } else {
                stage7Dao.updateSyncRecord(
                    rec.copy(
                        syncStatus = "SYNCED",
                        syncedAtMillis = now,
                        lastError = null,
                        updatedAt = now
                    )
                )
            }
        }

        stage7Dao.insertOrgAuditLog(
            OrganizationAuditLogEntity(
                orgId = conflict.orgId,
                branchId = conflict.branchId,
                branchCode = conflict.branchCode,
                actorUid = currentUserOrNull()?.uid ?: "",
                actorName = actorName,
                actorRole = actorRole,
                module = "CONFLICT",
                action = mappedStatus,
                targetRef = conflict.entityKey,
                summary = "Resolved conflict on ${conflict.entityType} ${conflict.entityKey} via $resolution"
            )
        )
        Stage7Result.Success(Unit)
    }
}

data class PersonalSyncSnapshot(
    val json: String,
    val totalRecords: Int,
    val summary: String,
    val pharmacyName: String,
    val createdAtMillis: Long
)

data class DeviceBackupResult(
    val fileName: String,
    val path: String,
    val totalRecords: Int,
    val sizeBytes: Long,
    val summary: String,
    val savedAtMillis: Long
)

data class SyncCycleReport(
    val pushedCount: Int,
    val pulledCount: Int,
    val conflictsDetected: Int,
    val failedCount: Int,
    val durationMs: Long,
    val savedToEmail: String = "",
    val savedRecordCount: Int = 0,
    val savedToDevice: Boolean = false
)
