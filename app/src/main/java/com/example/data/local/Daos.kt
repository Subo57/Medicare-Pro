package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class MedicineWithBatches(
    @Embedded val medicine: MedicineEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "medicineId"
    )
    val batches: List<MedicineBatchEntity>
) {
    val activeBatches: List<MedicineBatchEntity>
        get() = batches.filter { !it.isDisposedOrReturned }.sortedBy { it.expiryDateMillis }

    val sellableStock: Int
        get() = activeBatches
            .filter {
                com.example.domain.PharmacyFormatters.daysUntil(it.expiryDateMillis) >= 0 &&
                    it.batchStatus !in setOf("QUARANTINED", "DAMAGED", "RETURNED", "EXPIRED")
            }
            .sumOf { (it.availableStock - it.reservedQty).coerceAtLeast(0) }

    val totalPhysicalStock: Int
        get() = activeBatches.sumOf { it.availableStock }

    val stockValuePurchase: Double
        get() = activeBatches.sumOf { it.availableStock * it.purchasePrice }

    val stockValueMrp: Double
        get() = activeBatches.sumOf { it.availableStock * it.mrp }

    val earliestExpiryMillis: Long?
        get() = activeBatches.filter { it.availableStock > 0 }.minOfOrNull { it.expiryDateMillis }

    val hasExpiredStock: Boolean
        get() = activeBatches.any {
            it.availableStock > 0 && com.example.domain.PharmacyFormatters.daysUntil(it.expiryDateMillis) < 0
        }

    val lowestMrp: Double
        get() = activeBatches.minOfOrNull { it.mrp } ?: 0.0
}

@Dao
interface MedicineDao {
    @Transaction
    @Query("SELECT * FROM medicines ORDER BY name ASC")
    fun observeMedicinesWithBatches(): Flow<List<MedicineWithBatches>>

    @Transaction
    @Query("SELECT * FROM medicines WHERE id = :medicineId")
    fun observeMedicineWithBatches(medicineId: Long): Flow<MedicineWithBatches?>

    @Query("SELECT * FROM medicines WHERE id = :medicineId")
    suspend fun getMedicineById(medicineId: Long): MedicineEntity?

    @Query("SELECT COUNT(*) FROM medicines")
    suspend fun countMedicines(): Int

    @Query("SELECT * FROM medicines")
    suspend fun getAllMedicinesOnce(): List<MedicineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedicine(medicine: MedicineEntity): Long

    @Update
    suspend fun updateMedicine(medicine: MedicineEntity)

    @Delete
    suspend fun deleteMedicine(medicine: MedicineEntity)
}

@Dao
interface BatchDao {
    @Query("SELECT * FROM medicine_batches WHERE isDisposedOrReturned = 0 ORDER BY expiryDateMillis ASC")
    fun observeAllActiveBatches(): Flow<List<MedicineBatchEntity>>

    @Query("SELECT * FROM medicine_batches WHERE medicineId = :medicineId ORDER BY expiryDateMillis ASC")
    fun observeBatchesForMedicine(medicineId: Long): Flow<List<MedicineBatchEntity>>

    @Query("SELECT * FROM medicine_batches WHERE id = :batchId")
    suspend fun getBatchById(batchId: Long): MedicineBatchEntity?

    @Query("SELECT * FROM medicine_batches")
    suspend fun getAllBatchesOnce(): List<MedicineBatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(batch: MedicineBatchEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatches(batches: List<MedicineBatchEntity>)

    @Update
    suspend fun updateBatch(batch: MedicineBatchEntity)

    @Delete
    suspend fun deleteBatch(batch: MedicineBatchEntity)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM stock_audit_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeRecentLogs(): Flow<List<StockAuditLogEntity>>

    @Query("SELECT * FROM stock_audit_logs WHERE medicineId = :medicineId ORDER BY timestamp DESC")
    fun observeLogsForMedicine(medicineId: Long): Flow<List<StockAuditLogEntity>>

    @Insert
    suspend fun insertLog(log: StockAuditLogEntity): Long
}

@Dao
interface MetricsDao {
    @Query("SELECT * FROM daily_metrics ORDER BY periodType, sortOrder ASC")
    fun observeAllMetrics(): Flow<List<DailyMetricEntity>>

    @Query("SELECT * FROM recent_transactions ORDER BY timestamp DESC LIMIT 20")
    fun observeRecentTransactions(): Flow<List<RecentTransactionEntity>>

    @Insert
    suspend fun insertMetrics(metrics: List<DailyMetricEntity>)

    @Insert
    suspend fun insertTransaction(transaction: RecentTransactionEntity)

    @Insert
    suspend fun insertTransactions(transactions: List<RecentTransactionEntity>)

    @Query("SELECT COUNT(*) FROM daily_metrics")
    suspend fun countMetrics(): Int
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM pharmacy_settings WHERE id = 1")
    fun observeSettings(): Flow<PharmacySettingsEntity?>

    @Query("SELECT * FROM pharmacy_settings WHERE id = 1")
    suspend fun getSettingsOnce(): PharmacySettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: PharmacySettingsEntity)
}
