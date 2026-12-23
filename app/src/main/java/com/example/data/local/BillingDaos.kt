package com.example.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class SalesInvoiceFull(
    @Embedded val invoice: SalesInvoiceEntity,
    @Relation(parentColumn = "id", entityColumn = "invoiceId")
    val items: List<SalesInvoiceItemEntity>,
    @Relation(parentColumn = "id", entityColumn = "invoiceId")
    val payments: List<SalesPaymentEntity>,
    @Relation(parentColumn = "id", entityColumn = "invoiceId")
    val taxBreakdowns: List<TaxBreakdownEntity>
)

data class SalesReturnFull(
    @Embedded val salesReturn: SalesReturnEntity,
    @Relation(parentColumn = "id", entityColumn = "returnId")
    val items: List<SalesReturnItemEntity>
)

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY isWalkIn DESC, name ASC")
    fun observeCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getCustomerById(id: Long): CustomerEntity?

    @Query("SELECT COUNT(*) FROM customers")
    suspend fun countCustomers(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: CustomerEntity): Long

    @Update
    suspend fun updateCustomer(customer: CustomerEntity)

    @Query("SELECT * FROM customers")
    suspend fun getAllCustomersOnce(): List<CustomerEntity>

    @Query("UPDATE customers SET outstandingBalancePaise = outstandingBalancePaise + :deltaDue, totalPurchasesPaise = totalPurchasesPaise + :deltaPurchases WHERE id = :customerId")
    suspend fun adjustCustomerLedger(customerId: Long, deltaDue: Long, deltaPurchases: Long)
}

@Dao
interface InvoiceSequenceDao {
    @Query("SELECT * FROM invoice_sequences WHERE prefixKey = :prefixKey")
    suspend fun getSequence(prefixKey: String): InvoiceSequenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSequence(seq: InvoiceSequenceEntity)
}

@Dao
interface SalesDao {
    @Transaction
    @Query("SELECT * FROM sales_invoices ORDER BY createdAt DESC")
    fun observeAllInvoices(): Flow<List<SalesInvoiceFull>>

    @Transaction
    @Query("SELECT * FROM sales_invoices WHERE id = :invoiceId")
    fun observeInvoiceById(invoiceId: Long): Flow<SalesInvoiceFull?>

    @Transaction
    @Query("SELECT * FROM sales_invoices WHERE id = :invoiceId")
    suspend fun getInvoiceFullById(invoiceId: Long): SalesInvoiceFull?

    @Query("SELECT COUNT(*) FROM sales_invoices WHERE invoiceNumber = :invoiceNumber")
    suspend fun countByInvoiceNumber(invoiceNumber: String): Int

    @Insert
    suspend fun insertInvoice(invoice: SalesInvoiceEntity): Long

    @Update
    suspend fun updateInvoice(invoice: SalesInvoiceEntity)

    @Insert
    suspend fun insertItems(items: List<SalesInvoiceItemEntity>)

    @Update
    suspend fun updateItem(item: SalesInvoiceItemEntity)

    @Query("SELECT * FROM sales_invoice_items WHERE id = :itemId")
    suspend fun getItemById(itemId: Long): SalesInvoiceItemEntity?

    @Insert
    suspend fun insertPayments(payments: List<SalesPaymentEntity>)

    @Insert
    suspend fun insertPayment(payment: SalesPaymentEntity)

    @Insert
    suspend fun insertTaxBreakdowns(rows: List<TaxBreakdownEntity>)

    @Transaction
    @Query("SELECT * FROM sales_returns ORDER BY createdAt DESC")
    fun observeAllReturns(): Flow<List<SalesReturnFull>>

    @Transaction
    @Query("SELECT * FROM sales_returns WHERE invoiceId = :invoiceId ORDER BY createdAt DESC")
    fun observeReturnsForInvoice(invoiceId: Long): Flow<List<SalesReturnFull>>

    @Insert
    suspend fun insertReturn(salesReturn: SalesReturnEntity): Long

    @Insert
    suspend fun insertReturnItems(items: List<SalesReturnItemEntity>)

    @Insert
    suspend fun insertStockMovement(movement: StockMovementEntity)

    @Query("SELECT * FROM stock_movements ORDER BY timestamp DESC LIMIT 200")
    fun observeStockMovements(): Flow<List<StockMovementEntity>>
}
