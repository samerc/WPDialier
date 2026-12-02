package com.fancyshark.wpdialer.data

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** A contact as a QR code (vCard 3.0 text), and the reverse via [VCardImport]. */
object ContactQr {

    private fun esc(v: String): String =
        v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")

    /** Compact vCard: name, numbers, emails, company. No photo — keeps the code scannable. */
    fun vcard(
        name: String,
        phones: List<String>,
        emails: List<String>,
        company: String? = null,
    ): String = buildString {
        append("BEGIN:VCARD\nVERSION:3.0\n")
        append("FN:").append(esc(name)).append('\n')
        append("N:").append(esc(name)).append(";;;;\n")
        phones.distinct().forEach { append("TEL:").append(it.trim()).append('\n') }
        emails.distinct().forEach { append("EMAIL:").append(it.trim()).append('\n') }
        if (!company.isNullOrBlank()) append("ORG:").append(esc(company)).append('\n')
        append("END:VCARD\n")
    }

    /** Black-on-white QR (always light: dark-on-dark doesn't scan). Null if too long to encode. */
    fun bitmap(text: String, size: Int = 720): Bitmap? = runCatching {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val px = IntArray(m.width * m.height)
        for (y in 0 until m.height) for (x in 0 until m.width) {
            px[y * m.width + x] = if (m[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
    }.getOrNull()

    /** Opens Google's code scanner; [onText] gets the raw QR text. No camera permission needed. */
    fun scan(context: android.content.Context, onText: (String) -> Unit, onFail: () -> Unit) {
        val options = com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE)
            .build()
        com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(context, options)
            .startScan()
            .addOnSuccessListener { b -> b.rawValue?.let(onText) ?: onFail() }
            .addOnFailureListener { onFail() }
    }
}
