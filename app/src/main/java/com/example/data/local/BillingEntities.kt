package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * All Stage 2 monetary values are stored as exact integer paise (100 paise = ₹1.00)
 * to eliminate IEEE-754 floating-point drift in billing, GST, and ledger totals.
 */
@Entity(
    tableName = "customers",
    indices = [
        Index(value = ["mobile"]),
        Index(value = ["name"])
    ]
)
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val mobile: String,
    val altMobile: String = "",
    val address: String = "",
    val city: String = "",
    val stateName: String = "Maharashtra",
    val pinCode: String = "",
    val gstin: String = "",
    val email: String = "",
    val customerType: String = "REGULAR", // REGULAR, WALK_IN, WHOLESALE, BUSINESS
    val creditLimitPaise: Long = 500000L, // ₹5,000 default credit limit warning threshold
    val notes: String = "",
    val isActive: Boolean = true,
    val outstandingBalancePaise: Long = 0L,
    val totalPurchasesPaise: Long = 0L,
    val isWalkIn: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "invoice_sequences")
data class InvoiceSequenceEntity(
    @PrimaryKey val prefixKey: String,
    val lastNumber: Long,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sales_invoices",
    indices = [
        Index(value = ["invoiceNumber"], unique = true),
        Index(value = ["customerId"]),
        Index(value = ["createdAt"]),
        Index(value = ["paymentStatus"])
    ]
)
data class SalesInvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val invoiceNumber: String,
    val customerId: Long? = null,
    val customerName: String,
    val customerMobile: String = "",
    val customerAddress: String = "",
    val customerGstin: String = "",
    val placeOfSupply: String,
    val isInterState: Boolean,
    val pricingMode: String, // INCLUSIVE or EXCLUSIVE
    val totalItems: Int,
    val totalQuantity: Int,
    val subtotalTaxablePaise: Long,
    val itemDiscountTotalPaise: Long,
    val invoiceDiscountPercent: String = "0",
    val invoiceDiscountPaise: Long = 0L,
    val cgstTotalPaise: Long,
    val sgstTotalPaise: Long,
    val igstTotalPaise: Long,
    val taxTotalPaise: Long,
    val preRoundTotalPaise: Long,
    val roundOffPaise: Long,
    val grandTotalPaise: Long,
    val amountPaidPaise: Long,
    val balanceDuePaise: Long,
    val paymentStatus: String, // PAID, PARTIAL, CREDIT, CANCELLED, PARTIAL_RETURN, RETURNED
    val primaryPaymentMode: String, // CASH, UPI, DEBIT_CARD, CREDIT_CARD, BANK_TRANSFER, CREDIT, SPLIT
    val invoiceTemplate: String = "TAX_INVOICE_A4",
    val cashierName: String = "Owner (Admin)",
    val status: String = "COMPLETED", // COMPLETED, CANCELLED, PARTIAL_RETURN, RETURNED
    val cancelReason: String? = null,
    val cancelledBy: String? = null,
    val notes: String = "",
    val branchId: Long = 1L,
    val syncUuid: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sales_invoice_items",
    foreignKeys = [
        ForeignKey(
            entity = SalesInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["invoiceId"]),
        Index(value = ["medicineId"]),
        Index(value = ["batchId"])
    ]
)
data class SalesInvoiceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val invoiceId: Long,
    val medicineId: Long,
    val batchId: Long,
    val medicineName: String,
    val genericName: String,
    val hsnCode: String,
    val batchNumber: String,
    val expiryDateMillis: Long,
    val quantity: Int,
    val returnedQty: Int = 0,
    val mrpPaise: Long,
    val originalPricePaise: Long,
    val sellingPricePaise: Long,
    val priceOverrideReason: String? = null,
    val discountPercent: String = "0",
    val discountPaise: Long = 0L,
    val gstPercent: String,
    val taxableValuePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val lineTotalPaise: Long,
    val pricingMode: String
)

@Entity(
    tableName = "sales_payments",
    foreignKeys = [
        ForeignKey(
            entity = SalesInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["invoiceId"]),
        Index(value = ["paidAt"])
    ]
)
data class SalesPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val invoiceId: Long,
    val paymentMode: String, // CASH, UPI, DEBIT_CARD, CREDIT_CARD, BANK_TRANSFER, CREDIT
    val amountPaise: Long,
    val receivedAmountPaise: Long,
    val changeReturnedPaise: Long,
    val referenceNumber: String = "",
    val recordedBy: String = "Owner (Admin)",
    val paidAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "tax_breakdowns",
    foreignKeys = [
        ForeignKey(
            entity = SalesInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["invoiceId"])]
)
data class TaxBreakdownEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val invoiceId: Long,
    val hsnCode: String,
    val gstPercent: String,
    val taxableAmountPaise: Long,
    val cgstAmountPaise: Long,
    val sgstAmountPaise: Long,
    val igstAmountPaise: Long,
    val totalTaxPaise: Long
)

@Entity(
    tableName = "sales_returns",
    foreignKeys = [
        ForeignKey(
            entity = SalesInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["creditNoteNumber"], unique = true),
        Index(value = ["invoiceId"]),
        Index(value = ["createdAt"])
    ]
)
data class SalesReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val creditNoteNumber: String,
    val invoiceId: Long,
    val invoiceNumber: String,
    val customerId: Long? = null,
    val customerName: String,
    val reason: String,
    val refundMode: String, // CASH, UPI, CREDIT_NOTE, CARD
    val totalRefundPaise: Long,
    val restoredUnits: Int,
    val damagedOrExpiredUnits: Int,
    val processedBy: String = "Owner (Admin)",
    val branchId: Long = 1L,
    val syncUuid: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sales_return_items",
    foreignKeys = [
        ForeignKey(
            entity = SalesReturnEntity::class,
            parentColumns = ["id"],
            childColumns = ["returnId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["returnId"]),
        Index(value = ["invoiceItemId"])
    ]
)
data class SalesReturnItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val returnId: Long,
    val invoiceItemId: Long,
    val medicineId: Long,
    val batchId: Long,
    val medicineName: String,
    val batchNumber: String,
    val returnQty: Int,
    val refundPaise: Long,
    val condition: String, // RESELLABLE, DAMAGED, EXPIRED
    val restoredToStock: Boolean
)

@Entity(
    tableName = "stock_movements",
    indices = [
        Index(value = ["medicineId"]),
        Index(value = ["batchId"]),
        Index(value = ["timestamp"])
    ]
)
data class StockMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val medicineId: Long,
    val batchId: Long,
    val batchNumber: String,
    val movementType: String, // SALE, SALE_RETURN, SALE_CANCEL, ADJUSTMENT, DISPOSAL
    val qtyChange: Int,
    val beforeQty: Int,
    val afterQty: Int,
    val referenceNumber: String,
    val notes: String,
    val performedBy: String = "Owner (Admin)",
    val branchId: Long = 1L,
    val syncUuid: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
