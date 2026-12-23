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

data class PurchaseInvoiceFull(
    @Embedded val invoice: PurchaseInvoiceEntity,
    @Relation(parentColumn = "id", entityColumn = "purchaseId")
    val items: List<PurchaseInvoiceItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "purchaseId")
    val allocations: List<SupplierPaymentAllocationEntity>
)

data class PurchaseReturnFull(
    @Embedded val purchaseReturn: PurchaseReturnEntity,
    @Relation(parentColumn = "id", entityColumn = "returnId")
    val items: List<PurchaseReturnItemEntity>
)

data class PurchaseOrderFull(
    @Embedded val order: PurchaseOrderEntity,
    @Relation(parentColumn = "id", entityColumn = "poId")
    val items: List<PurchaseOrderItemEntity>
)

@Dao
interface SupplierDao {
    @Query("SELECT * FROM suppliers ORDER BY isActive DESC, name ASC")
    fun observeAllSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers WHERE isActive = 1 ORDER BY name ASC")
    fun observeActiveSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers WHERE id = :id")
    fun observeSupplierById(id: Long): Flow<SupplierEntity?>

    @Query("SELECT * FROM suppliers WHERE id = :id")
    suspend fun getSupplierById(id: Long): SupplierEntity?

    @Query("SELECT COUNT(*) FROM suppliers")
    suspend fun countSuppliers(): Int

    @Query("SELECT * FROM suppliers")
    suspend fun getAllSuppliersOnce(): List<SupplierEntity>

    @Insert
    suspend fun insertSupplier(supplier: SupplierEntity): Long

    @Update
    suspend fun updateSupplier(supplier: SupplierEntity)

    @Delete
    suspend fun deleteSupplier(supplier: SupplierEntity)

    @Query("SELECT * FROM supplier_ledger WHERE supplierId = :supplierId ORDER BY timestamp DESC, id DESC")
    fun observeLedgerForSupplier(supplierId: Long): Flow<List<SupplierLedgerEntity>>

    @Insert
    suspend fun insertLedgerEntry(entry: SupplierLedgerEntity): Long

    @Query("SELECT COUNT(*) FROM supplier_ledger WHERE supplierId = :supplierId AND entryType != 'OPENING'")
    suspend fun countNonOpeningLedgerEntries(supplierId: Long): Int

    @Query("SELECT COUNT(*) FROM purchase_invoices WHERE supplierId = :supplierId")
    suspend fun countPurchasesForSupplier(supplierId: Long): Int

    @Query("SELECT COUNT(*) FROM purchase_payments WHERE supplierId = :supplierId")
    suspend fun countPaymentsForSupplier(supplierId: Long): Int

    @Query("SELECT COUNT(*) FROM purchase_orders WHERE supplierId = :supplierId")
    suspend fun countOrdersForSupplier(supplierId: Long): Int

    @Query("SELECT COALESCE(SUM(currentBalancePaise), 0) FROM suppliers WHERE isActive = 1 AND currentBalancePaise > 0")
    fun observeTotalPayablePaise(): Flow<Long>
}

@Dao
interface PurchaseDao {
    @Transaction
    @Query("SELECT * FROM purchase_invoices ORDER BY purchaseDateMillis DESC, id DESC")
    fun observeAllPurchases(): Flow<List<PurchaseInvoiceFull>>

    @Transaction
    @Query("SELECT * FROM purchase_invoices WHERE id = :id")
    fun observePurchaseById(id: Long): Flow<PurchaseInvoiceFull?>

    @Transaction
    @Query("SELECT * FROM purchase_invoices WHERE id = :id")
    suspend fun getPurchaseFullById(id: Long): PurchaseInvoiceFull?

    @Transaction
    @Query("SELECT * FROM purchase_invoices WHERE supplierId = :supplierId ORDER BY purchaseDateMillis DESC, id DESC")
    fun observePurchasesForSupplier(supplierId: Long): Flow<List<PurchaseInvoiceFull>>

    @Query("SELECT COUNT(*) FROM purchase_invoices WHERE purchaseEntryNumber = :entryNumber")
    suspend fun countByEntryNumber(entryNumber: String): Int

    @Insert
    suspend fun insertPurchase(invoice: PurchaseInvoiceEntity): Long

    @Update
    suspend fun updatePurchase(invoice: PurchaseInvoiceEntity)

    @Insert
    suspend fun insertPurchaseItems(items: List<PurchaseInvoiceItemEntity>)

    @Update
    suspend fun updatePurchaseItem(item: PurchaseInvoiceItemEntity)

    @Query("SELECT * FROM purchase_invoice_items WHERE id = :id")
    suspend fun getPurchaseItemById(id: Long): PurchaseInvoiceItemEntity?

    @Query("SELECT * FROM purchase_invoice_items WHERE medicineId = :medicineId ORDER BY id DESC")
    suspend fun getPurchaseItemsForMedicine(medicineId: Long): List<PurchaseInvoiceItemEntity>

    @Query("SELECT * FROM purchase_payments ORDER BY paymentDateMillis DESC, id DESC")
    fun observeAllPayments(): Flow<List<PurchasePaymentEntity>>

    @Query("SELECT * FROM purchase_payments WHERE supplierId = :supplierId ORDER BY paymentDateMillis DESC, id DESC")
    fun observePaymentsForSupplier(supplierId: Long): Flow<List<PurchasePaymentEntity>>

