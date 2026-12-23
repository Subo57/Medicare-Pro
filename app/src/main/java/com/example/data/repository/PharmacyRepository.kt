package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.DailyMetricEntity
import com.example.data.local.DatabaseSeeder
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.RecentTransactionEntity
import com.example.data.local.StockAuditLogEntity
import com.example.domain.PharmacyFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class PharmacyRepository(private val database: AppDatabase) {
    private val medicineDao = database.medicineDao()
    private val batchDao = database.batchDao()
    private val auditDao = database.auditLogDao()
    private val metricsDao = database.metricsDao()
    private val settingsDao = database.settingsDao()

    val medicinesWithBatches: Flow<List<MedicineWithBatches>> =
        medicineDao.observeMedicinesWithBatches()

    val allActiveBatches: Flow<List<MedicineBatchEntity>> =
        batchDao.observeAllActiveBatches()

    val recentAuditLogs: Flow<List<StockAuditLogEntity>> =
        auditDao.observeRecentLogs()

    val allMetrics: Flow<List<DailyMetricEntity>> =
        metricsDao.observeAllMetrics()

    val recentTransactions: Flow<List<RecentTransactionEntity>> =
        metricsDao.observeRecentTransactions()

    val settings: Flow<PharmacySettingsEntity?> =
        settingsDao.observeSettings()

    fun observeMedicineDetail(medicineId: Long): Flow<MedicineWithBatches?> =
        medicineDao.observeMedicineWithBatches(medicineId)

    fun observeAuditForMedicine(medicineId: Long): Flow<List<StockAuditLogEntity>> =
        auditDao.observeLogsForMedicine(medicineId)

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        DatabaseSeeder.seedIfEmpty(database)
    }

    suspend fun saveMedicine(
        medicine: MedicineEntity,
        initialBatch: MedicineBatchEntity? = null
    ): Long = withContext(Dispatchers.IO) {
        database.withTransaction {
            val isNew = medicine.id == 0L
            val savedId = if (isNew) {
                medicineDao.insertMedicine(medicine)
            } else {
                medicineDao.updateMedicine(medicine.copy(updatedAt = System.currentTimeMillis()))
                medicine.id
            }

            if (isNew && initialBatch != null) {
                val batchId = batchDao.insertBatch(initialBatch.copy(medicineId = savedId))
                auditDao.insertLog(
                    StockAuditLogEntity(
                        medicineId = savedId,
                        medicineName = medicine.name,
                        batchId = batchId,
                        batchNumber = initialBatch.batchNumber,
                        actionType = "MEDICINE_CREATED",
                        previousQty = 0,
                        newQty = initialBatch.availableStock,
                        deltaQty = initialBatch.availableStock,
                        reason = "New medicine added with opening batch"
                    )
                )
            } else {
                auditDao.insertLog(
                    StockAuditLogEntity(
                        medicineId = savedId,
                        medicineName = medicine.name,
                        batchId = null,
                        batchNumber = "—",
                        actionType = if (isNew) "MEDICINE_CREATED" else "MEDICINE_UPDATED",
                        previousQty = 0,
                        newQty = 0,
                        deltaQty = 0,
                        reason = if (isNew) "New medicine master created" else "Medicine details updated"
                    )
                )
            }
            savedId
        }
    }

    suspend fun deleteMedicine(medicine: MedicineEntity, totalStock: Int) = withContext(Dispatchers.IO) {
        database.withTransaction {
            auditDao.insertLog(
                StockAuditLogEntity(
                    medicineId = null,
                    medicineName = medicine.name,
                    batchId = null,
                    batchNumber = "ALL",
                    actionType = "MEDICINE_DELETED",
                    previousQty = totalStock,
                    newQty = 0,
                    deltaQty = -totalStock,
                    reason = "Medicine record removed by user"
                )
            )
            medicineDao.deleteMedicine(medicine)
        }
    }

    suspend fun saveBatch(
        medicineName: String,
        batch: MedicineBatchEntity
    ): Long = withContext(Dispatchers.IO) {
        database.withTransaction {
            val isNew = batch.id == 0L
            val previousQty = if (isNew) 0 else batchDao.getBatchById(batch.id)?.availableStock ?: 0
            val savedId = if (isNew) {
                batchDao.insertBatch(batch)
            } else {
                batchDao.updateBatch(batch.copy(updatedAt = System.currentTimeMillis()))
                batch.id
            }
            auditDao.insertLog(
                StockAuditLogEntity(
                    medicineId = batch.medicineId,
                    medicineName = medicineName,
                    batchId = savedId,
                    batchNumber = batch.batchNumber,
                    actionType = if (isNew) "BATCH_CREATED" else "BATCH_UPDATED",
                    previousQty = previousQty,
                    newQty = batch.availableStock,
                    deltaQty = batch.availableStock - previousQty,
                    reason = if (isNew) "New batch received (${batch.supplierName.ifBlank { "Manual" }})" else "Batch details updated"
                )
            )
            savedId
        }
    }

    suspend fun adjustBatchStock(
        medicineName: String,
        batch: MedicineBatchEntity,
        newQty: Int,
        actionType: String,
        reason: String,
        markDisposedOrReturned: Boolean = false
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val clampedQty = newQty.coerceAtLeast(0)
            val prevQty = batch.availableStock
            val delta = clampedQty - prevQty
            batchDao.updateBatch(
                batch.copy(
                    availableStock = clampedQty,
                    isDisposedOrReturned = markDisposedOrReturned || batch.isDisposedOrReturned,
                    updatedAt = System.currentTimeMillis()
                )
            )
            auditDao.insertLog(
                StockAuditLogEntity(
                    medicineId = batch.medicineId,
                    medicineName = medicineName,
                    batchId = batch.id,
                    batchNumber = batch.batchNumber,
                    actionType = actionType,
                    previousQty = prevQty,
                    newQty = clampedQty,
                    deltaQty = delta,
                    reason = reason.ifBlank { "Manual stock adjustment" }
                )
            )
            if (markDisposedOrReturned && prevQty > 0) {
                metricsDao.insertTransaction(
                    RecentTransactionEntity(
                        invoiceRef = "EXP-${batch.batchNumber}",
                        partyName = "$medicineName (${batch.batchNumber})",
                        txnType = if (actionType == "SUPPLIER_RETURN") "RETURN" else "ADJUSTMENT",
                        amount = prevQty * batch.purchasePrice,
                        paymentMode = "Internal",
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    suspend fun deleteBatch(medicineName: String, batch: MedicineBatchEntity) = withContext(Dispatchers.IO) {
        database.withTransaction {
            auditDao.insertLog(
                StockAuditLogEntity(
                    medicineId = batch.medicineId,
                    medicineName = medicineName,
                    batchId = null,
                    batchNumber = batch.batchNumber,
                    actionType = "BATCH_DELETED",
                    previousQty = batch.availableStock,
                    newQty = 0,
                    deltaQty = -batch.availableStock,
                    reason = "Batch record deleted"
                )
            )
            batchDao.deleteBatch(batch)
        }
    }

    suspend fun updateSettings(settings: PharmacySettingsEntity) = withContext(Dispatchers.IO) {
        settingsDao.upsertSettings(settings.copy(id = 1))
    }

    fun generateInventoryCsv(items: List<MedicineWithBatches>): String {
        val sb = StringBuilder()
        sb.appendLine("Medicine Name,Generic Name,Brand,Manufacturer,Category,Strength,Dosage Form,Pack Size,HSN Code,GST %,Barcode,Rack,Schedule,Batch Number,Expiry Date,Purchase Price,MRP,Selling Price,Available Stock,Status")
        items.forEach { mwb ->
            val m = mwb.medicine
            if (mwb.activeBatches.isEmpty()) {
                sb.appendLine(
                    listOf(
                        m.name, m.genericName, m.brandName, m.manufacturer, m.category,
                        m.strength, m.dosageForm, m.packSize, m.hsnCode, m.defaultGstPercent,
                        m.barcode, m.rackNumber, m.scheduleType, "NO_BATCH", "",
                        0.0, 0.0, 0.0, 0, "NO_STOCK"
                    ).joinToString(",") { escapeCsv(it.toString()) }
                )
            } else {
                mwb.activeBatches.forEach { b ->
                    val status = if (PharmacyFormatters.daysUntil(b.expiryDateMillis) < 0) "EXPIRED_BLOCKED" else "ACTIVE"
                    sb.appendLine(
                        listOf(
                            m.name, m.genericName, m.brandName, m.manufacturer, m.category,
                            m.strength, m.dosageForm, m.packSize, m.hsnCode, b.gstPercent,
                            m.barcode, m.rackNumber, m.scheduleType, b.batchNumber,
                            PharmacyFormatters.formatDate(b.expiryDateMillis),
                            b.purchasePrice, b.mrp, b.sellingPrice, b.availableStock, status
                        ).joinToString(",") { escapeCsv(it.toString()) }
                    )
                }
            }
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
