package com.example.utils

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.SalesInvoiceFull
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

data class ThermalPrinterDevice(
    val name: String,
    val address: String
)

/**
 * ESC/POS Bluetooth thermal printer manager supporting 58mm (32-col) and 80mm (48-col) receipts.
 * Gracefully degrades with descriptive error messages when Bluetooth or a printer is unavailable.
 */
object ThermalPrinterManager {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @SuppressLint("MissingPermission")
    fun listPairedPrinters(context: Context): Result<List<ThermalPrinterDevice>> {
        return try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter = manager?.adapter
                ?: return Result.failure(IllegalStateException("Bluetooth is not supported on this device."))
            if (!adapter.isEnabled) {
                return Result.failure(IllegalStateException("Bluetooth is turned off. Enable Bluetooth to discover printers."))
            }
            val bonded: Set<BluetoothDevice> = adapter.bondedDevices ?: emptySet()
            Result.success(
                bonded.map { ThermalPrinterDevice(it.name ?: "Unnamed Printer", it.address) }
            )
        } catch (se: SecurityException) {
            Result.failure(IllegalStateException("Bluetooth permission is required to view paired printers."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendBytesToPrinter(
        context: Context,
        deviceAddress: String,
        bytes: ByteArray
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (deviceAddress.isBlank()) {
            return@withContext Result.failure(IllegalStateException("No thermal printer selected. Configure one in Settings."))
        }
        try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = manager?.adapter
                ?: return@withContext Result.failure(IllegalStateException("Bluetooth unavailable on this device."))
            if (!adapter.isEnabled) {
                return@withContext Result.failure(IllegalStateException("Turn on Bluetooth before printing."))
            }
            val device = adapter.getRemoteDevice(deviceAddress)
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.use { s ->
                s.connect()
                s.outputStream.write(bytes)
                s.outputStream.flush()
            }
            Result.success(Unit)
        } catch (se: SecurityException) {
            Result.failure(IllegalStateException("Bluetooth Connect permission denied."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Printer unavailable: ${e.message ?: "Could not connect"}"))
        }
    }

    fun buildTestPrintBytes(settings: PharmacySettingsEntity, paperWidthMm: Int = 58): ByteArray {
        val cols = if (paperWidthMm >= 80) 48 else 32
        val sep = "-".repeat(cols)
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1B, 0x40)) // ESC @ init
        out.write(byteArrayOf(0x1B, 0x61, 0x01)) // center
        out.write(byteArrayOf(0x1B, 0x45, 0x01)) // bold on
        out.write("${settings.pharmacyName}\n".toByteArray())
        out.write(byteArrayOf(0x1B, 0x45, 0x00)) // bold off
        out.write("MEDICARE PRO THERMAL TEST\n".toByteArray())
        out.write("$sep\n".toByteArray())
        out.write("Paper: ${paperWidthMm}mm ($cols cols)\n".toByteArray())
        out.write("GSTIN: ${settings.gstin}\n".toByteArray())
        out.write("Date: ${PharmacyFormatters.formatDateTime(System.currentTimeMillis())}\n".toByteArray())
        out.write("$sep\n".toByteArray())
        out.write("Printer connection OK!\n\n\n\n".toByteArray())
        out.write(byteArrayOf(0x1D, 0x56, 0x41, 0x10)) // cut
        return out.toByteArray()
    }

    fun buildInvoiceEscPosBytes(
        full: SalesInvoiceFull,
        settings: PharmacySettingsEntity,
        paperWidthMm: Int = 58
    ): ByteArray {
        val inv = full.invoice
        val cols = if (paperWidthMm >= 80) 48 else 32
        val sep = "-".repeat(cols)
        val out = ByteArrayOutputStream()

        fun linePair(left: String, right: String): String {
            val maxLeft = (cols - right.length - 1).coerceAtLeast(1)
            val l = if (left.length > maxLeft) left.take(maxLeft) else left
            val spaces = (cols - l.length - right.length).coerceAtLeast(1)
            return l + " ".repeat(spaces) + right + "\n"
        }

        out.write(byteArrayOf(0x1B, 0x40)) // init
        out.write(byteArrayOf(0x1B, 0x61, 0x01)) // center
        out.write(byteArrayOf(0x1B, 0x45, 0x01))
        out.write("${settings.pharmacyName.take(cols)}\n".toByteArray())
        out.write(byteArrayOf(0x1B, 0x45, 0x00))
        out.write("GSTIN: ${settings.gstin}\n".toByteArray())
        out.write("DL: ${settings.drugLicense20B}\n".toByteArray())
        out.write("$sep\n".toByteArray())

        out.write(byteArrayOf(0x1B, 0x61, 0x00)) // left
        out.write(linePair("Inv: ${inv.invoiceNumber}", PharmacyFormatters.formatMonthYear(inv.createdAt)).toByteArray())
        out.write("Cust: ${inv.customerName.take(cols - 6)}\n".toByteArray())
        out.write("$sep\n".toByteArray())

        full.items.forEach { item ->
            out.write("${item.medicineName.take(cols)}\n".toByteArray())
            val detail = "${item.batchNumber.take(8)} ${item.quantity}x${GstEngine.fromPaise(item.sellingPricePaise)}"
            val amt = GstEngine.fromPaise(item.lineTotalPaise).toPlainString()
            out.write(linePair(detail, amt).toByteArray())
        }

        out.write("$sep\n".toByteArray())
        out.write(linePair("Taxable", GstEngine.fromPaise(inv.subtotalTaxablePaise).toPlainString()).toByteArray())
        if (inv.isInterState) {
            out.write(linePair("IGST", GstEngine.fromPaise(inv.igstTotalPaise).toPlainString()).toByteArray())
        } else {
            out.write(linePair("CGST", GstEngine.fromPaise(inv.cgstTotalPaise).toPlainString()).toByteArray())
            out.write(linePair("SGST", GstEngine.fromPaise(inv.sgstTotalPaise).toPlainString()).toByteArray())
        }
        out.write(linePair("Round Off", GstEngine.fromPaise(inv.roundOffPaise).toPlainString()).toByteArray())
        out.write(byteArrayOf(0x1B, 0x45, 0x01))
        out.write(linePair("TOTAL INR", GstEngine.fromPaise(inv.grandTotalPaise).toPlainString()).toByteArray())
        out.write(byteArrayOf(0x1B, 0x45, 0x00))
        out.write(linePair("Paid (${inv.primaryPaymentMode})", GstEngine.fromPaise(inv.amountPaidPaise).toPlainString()).toByteArray())
        if (inv.balanceDuePaise > 0) {
            out.write(linePair("BALANCE DUE", GstEngine.fromPaise(inv.balanceDuePaise).toPlainString()).toByteArray())
        }

        out.write("$sep\n".toByteArray())
        out.write(byteArrayOf(0x1B, 0x61, 0x01))
        out.write("Thank you! Get well soon.\n\n\n\n".toByteArray())
        out.write(byteArrayOf(0x1D, 0x56, 0x41, 0x10)) // cut
        return out.toByteArray()
    }
}