    @Query("SELECT COUNT(*) FROM purchase_payments WHERE idempotencyKey = :key")
    suspend fun countPaymentByIdempotencyKey(key: String): Int

    @Query("SELECT COUNT(*) FROM purchase_payments WHERE paymentNumber = :number")
    suspend fun countPaymentByNumber(number: String): Int

    @Insert
    suspend fun insertPayment(payment: PurchasePaymentEntity): Long

    @Update
    suspend fun updatePayment(payment: PurchasePaymentEntity)

    @Insert
    suspend fun insertAllocation(allocation: SupplierPaymentAllocationEntity)

    @Query("SELECT * FROM supplier_payment_allocations WHERE purchaseId = :purchaseId")
    suspend fun getAllocationsForPurchase(purchaseId: Long): List<SupplierPaymentAllocationEntity>

    @Transaction
    @Query("SELECT * FROM purchase_returns ORDER BY createdAt DESC, id DESC")
    fun observeAllPurchaseReturns(): Flow<List<PurchaseReturnFull>>

    @Transaction
    @Query("SELECT * FROM purchase_returns WHERE purchaseId = :purchaseId ORDER BY createdAt DESC")
    fun observeReturnsForPurchase(purchaseId: Long): Flow<List<PurchaseReturnFull>>

    @Query("SELECT COUNT(*) FROM purchase_returns WHERE debitNoteNumber = :no")
    suspend fun countReturnByDebitNote(no: String): Int

    @Insert
    suspend fun insertPurchaseReturn(ret: PurchaseReturnEntity): Long

    @Update
    suspend fun updatePurchaseReturn(ret: PurchaseReturnEntity)

    @Insert
    suspend fun insertPurchaseReturnItems(items: List<PurchaseReturnItemEntity>)

    @Transaction
    @Query("SELECT * FROM purchase_orders ORDER BY createdAt DESC, id DESC")
    fun observeAllPurchaseOrders(): Flow<List<PurchaseOrderFull>>

    @Transaction
    @Query("SELECT * FROM purchase_orders WHERE id = :poId")
    suspend fun getPurchaseOrderFull(poId: Long): PurchaseOrderFull?

    @Query("SELECT * FROM purchase_order_items WHERE poId = :poId")
    suspend fun getPurchaseOrderItems(poId: Long): List<PurchaseOrderItemEntity>

    @Query("SELECT COUNT(*) FROM purchase_orders WHERE poNumber = :no")
    suspend fun countPoByNumber(no: String): Int

    @Insert
    suspend fun insertPurchaseOrder(po: PurchaseOrderEntity): Long

    @Update
    suspend fun updatePurchaseOrder(po: PurchaseOrderEntity)

    @Insert
    suspend fun insertPurchaseOrderItems(items: List<PurchaseOrderItemEntity>)

    @Update
    suspend fun updatePurchaseOrderItem(item: PurchaseOrderItemEntity)

    @Query("DELETE FROM purchase_order_items WHERE poId = :poId")
    suspend fun clearPurchaseOrderItems(poId: Long)

    @Query("SELECT * FROM medicine_batches WHERE medicineId = :medicineId AND batchNumber = :batchNumber LIMIT 1")
    suspend fun findBatchByMedAndNumber(medicineId: Long, batchNumber: String): MedicineBatchEntity?

    @Query("SELECT * FROM medicine_batches ORDER BY expiryDateMillis ASC")
    fun observeAllBatchesIncludingClosed(): Flow<List<MedicineBatchEntity>>
}

@Dao
interface InventoryControlDao {
    @Query("SELECT * FROM stock_adjustments ORDER BY timestamp DESC, id DESC")
    fun observeAllAdjustments(): Flow<List<StockAdjustmentEntity>>

    @Insert
    suspend fun insertAdjustment(adj: StockAdjustmentEntity): Long

    @Query("SELECT * FROM expiry_disposals ORDER BY timestamp DESC, id DESC")
    fun observeAllDisposals(): Flow<List<ExpiryDisposalEntity>>

    @Insert
    suspend fun insertDisposal(disposal: ExpiryDisposalEntity): Long

    @Query("SELECT * FROM reorder_suggestions ORDER BY status ASC, suggestedQty DESC")
    fun observeReorderSuggestions(): Flow<List<ReorderSuggestionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReorderSuggestion(suggestion: ReorderSuggestionEntity)

    @Query("UPDATE reorder_suggestions SET status = :status, updatedAt = :ts WHERE medicineId = :medicineId")
    suspend fun updateSuggestionStatus(medicineId: Long, status: String, ts: Long = System.currentTimeMillis())

    @Query("SELECT * FROM reorder_suggestions WHERE medicineId = :medicineId")
    suspend fun getSuggestionForMedicine(medicineId: Long): ReorderSuggestionEntity?

    @Query("SELECT COUNT(*) FROM notification_events WHERE dedupeKey = :dedupeKey")
    suspend fun countNotificationByKey(dedupeKey: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNotificationEvent(event: NotificationEventEntity): Long

    @Query("SELECT * FROM notification_events ORDER BY notifiedAt DESC LIMIT 100")
    fun observeRecentNotifications(): Flow<List<NotificationEventEntity>>
}
