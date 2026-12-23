package com.example.utils

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.room.InvalidationTracker
import com.example.data.local.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class LocalBackupStatus(
    val lastSavedAtMillis: Long = 0L,
    val folderLabel: String = "Documents/Medicare Pro",
    val totalRecords: Int = 0,
    val jsonSizeBytes: Long = 0L,
    val lastError: String? = null,
    val isSaving: Boolean = false,
    val customFolderLabel: String = ""
)

data class LocalRestoreResult(
    val totalRestored: Int,
    val summary: String,
    val sourceFormat: String
)

/**
 * Play-policy compliant background auto-backup manager.
 *
 * Continuously exports all buyer inventory & register tables in BOTH universal `.json` and `.csv`
 * formats into the public `Documents/Medicare Pro` folder (via MediaStore — zero broad storage
 * permissions required). Files survive app uninstall, reinstall, cache clearing, and data clearing.
 * Optionally mirrors to a user-selected root SAF folder (e.g. top-level `/Medicare Pro`).
 */
class LocalDriveAutoBackupManager(
    private val context: Context,
    private val databaseProvider: () -> AppDatabase
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private var debounceJob: Job? = null
    @Volatile
    private var observerRegistered = false
    @Volatile
    private var hasPendingChanges = false

    private val _status = MutableStateFlow(loadInitialStatus())
    val status: StateFlow<LocalBackupStatus> = _status.asStateFlow()

    private fun loadInitialStatus(): LocalBackupStatus {
        val customUri = prefs.getString(KEY_CUSTOM_TREE_URI, "").orEmpty()
        val customLabel = prefs.getString(KEY_CUSTOM_TREE_LABEL, "").orEmpty()
        return LocalBackupStatus(
            lastSavedAtMillis = prefs.getLong(KEY_LAST_SAVED_AT, 0L),
            folderLabel = if (customUri.isNotBlank() && customLabel.isNotBlank()) {
                "Documents/Medicare Pro + $customLabel"
            } else {
                "Documents/Medicare Pro"
            },
            totalRecords = prefs.getInt(KEY_LAST_RECORD_COUNT, 0),
            jsonSizeBytes = prefs.getLong(KEY_LAST_JSON_SIZE, 0L),
            customFolderLabel = customLabel
        )
    }

    /**
     * Registers a Room InvalidationTracker observer on buyer inventory & register tables.
     * Debounces writes on Dispatchers.IO so scrolling and billing stay completely smooth.
     */
    fun startContinuousBackgroundWatching(shouldSkip: () -> Boolean) {
        if (observerRegistered) return
        synchronized(this) {
            if (observerRegistered) return
            observerRegistered = true
        }
        scope.launch {
            runCatching {
                val db = databaseProvider()
                val observer = object : InvalidationTracker.Observer(WATCHED_TABLES) {
                    override fun onInvalidated(tables: Set<String>) {
                        if (shouldSkip()) return
                        hasPendingChanges = true
                        scheduleDebouncedBackup()
                    }
                }
                db.invalidationTracker.addObserver(observer)
                // Perform one quiet initial snapshot on startup if buyer has data
                if (!shouldSkip()) {
                    delay(4_000L)
                    backupNow(force = false)
                }
            }
        }
    }

    fun scheduleDebouncedBackup(delayMillis: Long = DEBOUNCE_MS) {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(delayMillis)
            backupNow(force = false)
        }
    }

    fun flushPendingBackupAsync(shouldSkip: () -> Boolean) {
        if (shouldSkip()) return
        if (!hasPendingChanges && _status.value.lastSavedAtMillis > 0L) return
        debounceJob?.cancel()
        scope.launch { backupNow(force = false) }
    }

    fun setCustomMirrorFolder(treeUri: Uri, displayLabel: String = "Medicare Pro") {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val cleanLabel = displayLabel.ifBlank { "Selected Folder" }
        prefs.edit()
            .putString(KEY_CUSTOM_TREE_URI, treeUri.toString())
            .putString(KEY_CUSTOM_TREE_LABEL, cleanLabel)
            .apply()
        _status.value = _status.value.copy(
            folderLabel = "Documents/Medicare Pro + $cleanLabel",
            customFolderLabel = cleanLabel
        )
        scope.launch { backupNow(force = true) }
    }

    suspend fun backupNow(force: Boolean = false): Result<LocalBackupStatus> = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            if (!force && !hasPendingChanges && _status.value.lastSavedAtMillis > 0L) {
                return@withLock Result.success(_status.value)
            }
            _status.value = _status.value.copy(isSaving = true, lastError = null)
            try {
                val db = databaseProvider()
                val bundle = buildFullBackupBundle(db)
                if (!force && bundle.totalRecords == 0 && _status.value.totalRecords > 0) {
                    // Never overwrite a non-empty backup silently with an empty DB (e.g. before first load)
                    _status.value = _status.value.copy(isSaving = false)
                    return@withLock Result.success(_status.value)
                }

                val jsonBytes = bundle.masterJson.toByteArray(Charsets.UTF_8)
                val masterCsvBytes = bundle.masterCsv.toByteArray(Charsets.UTF_8)

                // 1. Always write internal safety copy
                val internalDir = File(context.filesDir, INTERNAL_BACKUP_DIR).apply { mkdirs() }
                File(internalDir, FILE_MASTER_JSON).writeBytes(jsonBytes)
                File(internalDir, FILE_MASTER_CSV).writeBytes(masterCsvBytes)

                // 2. Write to public Documents/Medicare Pro (survives uninstall, reinstall, cache & data clear!)
                writeToMedicareProFolder(FILE_MASTER_JSON, "application/json", jsonBytes)
                writeToMedicareProFolder(FILE_MASTER_CSV, "text/csv", masterCsvBytes)
                bundle.individualCsvs.forEach { (fileName, csvContent) ->
                    writeToMedicareProFolder(fileName, "text/csv", csvContent.toByteArray(Charsets.UTF_8))
                }

                // 3. Optional mirror into user-picked root SAF folder (e.g. /Medicare Pro)
                val customUriStr = prefs.getString(KEY_CUSTOM_TREE_URI, "").orEmpty()
                if (customUriStr.isNotBlank()) {
                    val treeUri = Uri.parse(customUriStr)
                    writeToSafTreeBestEffort(treeUri, FILE_MASTER_JSON, "application/json", jsonBytes)
                    writeToSafTreeBestEffort(treeUri, FILE_MASTER_CSV, "text/csv", masterCsvBytes)
                    bundle.individualCsvs.forEach { (fileName, csvContent) ->
                        writeToSafTreeBestEffort(treeUri, fileName, "text/csv", csvContent.toByteArray(Charsets.UTF_8))
                    }
                }

                hasPendingChanges = false
                val now = System.currentTimeMillis()
                prefs.edit()
                    .putLong(KEY_LAST_SAVED_AT, now)
                    .putInt(KEY_LAST_RECORD_COUNT, bundle.totalRecords)
                    .putLong(KEY_LAST_JSON_SIZE, jsonBytes.size.toLong())
                    .apply()

                val customLabel = prefs.getString(KEY_CUSTOM_TREE_LABEL, "").orEmpty()
                val updated = LocalBackupStatus(
                    lastSavedAtMillis = now,
                    folderLabel = if (customUriStr.isNotBlank() && customLabel.isNotBlank()) {
                        "Documents/Medicare Pro + $customLabel"
                    } else {
                        "Documents/Medicare Pro"
                    },
                    totalRecords = bundle.totalRecords,
                    jsonSizeBytes = jsonBytes.size.toLong(),
                    lastError = null,
                    isSaving = false,
                    customFolderLabel = customLabel
                )
                _status.value = updated
                Result.success(updated)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Auto-backup failed."
                _status.value = _status.value.copy(isSaving = false, lastError = msg)
                Result.failure(t)
            }
        }
    }

    private fun writeToMedicareProFolder(fileName: String, mimeType: String, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Files.getContentUri("external")
            val relPath = "${Environment.DIRECTORY_DOCUMENTS}/$FOLDER_NAME"

            // First try overwriting URI created by this exact install (keeps folder neat & clean)
            val cachedUriKey = "uri_$fileName"
            val cachedUriStr = prefs.getString(cachedUriKey, "").orEmpty()
            if (cachedUriStr.isNotBlank()) {
                val overwritten = runCatching {
                    val uri = Uri.parse(cachedUriStr)
                    resolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } != null
                }.getOrDefault(false)
                if (overwritten) return
            }

            // Next try locating existing file owned by this install
            val existingUri = findOwnedMediaStoreUri(resolver, collection, fileName, relPath)
            if (existingUri != null) {
                val overwritten = runCatching {
                    resolver.openOutputStream(existingUri, "wt")?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } != null
                }.getOrDefault(false)
                if (overwritten) {
                    prefs.edit().putString(cachedUriKey, existingUri.toString()).apply()
                    return
                }
            }

            // Insert new file (also handles post-reinstall scenario where prior install owns old filename)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val inserted = resolver.insert(collection, values)
                ?: throw IllegalStateException("Could not create $fileName in Documents/$FOLDER_NAME.")
            try {
                resolver.openOutputStream(inserted, "w")?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: throw IllegalStateException("Could not write $fileName.")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(inserted, values, null, null)
                prefs.edit().putString(cachedUriKey, inserted.toString()).apply()
            } catch (t: Throwable) {
                runCatching { resolver.delete(inserted, null, null) }
                throw t
            }
        } else {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            val folder = File(base, FOLDER_NAME).apply { mkdirs() }
            File(folder, fileName).writeBytes(bytes)
        }
    }

    private fun findOwnedMediaStoreUri(
        resolver: ContentResolver,
        collection: Uri,
        fileName: String,
        relPath: String
    ): Uri? {
        return runCatching {
            val projection = arrayOf(MediaStore.MediaColumns._ID)
            val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            val args = arrayOf(fileName, "$relPath%")
            resolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    ContentUris.withAppendedId(collection, id)
                } else null
            }
        }.getOrNull()
    }

    private fun writeToSafTreeBestEffort(treeUri: Uri, fileName: String, mimeType: String, bytes: ByteArray) {
        runCatching {
            val resolver = context.contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

            // Look for existing child document with same name
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            var existingDocUri: Uri? = null
            resolver.query(
                childrenUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) == fileName) {
                        existingDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(0))
                        break
                    }
                }
            }
            val targetDocUri = existingDocUri
                ?: DocumentsContract.createDocument(resolver, parentDocUri, mimeType, fileName)
                ?: return
            resolver.openOutputStream(targetDocUri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            }
        }
    }

    /**
     * Restores buyer inventory & registers from either a universal `.json` backup or `.csv` file.
     * Always idempotent — skips records already present and remaps foreign keys cleanly.
     */
    suspend fun restoreFromUri(sourceUri: Uri): Result<LocalRestoreResult> = withContext(Dispatchers.IO) {
        try {
            val displayName = queryDisplayName(sourceUri).lowercase(Locale.US)
            val content = context.contentResolver.openInputStream(sourceUri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open selected backup file."))

            if (content.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Selected backup file is empty."))
            }
            val trimmed = content.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            val isJson = trimmed.startsWith("{") || displayName.endsWith(".json")
            val jsonRoot = if (isJson) {
                JSONObject(trimmed)
            } else {
                parseCsvToBackupJson(trimmed)
            }
            val result = restoreFromJsonObject(databaseProvider(), jsonRoot, if (isJson) "JSON" else "CSV")
            Result.success(result)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        var name = ""
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !c.isNull(idx)) name = c.getString(idx)
                }
            }
        }
        return name.ifBlank { uri.lastPathSegment.orEmpty() }
    }

    companion object {
        const val PREFS_NAME = "medicare_local_drive_backup"
        const val KEY_LAST_SAVED_AT = "last_saved_at_millis"
        const val KEY_LAST_RECORD_COUNT = "last_record_count"
        const val KEY_LAST_JSON_SIZE = "last_json_size_bytes"
        const val KEY_CUSTOM_TREE_URI = "custom_saf_tree_uri"
        const val KEY_CUSTOM_TREE_LABEL = "custom_saf_tree_label"

        const val FOLDER_NAME = "Medicare Pro"
        const val INTERNAL_BACKUP_DIR = "local_drive_backup"
        const val FILE_MASTER_JSON = "medicare_pro_master_backup.json"
        const val FILE_MASTER_CSV = "medicare_pro_master_backup.csv"
        const val FILE_INVENTORY_CSV = "medicare_pro_inventory.csv"
        const val FILE_SALES_CSV = "medicare_pro_sales_register.csv"
        const val FILE_PURCHASE_CSV = "medicare_pro_purchase_register.csv"
        const val FILE_CUSTOMERS_CSV = "medicare_pro_customers_register.csv"
        const val FILE_SUPPLIERS_CSV = "medicare_pro_suppliers_register.csv"
        const val FILE_EXPENSES_CSV = "medicare_pro_expenses_register.csv"
        const val FILE_STAFF_CSV = "medicare_pro_staff_register.csv"
        const val FILE_PRESCRIPTIONS_CSV = "medicare_pro_prescriptions_register.csv"
        private const val DEBOUNCE_MS = 12_000L

        val WATCHED_TABLES = arrayOf(
            "medicines",
            "medicine_batches",
            "stock_adjustments",
            "expiry_disposals",
            "customers",
            "customer_payments",
            "customer_ledger_entries",
            "sales_invoices",
            "sales_invoice_items",
            "sales_payments",
            "suppliers",
            "purchase_invoices",
            "purchase_invoice_items",
            "purchase_payments",
            "purchase_returns",
            "purchase_orders",
            "prescriptions",
            "refill_reminders",
            "expenses",
            "recurring_expenses",
            "employees",
            "employee_attendance",
            "employee_salaries",
            "employee_salary_payments",
            "pharmacy_settings"
        )

        data class FullBackupBundle(
            val masterJson: String,
            val masterCsv: String,
            val individualCsvs: Map<String, String>,
            val totalRecords: Int
        )

        suspend fun buildFullBackupBundle(db: AppDatabase): FullBackupBundle {
            val q = db.analyticsQueryDao()
            val settings = db.settingsDao().getSettingsOnce()
            val branches = db.stage7Dao().getAllBranchesOnce()
            val medicines = q.getAllMedicines()
            val batches = q.getAllBatches()
            val customers = q.getAllCustomers()
            val customerPayments = q.getAllCustomerPayments()
            val customerLedger = db.customerStage4Dao().getAllLedgerOnce()
            val sales = q.getAllSalesInvoices()
            val saleItems = q.getAllSalesInvoiceItems()
            val salePayments = q.getAllSalesPayments()
            val suppliers = q.getAllSuppliers()
            val purchases = q.getAllPurchaseInvoices()
            val purchaseItems = q.getAllPurchaseInvoiceItems()
            val purchasePayments = q.getAllPurchasePayments()
            val purchaseReturns = q.getAllPurchaseReturns()
            val purchaseOrders = q.getAllPurchaseOrders()
            val adjustments = q.getAllStockAdjustments()
            val disposals = q.getAllExpiryDisposals()
            val prescriptions = db.prescriptionDao().getAllPrescriptionsOnce()
            val reminders = db.prescriptionDao().getAllRemindersOnce()
            val expenses = q.getAllExpenses()
            val recurringExpenses = q.getAllRecurringExpenses()
            val employees = q.getAllEmployees()
            val attendance = q.getAllAttendance()
            val salaries = q.getAllSalaries()
            val salaryPayments = q.getAllSalaryPayments()

            val medById = medicines.associateBy { it.id }

            val root = JSONObject().apply {
                put("app", "MediCare Pro")
                put("format", "UNIVERSAL_MASTER_BACKUP")
                put("schemaVersion", 10)
                put("savedAtMillis", System.currentTimeMillis())
                put("pharmacyName", settings?.pharmacyName.orEmpty())
                if (settings != null) {
                    put("settings", JSONObject().apply {
                        put("pharmacyName", settings.pharmacyName)
                        put("tagline", settings.tagline)
                        put("address", settings.address)
                        put("stateName", settings.stateName)
                        put("contactNumber", settings.contactNumber)
                        put("email", settings.email)
                        put("gstin", settings.gstin)
                        put("drugLicense20B", settings.drugLicense20B)
                        put("drugLicense21B", settings.drugLicense21B)
                        put("invoicePrefix", settings.invoicePrefix)
                        put("languageCode", settings.languageCode)
                        put("themeMode", settings.themeMode)
                        put("nearExpiryAlertDays", settings.nearExpiryAlertDays)
                        put("defaultLowStockThreshold", settings.defaultLowStockThreshold)
                    })
                }
                put("branches", JSONArray().apply {
                    branches.forEach { b ->
                        put(JSONObject().apply {
                            put("branchCode", b.branchCode)
                            put("branchName", b.branchName)
                            put("city", b.city)
                            put("stateName", b.stateName)
                            put("status", b.status)
                        })
                    }
                })
                put("medicines", JSONArray().apply {
                    medicines.forEach { m ->
                        put(JSONObject().apply {
                            put("id", m.id); put("name", m.name); put("genericName", m.genericName)
                            put("brandName", m.brandName); put("manufacturer", m.manufacturer)
                            put("category", m.category); put("composition", m.composition)
                            put("strength", m.strength); put("dosageForm", m.dosageForm)
                            put("packSize", m.packSize); put("hsnCode", m.hsnCode)
                            put("gstPercent", m.defaultGstPercent); put("barcode", m.barcode)
                            put("minStockLevel", m.minStockLevel); put("preferredMaxStock", m.preferredMaxStock)
                            put("rackNumber", m.rackNumber); put("prescriptionRequired", m.prescriptionRequired)
                            put("scheduleType", m.scheduleType); put("notes", m.notes)
                        })
                    }
                })
                put("batches", JSONArray().apply {
                    batches.forEach { b ->
                        put(JSONObject().apply {
                            put("id", b.id); put("medicineId", b.medicineId)
                            put("medicineName", medById[b.medicineId]?.name.orEmpty())
                            put("batchNumber", b.batchNumber)
                            put("manufacturingDateMillis", b.manufacturingDateMillis)
                            put("expiryDateMillis", b.expiryDateMillis)
                            put("purchasePrice", b.purchasePrice); put("mrp", b.mrp)
                            put("sellingPrice", b.sellingPrice); put("gstPercent", b.gstPercent)
                            put("supplierName", b.supplierName); put("quantity", b.availableStock)
                            put("freeQuantity", b.freeQuantity); put("batchStatus", b.batchStatus)
                            put("rackLocation", b.rackLocation)
                        })
                    }
                })
                put("customers", JSONArray().apply {
                    customers.forEach { c ->
                        put(JSONObject().apply {
                            put("id", c.id); put("name", c.name); put("mobile", c.mobile)
                            put("altMobile", c.altMobile); put("address", c.address); put("city", c.city)
                            put("stateName", c.stateName); put("pinCode", c.pinCode); put("gstin", c.gstin)
                            put("email", c.email); put("customerType", c.customerType)
                            put("creditLimitPaise", c.creditLimitPaise)
                            put("outstandingBalancePaise", c.outstandingBalancePaise)
                            put("totalPurchasesPaise", c.totalPurchasesPaise)
                            put("notes", c.notes); put("isActive", c.isActive); put("isWalkIn", c.isWalkIn)
                        })
                    }
                })
                put("customerPayments", JSONArray().apply {
                    customerPayments.forEach { p ->
                        put(JSONObject().apply {
                            put("paymentNumber", p.paymentNumber); put("customerId", p.customerId)
                            put("customerName", p.customerName); put("amountPaise", p.amountPaise)
                            put("unallocatedPaise", p.unallocatedPaise); put("paymentMode", p.paymentMode)
                            put("referenceNumber", p.referenceNumber); put("paymentDateMillis", p.paymentDateMillis)
                            put("notes", p.notes); put("recordedBy", p.recordedBy); put("idempotencyKey", p.idempotencyKey)
                        })
                    }
                })
                put("customerLedgerEntries", JSONArray().apply {
                    customerLedger.forEach { l ->
                        put(JSONObject().apply {
                            put("customerId", l.customerId); put("entryType", l.entryType)
                            put("referenceNumber", l.referenceNumber); put("debitPaise", l.debitPaise)
                            put("creditPaise", l.creditPaise); put("balanceAfterPaise", l.balanceAfterPaise)
                            put("notes", l.notes); put("timestamp", l.timestamp)
                        })
                    }
                })
                put("salesInvoices", JSONArray().apply {
                    sales.forEach { s ->
                        put(JSONObject().apply {
                            put("id", s.id); put("invoiceNumber", s.invoiceNumber)
                            put("customerId", s.customerId ?: 0L); put("customerName", s.customerName)
                            put("customerMobile", s.customerMobile); put("customerAddress", s.customerAddress)
                            put("customerGstin", s.customerGstin); put("placeOfSupply", s.placeOfSupply)
                            put("isInterState", s.isInterState); put("pricingMode", s.pricingMode)
                            put("totalItems", s.totalItems); put("totalQuantity", s.totalQuantity)
                            put("subtotalTaxablePaise", s.subtotalTaxablePaise)
                            put("itemDiscountTotalPaise", s.itemDiscountTotalPaise)
                            put("invoiceDiscountPercent", s.invoiceDiscountPercent)
                            put("invoiceDiscountPaise", s.invoiceDiscountPaise)
                            put("cgstTotalPaise", s.cgstTotalPaise); put("sgstTotalPaise", s.sgstTotalPaise)
                            put("igstTotalPaise", s.igstTotalPaise); put("taxTotalPaise", s.taxTotalPaise)
                            put("preRoundTotalPaise", s.preRoundTotalPaise); put("roundOffPaise", s.roundOffPaise)
                            put("grandTotalPaise", s.grandTotalPaise); put("amountPaidPaise", s.amountPaidPaise)
                            put("balanceDuePaise", s.balanceDuePaise); put("paymentStatus", s.paymentStatus)
                            put("primaryPaymentMode", s.primaryPaymentMode); put("status", s.status)
                            put("cashierName", s.cashierName); put("notes", s.notes); put("createdAt", s.createdAt)
                        })
                    }
                })
                put("salesInvoiceItems", JSONArray().apply {
                    saleItems.forEach { it ->
                        put(JSONObject().apply {
                            put("invoiceId", it.invoiceId); put("medicineId", it.medicineId); put("batchId", it.batchId)
                            put("medicineName", it.medicineName); put("genericName", it.genericName)
                            put("hsnCode", it.hsnCode); put("batchNumber", it.batchNumber)
                            put("expiryDateMillis", it.expiryDateMillis); put("quantity", it.quantity)
                            put("returnedQty", it.returnedQty); put("mrpPaise", it.mrpPaise)
                            put("originalPricePaise", it.originalPricePaise); put("sellingPricePaise", it.sellingPricePaise)
                            put("discountPercent", it.discountPercent); put("discountPaise", it.discountPaise)
                            put("gstPercent", it.gstPercent); put("taxableValuePaise", it.taxableValuePaise)
                            put("cgstPaise", it.cgstPaise); put("sgstPaise", it.sgstPaise); put("igstPaise", it.igstPaise)
                            put("lineTotalPaise", it.lineTotalPaise); put("pricingMode", it.pricingMode)
                        })
                    }
                })
                put("salesPayments", JSONArray().apply {
                    salePayments.forEach { p ->
                        put(JSONObject().apply {
                            put("invoiceId", p.invoiceId); put("paymentMode", p.paymentMode)
                            put("amountPaise", p.amountPaise); put("receivedAmountPaise", p.receivedAmountPaise)
                            put("changeReturnedPaise", p.changeReturnedPaise); put("referenceNumber", p.referenceNumber)
                            put("recordedBy", p.recordedBy); put("paidAt", p.paidAt)
                        })
                    }
                })
                put("suppliers", JSONArray().apply {
                    suppliers.forEach { sp ->
                        put(JSONObject().apply {
                            put("id", sp.id); put("name", sp.name); put("companyName", sp.companyName)
                            put("contactPerson", sp.contactPerson); put("mobile", sp.mobile)
                            put("altMobile", sp.altMobile); put("email", sp.email); put("address", sp.address)
                            put("city", sp.city); put("stateName", sp.stateName); put("pinCode", sp.pinCode)
                            put("gstin", sp.gstin); put("drugLicenseNo", sp.drugLicenseNo)
                            put("supplierType", sp.supplierType); put("openingBalancePaise", sp.openingBalancePaise)
                            put("currentBalancePaise", sp.currentBalancePaise)
                            put("paymentTermsDays", sp.paymentTermsDays); put("notes", sp.notes)
                        })
                    }
                })
                put("purchaseInvoices", JSONArray().apply {
                    purchases.forEach { p ->
                        put(JSONObject().apply {
                            put("id", p.id); put("purchaseEntryNumber", p.purchaseEntryNumber)
                            put("supplierInvoiceNumber", p.supplierInvoiceNumber); put("supplierId", p.supplierId)
                            put("supplierName", p.supplierName); put("supplierGstin", p.supplierGstin)
                            put("supplierState", p.supplierState); put("isInterState", p.isInterState)
                            put("purchaseDateMillis", p.purchaseDateMillis); put("invoiceDateMillis", p.invoiceDateMillis)
                            put("totalItems", p.totalItems); put("totalQuantity", p.totalQuantity)
                            put("totalFreeQty", p.totalFreeQty); put("subtotalTaxablePaise", p.subtotalTaxablePaise)
                            put("discountTotalPaise", p.discountTotalPaise); put("cgstTotalPaise", p.cgstTotalPaise)
                            put("sgstTotalPaise", p.sgstTotalPaise); put("igstTotalPaise", p.igstTotalPaise)
                            put("taxTotalPaise", p.taxTotalPaise); put("preRoundTotalPaise", p.preRoundTotalPaise)
                            put("roundOffPaise", p.roundOffPaise); put("grandTotalPaise", p.grandTotalPaise)
                            put("amountPaidPaise", p.amountPaidPaise); put("balanceDuePaise", p.balanceDuePaise)
                            put("paymentStatus", p.paymentStatus); put("primaryPaymentMode", p.primaryPaymentMode)
                            put("status", p.status); put("notes", p.notes); put("createdAt", p.createdAt)
                        })
                    }
                })
                put("purchaseInvoiceItems", JSONArray().apply {
                    purchaseItems.forEach { it ->
                        put(JSONObject().apply {
                            put("purchaseId", it.purchaseId); put("medicineId", it.medicineId); put("batchId", it.batchId)
                            put("medicineName", it.medicineName); put("manufacturer", it.manufacturer)
                            put("hsnCode", it.hsnCode); put("batchNumber", it.batchNumber)
                            put("mfgDateMillis", it.mfgDateMillis); put("expiryDateMillis", it.expiryDateMillis)
                            put("quantity", it.quantity); put("freeQuantity", it.freeQuantity)
                            put("returnedQty", it.returnedQty); put("purchasePricePaise", it.purchasePricePaise)
                            put("mrpPaise", it.mrpPaise); put("sellingPricePaise", it.sellingPricePaise)
                            put("discountPercent", it.discountPercent); put("discountPaise", it.discountPaise)
                            put("gstPercent", it.gstPercent); put("taxableValuePaise", it.taxableValuePaise)
                            put("cgstPaise", it.cgstPaise); put("sgstPaise", it.sgstPaise); put("igstPaise", it.igstPaise)
                            put("lineTotalPaise", it.lineTotalPaise)
                        })
                    }
                })
                put("purchasePayments", JSONArray().apply {
                    purchasePayments.forEach { p ->
                        put(JSONObject().apply {
                            put("paymentNumber", p.paymentNumber); put("supplierId", p.supplierId)
                            put("supplierName", p.supplierName); put("paymentMode", p.paymentMode)
                            put("amountPaise", p.amountPaise); put("unallocatedPaise", p.unallocatedPaise)
                            put("referenceNumber", p.referenceNumber); put("paymentDateMillis", p.paymentDateMillis)
                            put("notes", p.notes); put("idempotencyKey", p.idempotencyKey)
                        })
                    }
                })
                put("purchaseReturns", JSONArray().apply {
                    purchaseReturns.forEach { r ->
                        put(JSONObject().apply {
                            put("debitNoteNumber", r.debitNoteNumber); put("purchaseId", r.purchaseId)
                            put("purchaseEntryNumber", r.purchaseEntryNumber); put("supplierId", r.supplierId)
                            put("supplierName", r.supplierName); put("refundStatus", r.refundStatus)
                            put("reason", r.reason); put("totalTaxablePaise", r.totalTaxablePaise)
                            put("totalCgstPaise", r.totalCgstPaise); put("totalSgstPaise", r.totalSgstPaise)
                            put("totalIgstPaise", r.totalIgstPaise); put("totalReturnPaise", r.totalReturnPaise)
                            put("totalReturnedUnits", r.totalReturnedUnits); put("notes", r.notes); put("createdAt", r.createdAt)
                        })
                    }
                })
                put("purchaseOrders", JSONArray().apply {
                    purchaseOrders.forEach { po ->
                        put(JSONObject().apply {
                            put("poNumber", po.poNumber); put("supplierId", po.supplierId)
                            put("supplierName", po.supplierName); put("status", po.status)
                            put("expectedDeliveryMillis", po.expectedDeliveryMillis)
                            put("estimatedTotalPaise", po.estimatedTotalPaise); put("notes", po.notes)
                        })
                    }
                })
                put("stockAdjustments", JSONArray().apply {
                    adjustments.forEach { a ->
                        put(JSONObject().apply {
                            put("medicineId", a.medicineId); put("medicineName", a.medicineName)
                            put("batchId", a.batchId); put("batchNumber", a.batchNumber)
                            put("adjustmentType", a.adjustmentType); put("previousQty", a.previousQty)
                            put("adjustedQty", a.adjustedQty); put("qtyDelta", a.qtyDelta)
                            put("reason", a.reason); put("authorizedBy", a.authorizedBy)
                            put("notes", a.notes); put("timestamp", a.timestamp)
                        })
                    }
                })
                put("expiryDisposals", JSONArray().apply {
                    disposals.forEach { d ->
                        put(JSONObject().apply {
                            put("medicineId", d.medicineId); put("medicineName", d.medicineName)
                            put("batchId", d.batchId); put("batchNumber", d.batchNumber)
                            put("expiryDateMillis", d.expiryDateMillis); put("disposedQty", d.disposedQty)
                            put("purchaseValuePaise", d.purchaseValuePaise); put("disposition", d.disposition)
                            put("reason", d.reason); put("authorizedBy", d.authorizedBy); put("timestamp", d.timestamp)
                        })
                    }
                })
                put("prescriptions", JSONArray().apply {
                    prescriptions.forEach { rx ->
                        put(JSONObject().apply {
                            put("prescriptionNumber", rx.prescriptionNumber); put("customerId", rx.customerId ?: 0L)
                            put("customerName", rx.customerName); put("patientName", rx.patientName)
                            put("patientAge", rx.patientAge); put("doctorName", rx.doctorName)
                            put("doctorRegNo", rx.doctorRegNo); put("prescriptionDateMillis", rx.prescriptionDateMillis)
                            put("category", rx.category); put("status", rx.status); put("notes", rx.notes)
                        })
                    }
                })
                put("refillReminders", JSONArray().apply {
                    reminders.forEach { r ->
                        put(JSONObject().apply {
                            put("customerName", r.customerName); put("customerMobile", r.customerMobile)
                            put("medicineName", r.medicineName); put("reminderDateMillis", r.reminderDateMillis)
                            put("frequencyDays", r.frequencyDays); put("status", r.status); put("notes", r.notes)
                        })
                    }
                })
                put("expenses", JSONArray().apply {
                    expenses.forEach { e ->
                        put(JSONObject().apply {
                            put("expenseNumber", e.expenseNumber); put("title", e.title)
                            put("categoryName", e.categoryName); put("amountPaise", e.amountPaise)
                            put("expenseDateMillis", e.expenseDateMillis); put("paymentMode", e.paymentMode)
                            put("vendorName", e.vendorName); put("invoiceNumber", e.invoiceNumber)
                            put("description", e.description); put("notes", e.notes)
                            put("approvalStatus", e.approvalStatus); put("createdBy", e.createdBy)
                        })
                    }
                })
                put("recurringExpenses", JSONArray().apply {
                    recurringExpenses.forEach { r ->
                        put(JSONObject().apply {
                            put("title", r.title); put("categoryName", r.categoryName)
                            put("amountPaise", r.amountPaise); put("paymentMode", r.paymentMode)
                            put("vendorName", r.vendorName); put("frequency", r.frequency)
                            put("startDateMillis", r.startDateMillis); put("nextDueDateMillis", r.nextDueDateMillis)
                            put("isActive", r.isActive); put("notes", r.notes)
                        })
                    }
                })
                put("employees", JSONArray().apply {
                    employees.forEach { emp ->
                        put(JSONObject().apply {
                            put("id", emp.id); put("employeeCode", emp.employeeCode)
                            put("fullName", emp.fullName); put("mobile", emp.mobile)
                            put("email", emp.email); put("address", emp.address)
                            put("joiningDateMillis", emp.joiningDateMillis); put("designation", emp.designation)
                            put("monthlySalaryPaise", emp.monthlySalaryPaise); put("shiftName", emp.shiftName)
                            put("emergencyContact", emp.emergencyContact); put("status", emp.status)
                            put("notes", emp.notes)
                        })
                    }
                })
                put("employeeAttendance", JSONArray().apply {
                    attendance.forEach { a ->
                        put(JSONObject().apply {
                            put("employeeId", a.employeeId); put("employeeName", a.employeeName)
                            put("dateKey", a.dateKey); put("status", a.status)
                            put("shiftName", a.shiftName); put("notes", a.notes)
                        })
                    }
                })
                put("employeeSalaries", JSONArray().apply {
                    salaries.forEach { s ->
                        put(JSONObject().apply {
                            put("id", s.id); put("employeeId", s.employeeId)
                            put("employeeName", s.employeeName); put("monthKey", s.monthKey)
                            put("baseSalaryPaise", s.baseSalaryPaise); put("workingDaysBasis", s.workingDaysBasis)
                            put("presentDays", s.presentDays); put("halfDays", s.halfDays)
                            put("leaveDays", s.leaveDays); put("absentDays", s.absentDays)
                            put("weeklyOffDays", s.weeklyOffDays); put("calculatedSalaryPaise", s.calculatedSalaryPaise)
                            put("bonusPaise", s.bonusPaise); put("allowancePaise", s.allowancePaise)
                            put("deductionPaise", s.deductionPaise); put("advanceAdjustedPaise", s.advanceAdjustedPaise)
                            put("netPayablePaise", s.netPayablePaise); put("paidPaise", s.paidPaise)
                            put("status", s.status); put("notes", s.notes)
                        })
                    }
                })
                put("employeeSalaryPayments", JSONArray().apply {
                    salaryPayments.forEach { p ->
                        put(JSONObject().apply {
                            put("paymentNumber", p.paymentNumber); put("salaryId", p.salaryId)
                            put("employeeId", p.employeeId); put("employeeName", p.employeeName)
                            put("monthKey", p.monthKey); put("amountPaise", p.amountPaise)
                            put("paymentMode", p.paymentMode); put("referenceNumber", p.referenceNumber)
                            put("paymentDateMillis", p.paymentDateMillis); put("notes", p.notes)
                            put("idempotencyKey", p.idempotencyKey)
                        })
                    }
                })
            }

            // Build universal multi-section CSV (restorable inside the app AND readable in Excel)
            val masterCsv = buildMasterCsv(root)

            // Build Excel-friendly individual register CSVs
            val individualCsvs = linkedMapOf(
                FILE_INVENTORY_CSV to buildInventoryCsv(medicines, batches),
                FILE_SALES_CSV to buildCsvTable(
                    listOf("invoiceNumber", "customerName", "customerMobile", "grandTotalRupees", "amountPaidRupees", "balanceDueRupees", "paymentStatus", "primaryPaymentMode", "createdAt"),
                    sales.map {
                        listOf(
                            it.invoiceNumber, it.customerName, it.customerMobile,
                            paiseToRupees(it.grandTotalPaise), paiseToRupees(it.amountPaidPaise),
                            paiseToRupees(it.balanceDuePaise), it.paymentStatus,
                            it.primaryPaymentMode, it.createdAt.toString()
                        )
                    }
                ),
                FILE_PURCHASE_CSV to buildCsvTable(
                    listOf("purchaseEntryNumber", "supplierInvoiceNumber", "supplierName", "grandTotalRupees", "amountPaidRupees", "balanceDueRupees", "paymentStatus", "purchaseDateMillis"),
                    purchases.map {
                        listOf(
                            it.purchaseEntryNumber, it.supplierInvoiceNumber, it.supplierName,
                            paiseToRupees(it.grandTotalPaise), paiseToRupees(it.amountPaidPaise),
                            paiseToRupees(it.balanceDuePaise), it.paymentStatus, it.purchaseDateMillis.toString()
                        )
                    }
                ),
                FILE_CUSTOMERS_CSV to buildCsvTable(
                    listOf("name", "mobile", "customerType", "gstin", "address", "outstandingBalanceRupees", "totalPurchasesRupees"),
                    customers.map {
                        listOf(
                            it.name, it.mobile, it.customerType, it.gstin, it.address,
                            paiseToRupees(it.outstandingBalancePaise), paiseToRupees(it.totalPurchasesPaise)
                        )
                    }
                ),
                FILE_SUPPLIERS_CSV to buildCsvTable(
                    listOf("name", "companyName", "mobile", "gstin", "drugLicenseNo", "currentBalanceRupees"),
                    suppliers.map {
                        listOf(it.name, it.companyName, it.mobile, it.gstin, it.drugLicenseNo, paiseToRupees(it.currentBalancePaise))
                    }
                ),
                FILE_EXPENSES_CSV to buildCsvTable(
                    listOf("expenseNumber", "title", "categoryName", "amountRupees", "paymentMode", "vendorName", "approvalStatus", "expenseDateMillis"),
                    expenses.map {
                        listOf(
                            it.expenseNumber, it.title, it.categoryName, paiseToRupees(it.amountPaise),
                            it.paymentMode, it.vendorName, it.approvalStatus, it.expenseDateMillis.toString()
                        )
                    }
                ),
                FILE_STAFF_CSV to buildCsvTable(
                    listOf("employeeCode", "fullName", "mobile", "designation", "monthlySalaryRupees", "status"),
                    employees.map {
                        listOf(it.employeeCode, it.fullName, it.mobile, it.designation, paiseToRupees(it.monthlySalaryPaise), it.status)
                    }
                ),
                FILE_PRESCRIPTIONS_CSV to buildCsvTable(
                    listOf("prescriptionNumber", "patientName", "doctorName", "category", "status", "prescriptionDateMillis"),
                    prescriptions.map {
                        listOf(it.prescriptionNumber, it.patientName, it.doctorName, it.category, it.status, it.prescriptionDateMillis.toString())
                    }
                )
            )

            val totalRecords = medicines.size + batches.size + customers.size + customerPayments.size +
                sales.size + suppliers.size + purchases.size + purchaseReturns.size + purchaseOrders.size +
                prescriptions.size + reminders.size + expenses.size + employees.size +
                adjustments.size + disposals.size

            return FullBackupBundle(
                masterJson = root.toString(),
                masterCsv = masterCsv,
                individualCsvs = individualCsvs,
                totalRecords = totalRecords
            )
        }

        private fun paiseToRupees(paise: Long): String =
            String.format(Locale.US, "%.2f", paise.toDouble() / 100.0)

        private val CSV_TABLES_ORDER = listOf(
            "branches", "medicines", "batches", "customers", "customerPayments",
            "customerLedgerEntries", "salesInvoices", "salesInvoiceItems", "salesPayments",
            "suppliers", "purchaseInvoices", "purchaseInvoiceItems", "purchasePayments",
            "purchaseReturns", "purchaseOrders", "stockAdjustments", "expiryDisposals",
            "prescriptions", "refillReminders", "expenses", "recurringExpenses",
            "employees", "employeeAttendance", "employeeSalaries", "employeeSalaryPayments"
        )

        fun buildMasterCsv(root: JSONObject): String {
            val sb = StringBuilder()
            sb.appendLine("# MediCare Pro Universal Backup CSV")
            CSV_TABLES_ORDER.forEach { table ->
                val arr = root.optJSONArray(table) ?: return@forEach
                if (arr.length() == 0) return@forEach
                val headers = linkedSetOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val keys = obj.keys()
                    while (keys.hasNext()) headers.add(keys.next())
                }
                if (headers.isEmpty()) return@forEach
                val headerList = headers.toList()
                sb.appendLine("[TABLE:$table]")
                sb.appendLine(headerList.joinToString(",") { escapeCsv(it) })
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    sb.appendLine(headerList.joinToString(",") { k ->
                        val v = if (obj.isNull(k)) "" else obj.opt(k)?.toString().orEmpty()
                        escapeCsv(v)
                    })
                }
                sb.appendLine()
            }
            return sb.toString()
        }

        private fun buildInventoryCsv(medicines: List<MedicineEntity>, batches: List<MedicineBatchEntity>): String {
            val medById = medicines.associateBy { it.id }
            val headers = listOf(
                "name", "genericName", "brandName", "manufacturer", "category", "hsnCode",
                "barcode", "gstPercent", "minStockLevel", "rackNumber", "scheduleType",
                "batchNumber", "quantity", "mrp", "sellingPrice", "purchasePrice",
                "supplierName", "expiryDateMillis"
            )
            val rows = mutableListOf<List<String>>()
            val batchesByMed = batches.groupBy { it.medicineId }
            medicines.forEach { m ->
                val medBatches = batchesByMed[m.id]
                if (medBatches.isNullOrEmpty()) {
                    rows += listOf(
                        m.name, m.genericName, m.brandName, m.manufacturer, m.category, m.hsnCode,
                        m.barcode, m.defaultGstPercent.toString(), m.minStockLevel.toString(),
                        m.rackNumber, m.scheduleType, "", "0", "0", "0", "0", "", "0"
                    )
                } else {
                    medBatches.forEach { b ->
                        rows += listOf(
                            m.name, m.genericName, m.brandName, m.manufacturer, m.category, m.hsnCode,
                            m.barcode, m.defaultGstPercent.toString(), m.minStockLevel.toString(),
                            m.rackNumber, m.scheduleType, b.batchNumber, b.availableStock.toString(),
                            b.mrp.toString(), b.sellingPrice.toString(), b.purchasePrice.toString(),
                            b.supplierName, b.expiryDateMillis.toString()
                        )
                    }
                }
            }
            // Include orphan batches defensively if any
            batches.filter { medById[it.medicineId] == null }.forEach { b ->
                rows += listOf(
                    "Medicine #${b.medicineId}", "", "", "", "General", "3004", "",
                    b.gstPercent.toString(), "10", "", "OTC", b.batchNumber,
                    b.availableStock.toString(), b.mrp.toString(), b.sellingPrice.toString(),
                    b.purchasePrice.toString(), b.supplierName, b.expiryDateMillis.toString()
                )
            }
            return buildCsvTable(headers, rows)
        }

        private fun buildCsvTable(headers: List<String>, rows: List<List<String>>): String {
            val sb = StringBuilder()
            sb.appendLine(headers.joinToString(",") { escapeCsv(it) })
            rows.forEach { r ->
                sb.appendLine(r.joinToString(",") { escapeCsv(it) })
            }
            return sb.toString()
        }

        fun escapeCsv(value: String): String {
            val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
            return if (needsQuote) "\"${value.replace("\"", "\"\"")}\"" else value
        }

        fun parseCsvLine(line: String): List<String> {
            val out = mutableListOf<String>()
            val cur = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (inQuotes) {
                    if (c == '"') {
                        if (i + 1 < line.length && line[i + 1] == '"') {
                            cur.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        cur.append(c)
                    }
                } else {
                    when (c) {
                        '"' -> inQuotes = true
                        ',' -> {
                            out.add(cur.toString())
                            cur.setLength(0)
                        }
                        else -> cur.append(c)
                    }
                }
                i++
            }
            out.add(cur.toString())
            return out
        }

        /**
         * Converts either our multi-section `[TABLE:...]` CSV OR a plain single-table inventory CSV
         * into the standard backup JSONObject structure.
         */
        fun parseCsvToBackupJson(csvText: String): JSONObject {
            val root = JSONObject()
            val lines = csvText.replace("\r\n", "\n").replace("\r", "\n").split("\n")
            if (lines.any { it.trim().startsWith("[TABLE:") && it.trim().endsWith("]") }) {
                var currentTable: String? = null
                var headers: List<String>? = null
                var currentArray: JSONArray? = null
                for (rawLine in lines) {
                    val trimmed = rawLine.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                    if (trimmed.startsWith("[TABLE:") && trimmed.endsWith("]")) {
                        currentTable = trimmed.removePrefix("[TABLE:").removeSuffix("]").trim()
                        currentArray = root.optJSONArray(currentTable) ?: JSONArray().also { root.put(currentTable, it) }
                        headers = null
                        continue
                    }
                    if (currentTable == null || currentArray == null) continue
                    val cols = parseCsvLine(rawLine)
                    if (headers == null) {
                        headers = cols.map { it.trim() }
                    } else {
                        val obj = JSONObject()
                        headers.forEachIndexed { idx, key ->
                            if (key.isNotBlank()) obj.put(key, cols.getOrNull(idx).orEmpty())
                        }
                        currentArray.put(obj)
                    }
                }
                return root
            }

            // Plain single-table inventory CSV fallback
            val nonEmpty = lines.filter { it.isNotBlank() && !it.trim().startsWith("#") }
            if (nonEmpty.size < 2) {
                throw IllegalArgumentException("CSV file has no data rows to restore.")
            }
            val headers = parseCsvLine(nonEmpty.first()).map { it.trim() }
            val medsArr = JSONArray()
            val batchesArr = JSONArray()
            for (i in 1 until nonEmpty.size) {
                val cols = parseCsvLine(nonEmpty[i])
                val row = headers.indices.associate { idx -> headers[idx] to cols.getOrNull(idx).orEmpty() }
                val name = row["name"].orEmpty().trim()
                if (name.isBlank()) continue
                medsArr.put(JSONObject().apply {
                    put("id", i.toLong())
                    put("name", name)
                    put("genericName", row["genericName"].orEmpty())
                    put("brandName", row["brandName"].orEmpty())
                    put("manufacturer", row["manufacturer"].orEmpty().ifBlank { "Standard Pharma" })
                    put("category", row["category"].orEmpty().ifBlank { "General" })
                    put("hsnCode", row["hsnCode"].orEmpty().ifBlank { "3004" })
                    put("barcode", row["barcode"].orEmpty())
                    put("gstPercent", row["gstPercent"]?.toDoubleOrNull() ?: 12.0)
                    put("minStockLevel", row["minStockLevel"]?.toIntOrNull() ?: 10)
                    put("rackNumber", row["rackNumber"].orEmpty().ifBlank { "A1" })
                    put("scheduleType", row["scheduleType"].orEmpty().ifBlank { "OTC" })
                })
                val batchNo = row["batchNumber"].orEmpty().trim()
                if (batchNo.isNotBlank()) {
                    batchesArr.put(JSONObject().apply {
                        put("medicineId", i.toLong())
                        put("medicineName", name)
                        put("batchNumber", batchNo)
                        put("quantity", row["quantity"]?.toIntOrNull() ?: 0)
                        put("mrp", row["mrp"]?.toDoubleOrNull() ?: 0.0)
                        put("sellingPrice", row["sellingPrice"]?.toDoubleOrNull() ?: 0.0)
                        put("purchasePrice", row["purchasePrice"]?.toDoubleOrNull() ?: 0.0)
                        put("supplierName", row["supplierName"].orEmpty().ifBlank { "Primary Distributor" })
                        put("expiryDateMillis", row["expiryDateMillis"]?.toLongOrNull() ?: (System.currentTimeMillis() + 180L * 86_400_000L))
                    })
                }
            }
            root.put("medicines", medsArr)
            root.put("batches", batchesArr)
            return root
        }

        private fun JSONObject.optLongSafe(key: String, default: Long = 0L): Long {
            val raw = opt(key) ?: return default
            return when (raw) {
                is Number -> raw.toLong()
                is String -> raw.trim().toLongOrNull() ?: raw.trim().toDoubleOrNull()?.toLong() ?: default
                else -> default
            }
        }

        private fun JSONObject.optIntSafe(key: String, default: Int = 0): Int =
            optLongSafe(key, default.toLong()).toInt()

        private fun JSONObject.optDoubleSafe(key: String, default: Double = 0.0): Double {
            val raw = opt(key) ?: return default
            return when (raw) {
                is Number -> raw.toDouble()
                is String -> raw.trim().toDoubleOrNull() ?: default
                else -> default
            }
        }

        private fun JSONObject.optBoolSafe(key: String, default: Boolean = false): Boolean {
            val raw = opt(key) ?: return default
            return when (raw) {
                is Boolean -> raw
                is String -> raw.equals("true", ignoreCase = true) || raw == "1"
                is Number -> raw.toInt() != 0
                else -> default
            }
        }

        suspend fun restoreFromJsonObject(
            db: AppDatabase,
            root: JSONObject,
            sourceFormat: String
        ): LocalRestoreResult {
            var restoredMeds = 0
            var restoredBatches = 0
            var restoredCustomers = 0
            var restoredSuppliers = 0
            var restoredSales = 0
            var restoredPurchases = 0
            var restoredRx = 0
            var restoredExpenses = 0
            var restoredStaff = 0
            var restoredOther = 0

            val now = System.currentTimeMillis()

            // 1. Settings (restore only if non-empty pharmacyName)
            root.optJSONObject("settings")?.let { sObj ->
                val cur = db.settingsDao().getSettingsOnce() ?: PharmacySettingsEntity()
                val pName = sObj.optString("pharmacyName").trim()
                if (pName.isNotBlank()) {
                    db.settingsDao().upsertSettings(
                        cur.copy(
                            pharmacyName = pName,
                            tagline = sObj.optString("tagline", cur.tagline),
                            address = sObj.optString("address", cur.address),
                            stateName = sObj.optString("stateName", cur.stateName),
                            contactNumber = sObj.optString("contactNumber", cur.contactNumber),
                            email = sObj.optString("email", cur.email),
                            gstin = sObj.optString("gstin", cur.gstin),
                            drugLicense20B = sObj.optString("drugLicense20B", cur.drugLicense20B),
                            drugLicense21B = sObj.optString("drugLicense21B", cur.drugLicense21B),
                            invoicePrefix = sObj.optString("invoicePrefix", cur.invoicePrefix),
                            languageCode = sObj.optString("languageCode", cur.languageCode),
                            themeMode = sObj.optString("themeMode", cur.themeMode),
                            nearExpiryAlertDays = sObj.optIntSafe("nearExpiryAlertDays", cur.nearExpiryAlertDays),
                            defaultLowStockThreshold = sObj.optIntSafe("defaultLowStockThreshold", cur.defaultLowStockThreshold)
                        )
                    )
                }
            }

            // 2. Branches
            val stage7Dao = db.stage7Dao()
            val orgId = stage7Dao.getPrimaryOrganization()?.id ?: run {
                stage7Dao.ensureDefaultOrgAndBranchSeeded(db.settingsDao().getSettingsOnce())
                stage7Dao.getPrimaryOrganization()?.id ?: 1L
            }
            root.optJSONArray("branches")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val code = obj.optString("branchCode").trim().ifBlank { "BR_${i + 1}" }
                    if (stage7Dao.getBranchByCode(orgId, code) == null) {
                        stage7Dao.insertBranch(
                            BranchEntity(
                                id = 0L,
                                orgId = orgId,
                                branchCode = code,
                                branchName = obj.optString("branchName").ifBlank { "Branch ${i + 1}" },
                                city = obj.optString("city", "Pune"),
                                stateName = obj.optString("stateName", "Maharashtra"),
                                isPrimary = i == 0,
                                status = obj.optString("status", "ACTIVE"),
                                createdAt = now,
                                updatedAt = now
                            )
                        )
                        restoredOther++
                    }
                }
            }

            // 3. Customers
            val customerIdMap = mutableMapOf<Long, Long>()
            val existingCustomers = db.customerDao().getAllCustomersOnce()
            val custByName = existingCustomers.associateBy { it.name.trim().lowercase(Locale.ROOT) }.toMutableMap()
            val custByMobile = existingCustomers.filter { it.mobile.isNotBlank() }.associateBy { it.mobile.trim() }.toMutableMap()
            root.optJSONArray("customers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val oldId = obj.optLongSafe("id", 0L)
                    val name = obj.optString("name").trim()
                    val mobile = obj.optString("mobile").trim()
                    if (name.isBlank()) continue
                    val nameKey = name.lowercase(Locale.ROOT)
                    val existing = custByName[nameKey] ?: if (mobile.isNotBlank()) custByMobile[mobile] else null
                    if (existing != null) {
                        if (oldId > 0L) customerIdMap[oldId] = existing.id
                    } else {
                        val c = CustomerEntity(
                            id = 0L,
                            name = name,
                            mobile = mobile,
                            altMobile = obj.optString("altMobile", ""),
                            address = obj.optString("address", ""),
                            city = obj.optString("city", ""),
                            stateName = obj.optString("stateName", "Maharashtra"),
                            pinCode = obj.optString("pinCode", ""),
                            gstin = obj.optString("gstin", ""),
                            email = obj.optString("email", ""),
                            customerType = obj.optString("customerType", "REGULAR"),
                            creditLimitPaise = obj.optLongSafe("creditLimitPaise", 500_000L),
                            notes = obj.optString("notes", ""),
                            isActive = obj.optBoolSafe("isActive", true),
                            outstandingBalancePaise = obj.optLongSafe("outstandingBalancePaise", 0L),
                            totalPurchasesPaise = obj.optLongSafe("totalPurchasesPaise", 0L),
                            isWalkIn = obj.optBoolSafe("isWalkIn", false),
                            createdAt = now,
                            updatedAt = now
                        )
                        val newId = db.customerDao().insertCustomer(c)
                        val saved = c.copy(id = newId)
                        custByName[nameKey] = saved
                        if (mobile.isNotBlank()) custByMobile[mobile] = saved
                        if (oldId > 0L) customerIdMap[oldId] = newId
                        restoredCustomers++
                    }
                }
            }

            // 4. Suppliers
            val supplierIdMap = mutableMapOf<Long, Long>()
            val existingSuppliers = db.supplierDao().getAllSuppliersOnce()
            val supByName = existingSuppliers.associateBy { it.name.trim().lowercase(Locale.ROOT) }.toMutableMap()
            val supByMobile = existingSuppliers.filter { it.mobile.isNotBlank() }.associateBy { it.mobile.trim() }.toMutableMap()
            val supByGstin = existingSuppliers.filter { it.gstin.isNotBlank() }.associateBy { it.gstin.trim().uppercase(Locale.ROOT) }.toMutableMap()
            root.optJSONArray("suppliers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val oldId = obj.optLongSafe("id", 0L)
                    val name = obj.optString("name").trim()
                    val mobile = obj.optString("mobile").trim()
                    val gstin = obj.optString("gstin").trim().uppercase(Locale.ROOT)
                    if (name.isBlank()) continue
                    val nameKey = name.lowercase(Locale.ROOT)
                    val existing = supByName[nameKey]
                        ?: (if (mobile.isNotBlank()) supByMobile[mobile] else null)
                        ?: (if (gstin.isNotBlank()) supByGstin[gstin] else null)
                    if (existing != null) {
                        if (oldId > 0L) supplierIdMap[oldId] = existing.id
                    } else {
                        val sp = SupplierEntity(
                            id = 0L,
                            name = name,
                            companyName = obj.optString("companyName", ""),
                            contactPerson = obj.optString("contactPerson", ""),
                            mobile = mobile,
                            altMobile = obj.optString("altMobile", ""),
                            email = obj.optString("email", ""),
                            address = obj.optString("address", ""),
                            city = obj.optString("city", ""),
                            stateName = obj.optString("stateName", "Maharashtra"),
                            pinCode = obj.optString("pinCode", ""),
                            gstin = gstin,
                            drugLicenseNo = obj.optString("drugLicenseNo", ""),
                            supplierType = obj.optString("supplierType", "WHOLESALER"),
                            openingBalancePaise = obj.optLongSafe("openingBalancePaise", 0L),
                            currentBalancePaise = obj.optLongSafe("currentBalancePaise", 0L),
                            paymentTermsDays = obj.optIntSafe("paymentTermsDays", 30),
                            notes = obj.optString("notes", ""),
                            isActive = true,
                            createdAt = now,
                            updatedAt = now
                        )
                        val newId = db.supplierDao().insertSupplier(sp)
                        val saved = sp.copy(id = newId)
                        supByName[nameKey] = saved
                        if (mobile.isNotBlank()) supByMobile[mobile] = saved
                        if (gstin.isNotBlank()) supByGstin[gstin] = saved
                        if (oldId > 0L) supplierIdMap[oldId] = newId
                        restoredSuppliers++
                    }
                }
            }

            // 5. Medicines
            val medicineIdMap = mutableMapOf<Long, Long>()
            val existingMeds = db.medicineDao().getAllMedicinesOnce()
            val medByName = existingMeds.associateBy { it.name.trim().lowercase(Locale.ROOT) }.toMutableMap()
            val medByBarcode = existingMeds.filter { it.barcode.isNotBlank() }.associateBy { it.barcode.trim() }.toMutableMap()
            root.optJSONArray("medicines")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val oldId = obj.optLongSafe("id", 0L)
                    val name = obj.optString("name").trim()
                    val barcode = obj.optString("barcode").trim()
                    if (name.isBlank()) continue
                    val nameKey = name.lowercase(Locale.ROOT)
                    val existing = medByName[nameKey] ?: if (barcode.isNotBlank()) medByBarcode[barcode] else null
                    if (existing != null) {
                        if (oldId > 0L) medicineIdMap[oldId] = existing.id
                    } else {
                        val med = MedicineEntity(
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
                            defaultGstPercent = obj.optDoubleSafe("gstPercent", 12.0),
                            barcode = barcode,
                            minStockLevel = obj.optIntSafe("minStockLevel", 10),
                            preferredMaxStock = obj.optIntSafe("preferredMaxStock", 200),
                            rackNumber = obj.optString("rackNumber", "A1"),
                            prescriptionRequired = obj.optBoolSafe("prescriptionRequired", false),
                            scheduleType = obj.optString("scheduleType", "OTC"),
                            notes = obj.optString("notes", ""),
                            createdAt = now,
                            updatedAt = now
                        )
                        val newId = db.medicineDao().insertMedicine(med)
                        val saved = med.copy(id = newId)
                        medByName[nameKey] = saved
                        if (barcode.isNotBlank()) medByBarcode[barcode] = saved
                        if (oldId > 0L) medicineIdMap[oldId] = newId
                        restoredMeds++
                    }
                }
            }

            // 6. Batches
            val batchIdMap = mutableMapOf<Long, Long>()
            val existingBatches = db.batchDao().getAllBatchesOnce()
            val batchKeys = existingBatches.associateBy { it.medicineId to it.batchNumber.trim().lowercase(Locale.ROOT) }.toMutableMap()
            root.optJSONArray("batches")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val oldBatchId = obj.optLongSafe("id", 0L)
                    val oldMedId = obj.optLongSafe("medicineId", 0L)
                    val medNameKey = obj.optString("medicineName").trim().lowercase(Locale.ROOT)
                    val targetMedId = medicineIdMap[oldMedId]
                        ?: medByName[medNameKey]?.id
                        ?: continue
                    val batchNumber = obj.optString("batchNumber").trim()
                    if (batchNumber.isBlank()) continue
                    val key = targetMedId to batchNumber.lowercase(Locale.ROOT)
                    val existing = batchKeys[key]
                    if (existing != null) {
                        if (oldBatchId > 0L) batchIdMap[oldBatchId] = existing.id
                    } else {
                        val b = MedicineBatchEntity(
                            id = 0L,
                            medicineId = targetMedId,
                            batchNumber = batchNumber,
                            manufacturingDateMillis = obj.optLongSafe("manufacturingDateMillis", now - 30L * 86_400_000L),
                            expiryDateMillis = obj.optLongSafe("expiryDateMillis", now + 180L * 86_400_000L),
                            purchasePrice = obj.optDoubleSafe("purchasePrice", 0.0),
                            mrp = obj.optDoubleSafe("mrp", 0.0),
                            sellingPrice = obj.optDoubleSafe("sellingPrice", 0.0),
                            gstPercent = obj.optDoubleSafe("gstPercent", 12.0),
                            supplierName = obj.optString("supplierName", "Primary Distributor"),
                            availableStock = obj.optIntSafe("quantity", 0),
                            freeQuantity = obj.optIntSafe("freeQuantity", 0),
                            batchStatus = obj.optString("batchStatus", "AVAILABLE"),
                            rackLocation = obj.optString("rackLocation", ""),
                            updatedAt = now
                        )
                        val newId = db.batchDao().insertBatch(b)
                        batchKeys[key] = b.copy(id = newId)
                        if (oldBatchId > 0L) batchIdMap[oldBatchId] = newId
                        restoredBatches++
                    }
                }
            }

            // 7. Sales Invoices + Items + Payments
            val saleIdMap = mutableMapOf<Long, Long>()
            root.optJSONArray("salesInvoices")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val oldId = obj.optLongSafe("id", 0L)
                    val invNo = obj.optString("invoiceNumber").trim()
                    if (invNo.isBlank()) continue
                    if (db.salesDao().countByInvoiceNumber(invNo) > 0) continue
                    val mappedCustId = obj.optLongSafe("customerId", 0L).takeIf { it > 0L }?.let { customerIdMap[it] }
                    val newId = db.salesDao().insertInvoice(
                        SalesInvoiceEntity(
                            id = 0L,
                            invoiceNumber = invNo,
                            customerId = mappedCustId,
                            customerName = obj.optString("customerName", "Walk-in Customer"),
                            customerMobile = obj.optString("customerMobile", ""),
                            customerAddress = obj.optString("customerAddress", ""),
                            customerGstin = obj.optString("customerGstin", ""),
                            placeOfSupply = obj.optString("placeOfSupply", "Maharashtra"),
                            isInterState = obj.optBoolSafe("isInterState", false),
                            pricingMode = obj.optString("pricingMode", "INCLUSIVE"),
                            totalItems = obj.optIntSafe("totalItems", 0),
                            totalQuantity = obj.optIntSafe("totalQuantity", 0),
                            subtotalTaxablePaise = obj.optLongSafe("subtotalTaxablePaise", 0L),
                            itemDiscountTotalPaise = obj.optLongSafe("itemDiscountTotalPaise", 0L),
                            invoiceDiscountPercent = obj.optString("invoiceDiscountPercent", "0"),
                            invoiceDiscountPaise = obj.optLongSafe("invoiceDiscountPaise", 0L),
                            cgstTotalPaise = obj.optLongSafe("cgstTotalPaise", 0L),
                            sgstTotalPaise = obj.optLongSafe("sgstTotalPaise", 0L),
                            igstTotalPaise = obj.optLongSafe("igstTotalPaise", 0L),
                            taxTotalPaise = obj.optLongSafe("taxTotalPaise", 0L),
                            preRoundTotalPaise = obj.optLongSafe("preRoundTotalPaise", 0L),
                            roundOffPaise = obj.optLongSafe("roundOffPaise", 0L),
                            grandTotalPaise = obj.optLongSafe("grandTotalPaise", 0L),
                            amountPaidPaise = obj.optLongSafe("amountPaidPaise", 0L),
                            balanceDuePaise = obj.optLongSafe("balanceDuePaise", 0L),
                            paymentStatus = obj.optString("paymentStatus", "PAID"),
                            primaryPaymentMode = obj.optString("primaryPaymentMode", "CASH"),
                            cashierName = obj.optString("cashierName", "Owner (Admin)"),
                            status = obj.optString("status", "COMPLETED"),
                            notes = obj.optString("notes", ""),
                            createdAt = obj.optLongSafe("createdAt", now)
                        )
                    )
                    if (oldId > 0L) saleIdMap[oldId] = newId
                    restoredSales++
                }
            }
            if (saleIdMap.isNotEmpty()) {
                root.optJSONArray("salesInvoiceItems")?.let { arr ->
                    val batchItems = mutableListOf<SalesInvoiceItemEntity>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val newInvId = saleIdMap[obj.optLongSafe("invoiceId", 0L)] ?: continue
                        batchItems += SalesInvoiceItemEntity(
                            id = 0L,
                            invoiceId = newInvId,
                            medicineId = medicineIdMap[obj.optLongSafe("medicineId", 0L)] ?: 0L,
                            batchId = batchIdMap[obj.optLongSafe("batchId", 0L)] ?: 0L,
                            medicineName = obj.optString("medicineName", ""),
                            genericName = obj.optString("genericName", ""),
                            hsnCode = obj.optString("hsnCode", "3004"),
                            batchNumber = obj.optString("batchNumber", ""),
                            expiryDateMillis = obj.optLongSafe("expiryDateMillis", now),
                            quantity = obj.optIntSafe("quantity", 0),
                            returnedQty = obj.optIntSafe("returnedQty", 0),
                            mrpPaise = obj.optLongSafe("mrpPaise", 0L),
                            originalPricePaise = obj.optLongSafe("originalPricePaise", 0L),
                            sellingPricePaise = obj.optLongSafe("sellingPricePaise", 0L),
                            discountPercent = obj.optString("discountPercent", "0"),
                            discountPaise = obj.optLongSafe("discountPaise", 0L),
                            gstPercent = obj.optString("gstPercent", "12"),
                            taxableValuePaise = obj.optLongSafe("taxableValuePaise", 0L),
                            cgstPaise = obj.optLongSafe("cgstPaise", 0L),
                            sgstPaise = obj.optLongSafe("sgstPaise", 0L),
                            igstPaise = obj.optLongSafe("igstPaise", 0L),
                            lineTotalPaise = obj.optLongSafe("lineTotalPaise", 0L),
                            pricingMode = obj.optString("pricingMode", "INCLUSIVE")
                        )
                    }
                    if (batchItems.isNotEmpty()) db.salesDao().insertItems(batchItems)
                }
                root.optJSONArray("salesPayments")?.let { arr ->
                    val pays = mutableListOf<SalesPaymentEntity>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val newInvId = saleIdMap[obj.optLongSafe("invoiceId", 0L)] ?: continue
                        pays += SalesPaymentEntity(
                            id = 0L,
                            invoiceId = newInvId,
                            paymentMode = obj.optString("paymentMode", "CASH"),
                            amountPaise = obj.optLongSafe("amountPaise", 0L),
                            receivedAmountPaise = obj.optLongSafe("receivedAmountPaise", 0L),
                            changeReturnedPaise = obj.optLongSafe("changeReturnedPaise", 0L),
                            referenceNumber = obj.optString("referenceNumber", ""),
                            recordedBy = obj.optString("recordedBy", "Backup Restore"),
                            paidAt = obj.optLongSafe("paidAt", now)
                        )
                    }
                    if (pays.isNotEmpty()) db.salesDao().insertPayments(pays)
                }
            }

            // 8. Purchase Invoices + Items + Payments
            val purchaseIdMap = mutableMapOf<Long, Long>()
            root.optJSONArray("purchaseInvoices")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val oldId = obj.optLongSafe("id", 0L)
                    val entryNo = obj.optString("purchaseEntryNumber").trim()
                    if (entryNo.isBlank()) continue
                    if (db.purchaseDao().countByEntryNumber(entryNo) > 0) continue
                    val mappedSupId = supplierIdMap[obj.optLongSafe("supplierId", 0L)]
                        ?: supByName[obj.optString("supplierName").trim().lowercase(Locale.ROOT)]?.id
                        ?: continue
                    val newId = db.purchaseDao().insertPurchase(
                        PurchaseInvoiceEntity(
                            id = 0L,
                            purchaseEntryNumber = entryNo,
                            supplierInvoiceNumber = obj.optString("supplierInvoiceNumber", entryNo),
                            supplierId = mappedSupId,
                            supplierName = obj.optString("supplierName", "Supplier"),
                            supplierGstin = obj.optString("supplierGstin", ""),
                            supplierState = obj.optString("supplierState", "Maharashtra"),
                            isInterState = obj.optBoolSafe("isInterState", false),
                            purchaseDateMillis = obj.optLongSafe("purchaseDateMillis", now),
                            invoiceDateMillis = obj.optLongSafe("invoiceDateMillis", now),
                            totalItems = obj.optIntSafe("totalItems", 0),
                            totalQuantity = obj.optIntSafe("totalQuantity", 0),
                            totalFreeQty = obj.optIntSafe("totalFreeQty", 0),
                            subtotalTaxablePaise = obj.optLongSafe("subtotalTaxablePaise", 0L),
                            discountTotalPaise = obj.optLongSafe("discountTotalPaise", 0L),
                            cgstTotalPaise = obj.optLongSafe("cgstTotalPaise", 0L),
                            sgstTotalPaise = obj.optLongSafe("sgstTotalPaise", 0L),
                            igstTotalPaise = obj.optLongSafe("igstTotalPaise", 0L),
                            taxTotalPaise = obj.optLongSafe("taxTotalPaise", 0L),
                            preRoundTotalPaise = obj.optLongSafe("preRoundTotalPaise", 0L),
                            roundOffPaise = obj.optLongSafe("roundOffPaise", 0L),
                            grandTotalPaise = obj.optLongSafe("grandTotalPaise", 0L),
                            amountPaidPaise = obj.optLongSafe("amountPaidPaise", 0L),
                            balanceDuePaise = obj.optLongSafe("balanceDuePaise", 0L),
                            paymentStatus = obj.optString("paymentStatus", "PAID"),
                            primaryPaymentMode = obj.optString("primaryPaymentMode", "CASH"),
                            status = obj.optString("status", "COMPLETED"),
                            notes = obj.optString("notes", ""),
                            createdBy = "Backup Restore",
                            createdAt = obj.optLongSafe("createdAt", now)
                        )
                    )
                    if (oldId > 0L) purchaseIdMap[oldId] = newId
                    restoredPurchases++
                }
            }
            if (purchaseIdMap.isNotEmpty()) {
                root.optJSONArray("purchaseInvoiceItems")?.let { arr ->
                    val pItems = mutableListOf<PurchaseInvoiceItemEntity>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val newPid = purchaseIdMap[obj.optLongSafe("purchaseId", 0L)] ?: continue
                        pItems += PurchaseInvoiceItemEntity(
                            id = 0L,
                            purchaseId = newPid,
                            medicineId = medicineIdMap[obj.optLongSafe("medicineId", 0L)] ?: 0L,
                            batchId = batchIdMap[obj.optLongSafe("batchId", 0L)] ?: 0L,
                            medicineName = obj.optString("medicineName", ""),
                            manufacturer = obj.optString("manufacturer", ""),
                            hsnCode = obj.optString("hsnCode", "3004"),
                            batchNumber = obj.optString("batchNumber", ""),
                            mfgDateMillis = obj.optLongSafe("mfgDateMillis", now),
                            expiryDateMillis = obj.optLongSafe("expiryDateMillis", now),
                            quantity = obj.optIntSafe("quantity", 0),
                            freeQuantity = obj.optIntSafe("freeQuantity", 0),
                            returnedQty = obj.optIntSafe("returnedQty", 0),
                            purchasePricePaise = obj.optLongSafe("purchasePricePaise", 0L),
                            mrpPaise = obj.optLongSafe("mrpPaise", 0L),
                            sellingPricePaise = obj.optLongSafe("sellingPricePaise", 0L),
                            discountPercent = obj.optString("discountPercent", "0"),
                            discountPaise = obj.optLongSafe("discountPaise", 0L),
                            gstPercent = obj.optString("gstPercent", "12"),
                            taxableValuePaise = obj.optLongSafe("taxableValuePaise", 0L),
                            cgstPaise = obj.optLongSafe("cgstPaise", 0L),
                            sgstPaise = obj.optLongSafe("sgstPaise", 0L),
                            igstPaise = obj.optLongSafe("igstPaise", 0L),
                            lineTotalPaise = obj.optLongSafe("lineTotalPaise", 0L)
                        )
                    }
                    if (pItems.isNotEmpty()) db.purchaseDao().insertPurchaseItems(pItems)
                }
            }

            // 9. Customer & Supplier Payments
            root.optJSONArray("customerPayments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val payNo = obj.optString("paymentNumber").trim()
                    val mappedCustId = customerIdMap[obj.optLongSafe("customerId", 0L)]
                        ?: custByName[obj.optString("customerName").trim().lowercase(Locale.ROOT)]?.id
                        ?: continue
                    if (payNo.isBlank() || db.customerStage4Dao().countPaymentByNumber(payNo) > 0) continue
                    val idemKey = obj.optString("idempotencyKey").ifBlank { "restore_cp_$payNo" }
                    if (db.customerStage4Dao().countPaymentByIdempotencyKey(idemKey) > 0) continue
                    db.customerStage4Dao().insertPayment(
                        CustomerPaymentEntity(
                            id = 0L,
                            paymentNumber = payNo,
                            customerId = mappedCustId,
                            customerName = obj.optString("customerName", ""),
                            amountPaise = obj.optLongSafe("amountPaise", 0L),
                            unallocatedPaise = obj.optLongSafe("unallocatedPaise", 0L),
                            paymentMode = obj.optString("paymentMode", "CASH"),
                            referenceNumber = obj.optString("referenceNumber", ""),
                            paymentDateMillis = obj.optLongSafe("paymentDateMillis", now),
                            notes = obj.optString("notes", ""),
                            recordedBy = obj.optString("recordedBy", "Backup Restore"),
                            idempotencyKey = idemKey,
                            createdAt = now
                        )
                    )
                    restoredOther++
                }
            }
            root.optJSONArray("purchasePayments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val payNo = obj.optString("paymentNumber").trim()
                    val mappedSupId = supplierIdMap[obj.optLongSafe("supplierId", 0L)]
                        ?: supByName[obj.optString("supplierName").trim().lowercase(Locale.ROOT)]?.id
                        ?: continue
                    if (payNo.isBlank() || db.purchaseDao().countPaymentByNumber(payNo) > 0) continue
                    val idemKey = obj.optString("idempotencyKey").ifBlank { "restore_sp_$payNo" }
                    if (db.purchaseDao().countPaymentByIdempotencyKey(idemKey) > 0) continue
                    db.purchaseDao().insertPayment(
                        PurchasePaymentEntity(
                            id = 0L,
                            paymentNumber = payNo,
                            supplierId = mappedSupId,
                            supplierName = obj.optString("supplierName", ""),
                            paymentMode = obj.optString("paymentMode", "CASH"),
                            amountPaise = obj.optLongSafe("amountPaise", 0L),
                            unallocatedPaise = obj.optLongSafe("unallocatedPaise", 0L),
                            referenceNumber = obj.optString("referenceNumber", ""),
                            paymentDateMillis = obj.optLongSafe("paymentDateMillis", now),
                            notes = obj.optString("notes", ""),
                            recordedBy = "Backup Restore",
                            idempotencyKey = idemKey,
                            createdAt = now
                        )
                    )
                    restoredOther++
                }
            }

            // 10. Prescriptions
            root.optJSONArray("prescriptions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rxNo = obj.optString("prescriptionNumber").trim()
                    if (rxNo.isBlank() || db.prescriptionDao().countByNumber(rxNo) > 0) continue
                    db.prescriptionDao().insertPrescription(
                        PrescriptionEntity(
                            id = 0L,
                            prescriptionNumber = rxNo,
                            customerId = obj.optLongSafe("customerId", 0L).takeIf { it > 0L }?.let { customerIdMap[it] },
                            customerName = obj.optString("customerName", ""),
                            patientName = obj.optString("patientName", "Patient"),
                            patientAge = obj.optString("patientAge", ""),
                            doctorName = obj.optString("doctorName", "Doctor"),
                            doctorRegNo = obj.optString("doctorRegNo", ""),
                            prescriptionDateMillis = obj.optLongSafe("prescriptionDateMillis", now),
                            category = obj.optString("category", "NEW"),
                            status = obj.optString("status", "PENDING_VERIFICATION"),
                            notes = obj.optString("notes", ""),
                            createdBy = "Backup Restore",
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    restoredRx++
                }
            }

            // 11. Expenses
            root.optJSONArray("expenses")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val expNo = obj.optString("expenseNumber").trim().ifBlank { "EXP_RESTORE_$i" }
                    val title = obj.optString("title").trim()
                    if (title.isBlank() || db.expenseDao().countByNumber(expNo) > 0) continue
                    db.expenseDao().insertExpense(
                        ExpenseEntity(
                            id = 0L,
                            expenseNumber = expNo,
                            title = title,
                            categoryName = obj.optString("categoryName", "Operational"),
                            amountPaise = obj.optLongSafe("amountPaise", 0L),
                            expenseDateMillis = obj.optLongSafe("expenseDateMillis", now),
                            paymentMode = obj.optString("paymentMode", "CASH"),
                            vendorName = obj.optString("vendorName", ""),
                            invoiceNumber = obj.optString("invoiceNumber", ""),
                            description = obj.optString("description", ""),
                            notes = obj.optString("notes", ""),
                            approvalStatus = obj.optString("approvalStatus", "APPROVED"),
                            createdBy = obj.optString("createdBy", "Backup Restore"),
                            createdAt = now
                        )
                    )
                    restoredExpenses++
                }
            }

            // 12. Employees
            val existingEmps = db.employeeDao().getAllEmployeesOnce()
            val empByCode = existingEmps.associateBy { it.employeeCode.trim().uppercase(Locale.ROOT) }.toMutableMap()
            root.optJSONArray("employees")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val code = obj.optString("employeeCode").trim().uppercase(Locale.ROOT)
                    if (code.isBlank() || code in empByCode || db.employeeDao().countByCode(code) > 0) continue
                    val emp = EmployeeEntity(
                        id = 0L,
                        employeeCode = code,
                        fullName = obj.optString("fullName", "Staff"),
                        mobile = obj.optString("mobile", ""),
                        email = obj.optString("email", ""),
                        address = obj.optString("address", ""),
                        joiningDateMillis = obj.optLongSafe("joiningDateMillis", now),
                        designation = obj.optString("designation", "Pharmacist"),
                        monthlySalaryPaise = obj.optLongSafe("monthlySalaryPaise", 0L),
                        shiftName = obj.optString("shiftName", "General (9AM–9PM)"),
                        emergencyContact = obj.optString("emergencyContact", ""),
                        status = obj.optString("status", "ACTIVE"),
                        notes = obj.optString("notes", ""),
                        createdAt = now,
                        updatedAt = now
                    )
                    val newId = db.employeeDao().insertEmployee(emp)
                    empByCode[code] = emp.copy(id = newId)
                    restoredStaff++
                }
            }

            val total = restoredMeds + restoredBatches + restoredCustomers + restoredSuppliers +
                restoredSales + restoredPurchases + restoredRx + restoredExpenses + restoredStaff + restoredOther
            val parts = buildList {
                if (restoredMeds > 0) add("$restoredMeds meds")
                if (restoredBatches > 0) add("$restoredBatches batches")
                if (restoredSales > 0) add("$restoredSales sales")
                if (restoredPurchases > 0) add("$restoredPurchases purchases")
                if (restoredCustomers > 0) add("$restoredCustomers customers")
                if (restoredSuppliers > 0) add("$restoredSuppliers suppliers")
                if (restoredRx > 0) add("$restoredRx Rx")
                if (restoredExpenses > 0) add("$restoredExpenses expenses")
                if (restoredStaff > 0) add("$restoredStaff staff")
                if (restoredOther > 0) add("$restoredOther other")
            }
            val summary = if (total == 0) {
                "All records from $sourceFormat backup are already present. No duplicates added."
            } else {
                "Restored from $sourceFormat: ${parts.joinToString(", ")}."
            }
            return LocalRestoreResult(totalRestored = total, summary = summary, sourceFormat = sourceFormat)
        }
    }
}
