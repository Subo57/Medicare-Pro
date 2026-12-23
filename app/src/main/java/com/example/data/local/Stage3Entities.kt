package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * All Stage 3 financial amounts are stored in exact integer paise (100 paise = ₹1.00)
 * to guarantee zero floating-point drift across purchases, ledgers, and debit notes.
 */
@Entity(
    tableName = "suppliers",
    indices = [
        Index(value = ["name"]),
        Index(value = ["mobile"]),
        Index(value = ["isActive"])
    ]
)
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val companyName: String = "",
    val contactPerson: String = "",
    val mobile: String,
    val altMobile: String = "",
    val email: String = "",
    val address: String = "",
    val city: String = "",
    val stateName: String = "Maharashtra",
    val pinCode: String = "",
    val gstin: String = "",
    val drugLicenseNo: String = "",
    val supplierType: String = "WHOLESALER", // WHOLESALER, DISTRIBUTOR, MANUFACTURER, C&F, GENERIC
    val openingBalancePaise: Long = 0L,
    val currentBalancePaise: Long = 0L, // Positive = payable to supplier; negative = advance
    val paymentTermsDays: Int = 30,
    val leadTimeDays: Int = 2,
    val notes: String = "",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "supplier_ledger",
    foreignKeys = [
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["supplierId"]),
        Index(value = ["timestamp"]),
        Index(value = ["referenceNumber"])
    ]
)
data class SupplierLedgerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val supplierId: Long,
    val entryType: String, // OPENING, PURCHASE, PAYMENT, ADVANCE, DEBIT_NOTE, CREDIT_NOTE, ADJUSTMENT
    val referenceNumber: String,
    val debitPaise: Long = 0L, // Reduces payable (payments, purchase returns)
    val creditPaise: Long = 0L, // Increases payable (opening due, purchase invoices)
    val balanceAfterPaise: Long,
    val notes: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "purchase_invoices",
    foreignKeys = [
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["purchaseEntryNumber"], unique = true),
        Index(value = ["supplierId"]),
        Index(value = ["supplierInvoiceNumber"]),
        Index(value = ["purchaseDateMillis"]),
        Index(value = ["paymentStatus"])
    ]
)
data class PurchaseInvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val purchaseEntryNumber: String,
    val supplierInvoiceNumber: String,
    val supplierId: Long,
    val supplierName: String,
    val supplierGstin: String = "",
    val supplierState: String = "Maharashtra",
    val isInterState: Boolean = false,
    val purchaseDateMillis: Long,
    val invoiceDateMillis: Long,
    val totalItems: Int,
    val totalQuantity: Int,
    val totalFreeQty: Int = 0,
    val subtotalTaxablePaise: Long,
    val discountTotalPaise: Long,
    val cgstTotalPaise: Long,
    val sgstTotalPaise: Long,
    val igstTotalPaise: Long,
    val taxTotalPaise: Long,
    val preRoundTotalPaise: Long,
    val roundOffPaise: Long,
    val grandTotalPaise: Long,
    val amountPaidPaise: Long,
    val balanceDuePaise: Long,
    val paymentStatus: String, // PAID, PARTIAL, CREDIT
    val primaryPaymentMode: String, // CASH, UPI, BANK_TRANSFER, CHEQUE, CREDIT
    val linkedPoId: Long? = null,
    val status: String = "COMPLETED", // COMPLETED, PARTIAL_RETURN, RETURNED
    val notes: String = "",
    val createdBy: String = "Owner (Admin)",
    val branchId: Long = 1L,
    val syncUuid: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "purchase_invoice_items",
    foreignKeys = [
        ForeignKey(
            entity = PurchaseInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["purchaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["purchaseId"]),
        Index(value = ["medicineId"]),
        Index(value = ["batchId"])
    ]
)
data class PurchaseInvoiceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val purchaseId: Long,
    val medicineId: Long,
    val batchId: Long,
    val medicineName: String,
    val manufacturer: String,
    val hsnCode: String,
    val batchNumber: String,
    val mfgDateMillis: Long,
    val expiryDateMillis: Long,
    val quantity: Int,
    val freeQuantity: Int = 0,
    val returnedQty: Int = 0,
    val purchasePricePaise: Long,
    val mrpPaise: Long,
    val sellingPricePaise: Long,
    val discountPercent: String = "0",
    val discountPaise: Long = 0L,
    val gstPercent: String,
    val taxableValuePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val lineTotalPaise: Long
)

