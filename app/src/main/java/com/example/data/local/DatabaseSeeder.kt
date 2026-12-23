package com.example.data.local

import java.util.Calendar

object DatabaseSeeder {
    private fun daysFromNow(days: Int): Long {
        return Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, days)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun hoursAgo(hours: Int): Long {
        return System.currentTimeMillis() - hours * 3_600_000L
    }

    suspend fun seedIfEmpty(db: AppDatabase) {
        val settingsDao = db.settingsDao()
        if (settingsDao.getSettingsOnce() == null) {
            settingsDao.upsertSettings(PharmacySettingsEntity())
        }

        val medicineDao = db.medicineDao()
        if (medicineDao.countMedicines() > 0) return

        val batchDao = db.batchDao()
        val auditDao = db.auditLogDao()
        val metricsDao = db.metricsDao()

        data class SeedMed(
            val med: MedicineEntity,
            val batches: List<MedicineBatchEntity>
        )

        val seedList = listOf(
            SeedMed(
                MedicineEntity(
                    name = "Dolo 650",
                    genericName = "Paracetamol 650mg",
                    brandName = "Dolo",
                    manufacturer = "Micro Labs Ltd",
                    category = "Tablets",
                    composition = "Paracetamol IP 650 mg",
                    strength = "650 mg",
                    dosageForm = "Tablet",
                    packSize = "Strip of 15 Tablets",
                    hsnCode = "30049099",
                    defaultGstPercent = 12.0,
                    barcode = "8901117021045",
                    minStockLevel = 40,
                    rackNumber = "A-01",
                    prescriptionRequired = false,
                    scheduleType = "OTC",
                    unitsSoldMonth = 312,
                    notes = "Fast-moving antipyretic & analgesic"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "DL26A14",
                        manufacturingDateMillis = daysFromNow(-180), expiryDateMillis = daysFromNow(365),
                        purchasePrice = 21.40, mrp = 33.80, sellingPrice = 30.50,
                        gstPercent = 12.0, supplierName = "Sahyadri Pharma Distributors", availableStock = 145
                    ),
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "DL25K09",
                        manufacturingDateMillis = daysFromNow(-310), expiryDateMillis = daysFromNow(24),
                        purchasePrice = 20.80, mrp = 32.50, sellingPrice = 29.00,
                        gstPercent = 12.0, supplierName = "Deccan Medico Agencies", availableStock = 18
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Augmentin 625 Duo",
                    genericName = "Amoxycillin & Clavulanate",
                    brandName = "Augmentin",
                    manufacturer = "GSK Pharmaceuticals",
                    category = "Antibiotics",
                    composition = "Amoxycillin 500mg + Clavulanic Acid 125mg",
                    strength = "625 mg",
                    dosageForm = "Tablet",
                    packSize = "Strip of 10 Tablets",
                    hsnCode = "30041010",
                    defaultGstPercent = 12.0,
                    barcode = "8901571012442",
                    minStockLevel = 25,
                    rackNumber = "B-03",
                    prescriptionRequired = true,
                    scheduleType = "H",
                    unitsSoldMonth = 184,
                    notes = "Store below 25°C in a dry place"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "AG625M9",
                        manufacturingDateMillis = daysFromNow(-140), expiryDateMillis = daysFromNow(290),
                        purchasePrice = 148.00, mrp = 204.90, sellingPrice = 188.00,
                        gstPercent = 12.0, supplierName = "Pune Healthcare Agency", availableStock = 52
                    ),
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "AG624E2",
                        manufacturingDateMillis = daysFromNow(-420), expiryDateMillis = daysFromNow(-14),
                        purchasePrice = 142.00, mrp = 198.00, sellingPrice = 180.00,
                        gstPercent = 12.0, supplierName = "Pune Healthcare Agency", availableStock = 7
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Pan-D Capsule",
                    genericName = "Pantoprazole & Domperidone",
                    brandName = "Pan-D",
                    manufacturer = "Alkem Laboratories",
                    category = "Capsules",
                    composition = "Pantoprazole 40mg + Domperidone 30mg SR",
                    strength = "40mg/30mg",
                    dosageForm = "Capsule",
                    packSize = "Strip of 15 Capsules",
                    hsnCode = "30049039",
                    defaultGstPercent = 12.0,
                    barcode = "8902267004189",
                    minStockLevel = 30,
                    rackNumber = "A-04",
                    prescriptionRequired = true,
                    scheduleType = "H",
                    unitsSoldMonth = 248,
                    notes = "Take before breakfast"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "PND2607",
                        manufacturingDateMillis = daysFromNow(-90), expiryDateMillis = daysFromNow(440),
                        purchasePrice = 132.50, mrp = 199.00, sellingPrice = 182.00,
                        gstPercent = 12.0, supplierName = "Sahyadri Pharma Distributors", availableStock = 68
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Azithral 500",
                    genericName = "Azithromycin 500mg",
                    brandName = "Azithral",
                    manufacturer = "Alembic Pharma",
                    category = "Antibiotics",
                    composition = "Azithromycin IP 500mg",
                    strength = "500 mg",
                    dosageForm = "Tablet",
                    packSize = "Strip of 5 Tablets",
                    hsnCode = "30042064",
                    defaultGstPercent = 12.0,
                    barcode = "8901185003110",
                    minStockLevel = 20,
                    rackNumber = "B-01",
                    prescriptionRequired = true,
                    scheduleType = "H1",
                    unitsSoldMonth = 162,
                    notes = "Schedule H1 register entry mandatory"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "AZ50B2",
                        manufacturingDateMillis = daysFromNow(-210), expiryDateMillis = daysFromNow(48),
                        purchasePrice = 84.00, mrp = 122.00, sellingPrice = 112.00,
                        gstPercent = 12.0, supplierName = "Western India Pharma", availableStock = 14
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Shelcal 500",
                    genericName = "Calcium & Vitamin D3",
                    brandName = "Shelcal",
                    manufacturer = "Torrent Pharma",
                    category = "OTC & Wellness",
                    composition = "Elemental Calcium 500mg + Vit D3 250 IU",
                    strength = "500 mg",
                    dosageForm = "Tablet",
                    packSize = "Strip of 15 Tablets",
                    hsnCode = "30045010",
                    defaultGstPercent = 12.0,
                    barcode = "8904017801234",
                    minStockLevel = 25,
                    rackNumber = "C-02",
                    prescriptionRequired = false,
                    scheduleType = "OTC",
                    unitsSoldMonth = 195,
                    notes = "High demand bone health supplement"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "SHL88C",
                        manufacturingDateMillis = daysFromNow(-120), expiryDateMillis = daysFromNow(320),
                        purchasePrice = 96.50, mrp = 144.30, sellingPrice = 132.00,
                        gstPercent = 12.0, supplierName = "Deccan Medico Agencies", availableStock = 82
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Telma 40",
                    genericName = "Telmisartan 40mg",
                    brandName = "Telma",
                    manufacturer = "Glenmark Pharma",
                    category = "Cardiology",
                    composition = "Telmisartan IP 40mg",
                    strength = "40 mg",
                    dosageForm = "Tablet",
                    packSize = "Strip of 30 Tablets",
                    hsnCode = "30049069",
                    defaultGstPercent = 12.0,
                    barcode = "8904091108762",
                    minStockLevel = 18,
                    rackNumber = "D-01",
                    prescriptionRequired = true,
                    scheduleType = "H",
                    unitsSoldMonth = 140,
                    notes = "Regular chronic care refill medicine"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "TLM40N1",
                        manufacturingDateMillis = daysFromNow(-100), expiryDateMillis = daysFromNow(82),
                        purchasePrice = 158.00, mrp = 228.00, sellingPrice = 208.00,
                        gstPercent = 12.0, supplierName = "Pune Healthcare Agency", availableStock = 12
                    ),
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "TLM40N9",
                        manufacturingDateMillis = daysFromNow(-30), expiryDateMillis = daysFromNow(510),
                        purchasePrice = 161.00, mrp = 232.00, sellingPrice = 212.00,
                        gstPercent = 12.0, supplierName = "Pune Healthcare Agency", availableStock = 36
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Glycomet-GP 2",
                    genericName = "Glimepiride & Metformin",
                    brandName = "Glycomet-GP",
                    manufacturer = "USV Pvt Ltd",
                    category = "Diabetes",
                    composition = "Glimepiride 2mg + Metformin 500mg SR",
                    strength = "2mg/500mg",
                    dosageForm = "Tablet",
                    packSize = "Strip of 15 Tablets",
                    hsnCode = "30049061",
                    defaultGstPercent = 5.0,
                    barcode = "8901296045217",
                    minStockLevel = 20,
                    rackNumber = "D-04",
                    prescriptionRequired = true,
                    scheduleType = "H",
                    unitsSoldMonth = 156,
                    notes = "Essential anti-diabetic 5% GST slab"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "GLP25X4",
                        manufacturingDateMillis = daysFromNow(-150), expiryDateMillis = daysFromNow(145),
                        purchasePrice = 112.00, mrp = 159.50, sellingPrice = 148.00,
                        gstPercent = 5.0, supplierName = "Western India Pharma", availableStock = 44
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Montair LC",
                    genericName = "Montelukast & Levocetirizine",
                    brandName = "Montair LC",
                    manufacturer = "Cipla Ltd",
                    category = "Tablets",
                    composition = "Montelukast 10mg + Levocetirizine 5mg",
                    strength = "10mg/5mg",
                    dosageForm = "Tablet",
                    packSize = "Strip of 15 Tablets",
                    hsnCode = "30049099",
                    defaultGstPercent = 12.0,
                    barcode = "8901119008911",
                    minStockLevel = 25,
                    rackNumber = "A-07",
                    prescriptionRequired = true,
                    scheduleType = "H",
                    unitsSoldMonth = 129,
                    notes = "Anti-allergic; evening dose"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "MTC77A",
                        manufacturingDateMillis = daysFromNow(-240), expiryDateMillis = daysFromNow(19),
                        purchasePrice = 225.00, mrp = 329.00, sellingPrice = 299.00,
                        gstPercent = 12.0, supplierName = "Sahyadri Pharma Distributors", availableStock = 9
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Gelusil MPS Syrup",
                    genericName = "Aluminium & Magnesium Antacid",
                    brandName = "Gelusil",
                    manufacturer = "Pfizer India",
                    category = "Syrups",
                    composition = "Aluminium Hydroxide + Magnesium Hydroxide + Simethicone",
                    strength = "200 ml",
                    dosageForm = "Syrup",
                    packSize = "Bottle of 200 ml",
                    hsnCode = "30049031",
                    defaultGstPercent = 12.0,
                    barcode = "8901053021889",
                    minStockLevel = 15,
                    rackNumber = "S-02",
                    prescriptionRequired = false,
                    scheduleType = "OTC",
                    unitsSoldMonth = 88,
                    notes = "Mint flavour liquid antacid"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "GEL24R8",
                        manufacturingDateMillis = daysFromNow(-395), expiryDateMillis = daysFromNow(-8),
                        purchasePrice = 98.00, mrp = 148.00, sellingPrice = 135.00,
                        gstPercent = 12.0, supplierName = "Deccan Medico Agencies", availableStock = 5
                    ),
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "GEL26P1",
                        manufacturingDateMillis = daysFromNow(-60), expiryDateMillis = daysFromNow(400),
                        purchasePrice = 104.00, mrp = 156.00, sellingPrice = 142.00,
                        gstPercent = 12.0, supplierName = "Deccan Medico Agencies", availableStock = 24
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Volini Pain Relief Gel",
                    genericName = "Diclofenac Diethylamine",
                    brandName = "Volini",
                    manufacturer = "Sun Pharma",
                    category = "Ointments",
                    composition = "Diclofenac + Linseed Oil + Methyl Salicylate + Menthol",
                    strength = "30 g",
                    dosageForm = "Gel",
                    packSize = "Tube of 30 g",
                    hsnCode = "30049069",
                    defaultGstPercent = 12.0,
                    barcode = "8901148246102",
                    minStockLevel = 20,
                    rackNumber = "E-01",
                    prescriptionRequired = false,
                    scheduleType = "OTC",
                    unitsSoldMonth = 104,
                    notes = "Topical pain relief gel"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "VLN30B5",
                        manufacturingDateMillis = daysFromNow(-110), expiryDateMillis = daysFromNow(280),
                        purchasePrice = 86.00, mrp = 130.00, sellingPrice = 120.00,
                        gstPercent = 12.0, supplierName = "Sahyadri Pharma Distributors", availableStock = 31
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Becosules Z Capsule",
                    genericName = "Vitamin B-Complex & Zinc",
                    brandName = "Becosules",
                    manufacturer = "Pfizer India",
                    category = "Capsules",
                    composition = "B-Complex Forte + Vitamin C + Zinc Sulphate",
                    strength = "Standard",
                    dosageForm = "Capsule",
                    packSize = "Strip of 20 Capsules",
                    hsnCode = "30045039",
                    defaultGstPercent = 18.0,
                    barcode = "8901053011224",
                    minStockLevel = 30,
                    rackNumber = "C-01",
                    prescriptionRequired = false,
                    scheduleType = "OTC",
                    unitsSoldMonth = 215,
                    notes = "18% GST nutritional formulation"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "BCZ11M2",
                        manufacturingDateMillis = daysFromNow(-75), expiryDateMillis = daysFromNow(315),
                        purchasePrice = 37.00, mrp = 54.60, sellingPrice = 50.00,
                        gstPercent = 18.0, supplierName = "Western India Pharma", availableStock = 96
                    )
                )
            ),
            SeedMed(
                MedicineEntity(
                    name = "Alprax 0.25",
                    genericName = "Alprazolam 0.25mg",
                    brandName = "Alprax",
                    manufacturer = "Torrent Pharma",
                    category = "Tablets",
                    composition = "Alprazolam IP 0.25mg",
                    strength = "0.25 mg",
                    dosageForm = "Tablet",
                    packSize = "Strip of 15 Tablets",
                    hsnCode = "30049099",
                    defaultGstPercent = 12.0,
                    barcode = "8904017809988",
                    minStockLevel = 10,
                    rackNumber = "LOCK-01",
                    prescriptionRequired = true,
                    scheduleType = "H1",
                    unitsSoldMonth = 32,
                    notes = "Keep in locked cabinet; pharmacist verification mandatory"
                ),
                listOf(
                    MedicineBatchEntity(
                        medicineId = 0, batchNumber = "ALP25C4",
                        manufacturingDateMillis = daysFromNow(-160), expiryDateMillis = daysFromNow(130),
                        purchasePrice = 19.50, mrp = 29.80, sellingPrice = 28.00,
                        gstPercent = 12.0, supplierName = "Pune Healthcare Agency", availableStock = 18
                    )
                )
            )
        )

        seedList.forEach { item ->
            val medId = medicineDao.insertMedicine(item.med)
            val batches = item.batches.map { it.copy(medicineId = medId) }
            batchDao.insertBatches(batches)
            auditDao.insertLog(
                StockAuditLogEntity(
                    medicineId = medId,
                    medicineName = item.med.name,
                    batchId = null,
                    batchNumber = batches.joinToString(", ") { it.batchNumber },
                    actionType = "INITIAL_STOCK",
                    previousQty = 0,
                    newQty = batches.sumOf { it.availableStock },
                    deltaQty = batches.sumOf { it.availableStock },
                    reason = "Initial opening inventory imported",
                    timestamp = hoursAgo((6..96).random())
                )
            )
        }

        // Seed dashboard metrics for Daily / Weekly / Monthly charts
        if (metricsDao.countMetrics() == 0) {
            metricsDao.insertMetrics(
                listOf(
                    // Daily (last 7 days)
                    DailyMetricEntity(dayLabel = "Mon", periodType = "DAILY", sortOrder = 1, salesAmount = 14800.0, purchaseAmount = 9200.0, grossProfitEstimate = 3420.0, billCount = 46),
                    DailyMetricEntity(dayLabel = "Tue", periodType = "DAILY", sortOrder = 2, salesAmount = 18250.0, purchaseAmount = 12100.0, grossProfitEstimate = 4280.0, billCount = 58),
                    DailyMetricEntity(dayLabel = "Wed", periodType = "DAILY", sortOrder = 3, salesAmount = 16100.0, purchaseAmount = 8600.0, grossProfitEstimate = 3810.0, billCount = 52),
                    DailyMetricEntity(dayLabel = "Thu", periodType = "DAILY", sortOrder = 4, salesAmount = 21900.0, purchaseAmount = 15400.0, grossProfitEstimate = 5140.0, billCount = 67),
                    DailyMetricEntity(dayLabel = "Fri", periodType = "DAILY", sortOrder = 5, salesAmount = 19400.0, purchaseAmount = 10900.0, grossProfitEstimate = 4560.0, billCount = 61),
                    DailyMetricEntity(dayLabel = "Sat", periodType = "DAILY", sortOrder = 6, salesAmount = 24600.0, purchaseAmount = 14200.0, grossProfitEstimate = 5910.0, billCount = 74),
                    DailyMetricEntity(dayLabel = "Today", periodType = "DAILY", sortOrder = 7, salesAmount = 22480.0, purchaseAmount = 13850.0, grossProfitEstimate = 5390.0, billCount = 63),

                    // Weekly (last 6 weeks)
                    DailyMetricEntity(dayLabel = "W1", periodType = "WEEKLY", sortOrder = 1, salesAmount = 108400.0, purchaseAmount = 74200.0, grossProfitEstimate = 24800.0, billCount = 312),
                    DailyMetricEntity(dayLabel = "W2", periodType = "WEEKLY", sortOrder = 2, salesAmount = 121900.0, purchaseAmount = 81500.0, grossProfitEstimate = 28100.0, billCount = 348),
                    DailyMetricEntity(dayLabel = "W3", periodType = "WEEKLY", sortOrder = 3, salesAmount = 114200.0, purchaseAmount = 76800.0, grossProfitEstimate = 26400.0, billCount = 329),
                    DailyMetricEntity(dayLabel = "W4", periodType = "WEEKLY", sortOrder = 4, salesAmount = 132500.0, purchaseAmount = 89000.0, grossProfitEstimate = 31200.0, billCount = 381),
                    DailyMetricEntity(dayLabel = "W5", periodType = "WEEKLY", sortOrder = 5, salesAmount = 128900.0, purchaseAmount = 84300.0, grossProfitEstimate = 29900.0, billCount = 368),
                    DailyMetricEntity(dayLabel = "This Wk", periodType = "WEEKLY", sortOrder = 6, salesAmount = 137530.0, purchaseAmount = 84250.0, grossProfitEstimate = 32510.0, billCount = 421),

                    // Monthly (last 6 months)
                    DailyMetricEntity(dayLabel = "Jul", periodType = "MONTHLY", sortOrder = 1, salesAmount = 468000.0, purchaseAmount = 324000.0, grossProfitEstimate = 108500.0, billCount = 1320),
                    DailyMetricEntity(dayLabel = "Aug", periodType = "MONTHLY", sortOrder = 2, salesAmount = 492000.0, purchaseAmount = 338000.0, grossProfitEstimate = 115200.0, billCount = 1384),
                    DailyMetricEntity(dayLabel = "Sep", periodType = "MONTHLY", sortOrder = 3, salesAmount = 518500.0, purchaseAmount = 351000.0, grossProfitEstimate = 122800.0, billCount = 1456),
                    DailyMetricEntity(dayLabel = "Oct", periodType = "MONTHLY", sortOrder = 4, salesAmount = 544000.0, purchaseAmount = 369000.0, grossProfitEstimate = 129400.0, billCount = 1521),
                    DailyMetricEntity(dayLabel = "Nov", periodType = "MONTHLY", sortOrder = 5, salesAmount = 529800.0, purchaseAmount = 356000.0, grossProfitEstimate = 125100.0, billCount = 1490),
                    DailyMetricEntity(dayLabel = "Dec", periodType = "MONTHLY", sortOrder = 6, salesAmount = 576200.0, purchaseAmount = 381000.0, grossProfitEstimate = 137800.0, billCount = 1612)
                )
            )
            metricsDao.insertTransactions(
                listOf(
                    RecentTransactionEntity(invoiceRef = "MCP-26-1042", partyName = "Ramesh Kulkarni", txnType = "SALE", amount = 842.0, paymentMode = "UPI", timestamp = hoursAgo(1)),
                    RecentTransactionEntity(invoiceRef = "PUR-8812", partyName = "Sahyadri Pharma Distributors", txnType = "PURCHASE", amount = 13850.0, paymentMode = "Bank", timestamp = hoursAgo(2)),
                    RecentTransactionEntity(invoiceRef = "MCP-26-1041", partyName = "Priya Deshmukh", txnType = "SALE", amount = 1265.0, paymentMode = "Card", timestamp = hoursAgo(3)),
                    RecentTransactionEntity(invoiceRef = "MCP-26-1040", partyName = "Walk-in Customer", txnType = "SALE", amount = 318.0, paymentMode = "Cash", timestamp = hoursAgo(4)),
                    RecentTransactionEntity(invoiceRef = "MCP-26-1039", partyName = "Suresh Patil", txnType = "SALE", amount = 1940.0, paymentMode = "Credit", timestamp = hoursAgo(6))
                )
            )
        }
    }
}