@Entity(
    tableName = "purchase_payments",
    foreignKeys = [
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["paymentNumber"], unique = true),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["supplierId"]),
        Index(value = ["paymentDateMillis"])
    ]
)
data class PurchasePaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val paymentNumber: String,
    val supplierId: Long,
    val supplierName: String,
    val paymentMode: String, // CASH, UPI, BANK_TRANSFER, CHEQUE, ADVANCE
    val amountPaise: Long,
    val unallocatedPaise: Long = 0L,
    val referenceNumber: String = "",
    val paymentDateMillis: Long,
    val notes: String = "",
    val recordedBy: String = "Owner (Admin)",
    val idempotencyKey: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "supplier_payment_allocations",
    foreignKeys = [
        ForeignKey(
            entity = PurchasePaymentEntity::class,
            parentColumns = ["id"],
            childColumns = ["paymentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PurchaseInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["purchaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["paymentId"]),
        Index(value = ["purchaseId"])
    ]
)
data class SupplierPaymentAllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val paymentId: Long,
    val purchaseId: Long,
    val allocatedAmountPaise: Long,
    val allocatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "purchase_returns",
    foreignKeys = [
        ForeignKey(
            entity = PurchaseInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["purchaseId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["debitNoteNumber"], unique = true),
        Index(value = ["purchaseId"]),
        Index(value = ["supplierId"]),
        Index(value = ["createdAt"])
    ]
)
data class PurchaseReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val debitNoteNumber: String,
    val purchaseId: Long,
    val purchaseEntryNumber: String,
    val supplierId: Long,
    val supplierName: String,
    val supplierCreditNoteRef: String = "",
    val refundStatus: String = "PENDING", // PENDING, CREDIT_NOTE_RECEIVED, REFUNDED, ADJUSTED
    val reason: String,
    val totalTaxablePaise: Long,
    val totalCgstPaise: Long,
    val totalSgstPaise: Long,
    val totalIgstPaise: Long,
    val totalReturnPaise: Long,
    val totalReturnedUnits: Int,
    val processedBy: String = "Owner (Admin)",
    val notes: String = "",
    val branchId: Long = 1L,
    val syncUuid: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "purchase_return_items",
    foreignKeys = [
        ForeignKey(
            entity = PurchaseReturnEntity::class,
            parentColumns = ["id"],
            childColumns = ["returnId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["returnId"]),
        Index(value = ["purchaseItemId"]),
        Index(value = ["batchId"])
    ]
)
data class PurchaseReturnItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val returnId: Long,
    val purchaseItemId: Long,
    val medicineId: Long,
    val batchId: Long,
    val medicineName: String,
    val batchNumber: String,
    val returnQty: Int,
    val unitPurchasePricePaise: Long,
    val gstPercent: String,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val lineTotalPaise: Long,
    val reason: String
)

@Entity(
    tableName = "purchase_orders",
    foreignKeys = [
        ForeignKey(
            entity = SupplierEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplierId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["poNumber"], unique = true),
        Index(value = ["supplierId"]),
        Index(value = ["status"])
    ]
)
data class PurchaseOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val poNumber: String,
    val supplierId: Long,
    val supplierName: String,
    val status: String = "DRAFT", // DRAFT, APPROVED, SENT, PARTIAL_RECEIVED, RECEIVED, CANCELLED
    val expectedDeliveryMillis: Long,
    val estimatedTotalPaise: Long,
    val notes: String = "",
    val cancelReason: String? = null,
    val createdBy: String = "Owner (Admin)",
    val approvedBy: String? = null,
    val branchId: Long = 1L,
    val syncUuid: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "purchase_order_items",
    foreignKeys = [
        ForeignKey(
            entity = PurchaseOrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["poId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["poId"]),
        Index(value = ["medicineId"])
    ]
)
data class PurchaseOrderItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val poId: Long,
    val medicineId: Long,
    val medicineName: String,
    val requestedQty: Int,
    val receivedQty: Int = 0,
    val expectedPricePaise: Long,
    val gstPercent: String = "12",
    val lineTotalPaise: Long
)

@Entity(
    tableName = "stock_adjustments",
    indices = [
        Index(value = ["medicineId"]),
        Index(value = ["batchId"]),
        Index(value = ["timestamp"])
    ]
)
data class StockAdjustmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val medicineId: Long,
    val medicineName: String,
    val batchId: Long,
    val batchNumber: String,
    val adjustmentType: String, // DAMAGED, EXPIRED, PHYSICAL_COUNT, MISSING, RETURNED, INTERNAL, OTHER
    val previousQty: Int,
    val adjustedQty: Int,
    val qtyDelta: Int,
    val reason: String,
    val authorizedBy: String,
    val notes: String = "",
    val branchId: Long = 1L,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "expiry_disposals",
    indices = [
        Index(value = ["medicineId"]),
        Index(value = ["batchId"]),
        Index(value = ["timestamp"])
    ]
)
data class ExpiryDisposalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val medicineId: Long,
    val medicineName: String,
    val batchId: Long,
    val batchNumber: String,
    val expiryDateMillis: Long,
    val disposedQty: Int,
    val purchaseValuePaise: Long,
    val disposition: String, // QUARANTINED, SUPPLIER_RETURN, DISPOSED
    val reason: String,
    val authorizedBy: String,
    val branchId: Long = 1L,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reorder_suggestions",
    indices = [
        Index(value = ["medicineId"], unique = true),
        Index(value = ["status"])
    ]
)
data class ReorderSuggestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val medicineId: Long,
    val medicineName: String,
    val currentStock: Int,
    val minStock: Int,
    val maxStock: Int,
    val avgDailySales: String,
    val pendingPoQty: Int,
    val suggestedQty: Int,
    val suggestedSupplierId: Long? = null,
    val suggestedSupplierName: String = "",
    val status: String = "OPEN", // OPEN, PO_CREATED, DISMISSED
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "notification_events",
    indices = [
        Index(value = ["dedupeKey"], unique = true),
        Index(value = ["category"])
    ]
)
data class NotificationEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dedupeKey: String,
    val category: String, // LOW_STOCK, OUT_OF_STOCK, EXPIRY_7, EXPIRY_15, EXPIRY_30, EXPIRED, SUPPLIER_DUE, PO_DUE, RETURN_PENDING
    val title: String,
    val body: String,
    val referenceId: Long? = null,
    val notifiedAt: Long = System.currentTimeMillis()
)
