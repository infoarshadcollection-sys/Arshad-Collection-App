package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.model.AppSettings
import com.example.data.model.CustomerOrder
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfInvoiceGenerator {

  fun generateAndShareInvoice(
    context: Context,
    order: CustomerOrder,
    settings: AppSettings = AppSettings()
  ) {
    try {
      val file = generateInvoicePdf(context, order, settings)
      sharePdf(context, file, order.orderNumber)
    } catch (e: Exception) {
      Toast.makeText(context, "Could not generate invoice: ${e.message}", Toast.LENGTH_LONG).show()
    }
  }

  fun generateInvoicePdf(
    context: Context,
    order: CustomerOrder,
    settings: AppSettings = AppSettings()
  ): File {
    val pdfDocument = PdfDocument()
    val pageWidth = 595
    val pageHeight = 842
    val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
    val page = pdfDocument.startPage(pageInfo)
    renderInvoiceToCanvas(page.canvas, order, settings, pageWidth, pageHeight)
    pdfDocument.finishPage(page)

    // Save to Cache Directory under invoices/
    val invoiceDir = File(context.cacheDir, "invoices")
    if (!invoiceDir.exists()) {
      invoiceDir.mkdirs()
    }
    val outputFile = File(invoiceDir, "Invoice_${order.orderNumber}.pdf")
    FileOutputStream(outputFile).use { out ->
      pdfDocument.writeTo(out)
    }
    pdfDocument.close()

    return outputFile
  }

  internal fun renderInvoiceToCanvas(
    canvas: Canvas,
    order: CustomerOrder,
    settings: AppSettings = AppSettings(),
    pageWidth: Int = 595,
    pageHeight: Int = 842
  ) {
    val paint = Paint()
    val goldColor = Color.rgb(212, 175, 55)
    val darkBlack = Color.rgb(20, 20, 20)
    val lightGray = Color.rgb(245, 245, 245)
    val borderGray = Color.rgb(220, 220, 220)
    val textMuted = Color.rgb(100, 100, 100)

    // 1. Top Luxury Banner
    paint.color = darkBlack
    paint.style = Paint.Style.FILL
    canvas.drawRect(0f, 0f, pageWidth.toFloat(), 95f, paint)

    // Gold accent line
    paint.color = goldColor
    paint.strokeWidth = 3f
    canvas.drawLine(0f, 95f, pageWidth.toFloat(), 95f, paint)

    // Header Brand Text
    paint.color = goldColor
    paint.textSize = 22f
    paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    canvas.drawText("ARSHAD COLLECTION", 36f, 45f, paint)

    paint.color = Color.WHITE
    paint.textSize = 10f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    canvas.drawText(settings.tagline.ifBlank { "Style • Quality • Trust" }, 36f, 62f, paint)
    canvas.drawText("Store: https://arshadcollection.store • Email: info@arshadcollection.store • Helpline: ${settings.whatsappNumber}", 36f, 78f, paint)

    // Invoice Label on the right
    paint.color = goldColor
    paint.textSize = 16f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    canvas.drawText("TAX INVOICE", 440f, 38f, paint)

    paint.color = Color.WHITE
    paint.textSize = 10f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    canvas.drawText("Order ID: ${order.orderNumber}", 400f, 56f, paint)

    paint.color = Color.LTGRAY
    paint.textSize = 9.5f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH).format(Date(order.createdAt))
    canvas.drawText("Date: $dateStr", 400f, 74f, paint)

    // 2. Order & Customer Info Grid
    var y = 115f

    // Left Box: Customer Details
    paint.color = lightGray
    paint.style = Paint.Style.FILL
    canvas.drawRect(36f, y, 280f, y + 108f, paint)
    paint.color = borderGray
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1f
    canvas.drawRect(36f, y, 280f, y + 108f, paint)

    paint.style = Paint.Style.FILL
    paint.color = darkBlack
    paint.textSize = 11f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    canvas.drawText("BILL TO & DELIVER TO:", 48f, y + 20f, paint)

    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    paint.textSize = 10f
    canvas.drawText("Customer: ${order.customerName}", 48f, y + 38f, paint)
    canvas.drawText("Phone: ${order.phone}", 48f, y + 54f, paint)
    val addr = if (order.shippingAddress.length > 34) order.shippingAddress.take(34) + "..." else order.shippingAddress
    canvas.drawText("Address: $addr", 48f, y + 70f, paint)
    canvas.drawText("City / Area: ${order.city}${if (order.area.isNotBlank()) ", ${order.area}" else ""}", 48f, y + 86f, paint)

    // Right Box: Order & Courier Info
    paint.color = lightGray
    paint.style = Paint.Style.FILL
    canvas.drawRect(300f, y, 559f, y + 108f, paint)
    paint.color = borderGray
    paint.style = Paint.Style.STROKE
    canvas.drawRect(300f, y, 559f, y + 108f, paint)

    paint.style = Paint.Style.FILL
    paint.color = darkBlack
    paint.textSize = 11f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    canvas.drawText("ORDER & COURIER SUMMARY:", 312f, y + 20f, paint)

    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    paint.textSize = 10f
    canvas.drawText("Order ID: ${order.orderNumber}", 312f, y + 38f, paint)

    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    canvas.drawText("Invoice #: INV-${order.orderNumber}", 312f, y + 53f, paint)
    canvas.drawText("Payment: ${order.paymentMethod} (${order.paymentStatus})", 312f, y + 68f, paint)
    val courierName = order.courier.trim().ifBlank { "Pending Assignment" }
    canvas.drawText("Courier: $courierName", 312f, y + 83f, paint)
    val trackingIdDisplay = order.trackingNumber.trim().ifBlank { "Pending" }
    canvas.drawText("Tracking ID: $trackingIdDisplay", 312f, y + 98f, paint)

    // Courier Tracking Website URL strip (when provided)
    val normalizedTrackUrl = CourierTrackingUtils.normalizeTrackingUrl(order.trackingUrl)
    if (normalizedTrackUrl.isNotBlank()) {
      y += 116f
      paint.color = lightGray
      paint.style = Paint.Style.FILL
      canvas.drawRect(36f, y, 559f, y + 26f, paint)
      paint.color = goldColor
      paint.style = Paint.Style.STROKE
      canvas.drawRect(36f, y, 559f, y + 26f, paint)

      paint.style = Paint.Style.FILL
      paint.color = darkBlack
      paint.textSize = 9.5f
      paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      canvas.drawText("Tracking Website: $normalizedTrackUrl", 48f, y + 17f, paint)
      y += 38f
    } else {
      y += 124f
    }

    // 3. Itemized Products Table

    // Table Header
    paint.color = darkBlack
    paint.style = Paint.Style.FILL
    canvas.drawRect(36f, y, 559f, y + 24f, paint)

    paint.color = goldColor
    paint.textSize = 10f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    canvas.drawText("ITEM DESCRIPTION", 44f, y + 16f, paint)
    canvas.drawText("VARIANT", 270f, y + 16f, paint)
    canvas.drawText("QTY", 360f, y + 16f, paint)
    canvas.drawText("PRICE", 420f, y + 16f, paint)
    canvas.drawText("TOTAL", 495f, y + 16f, paint)

    y += 24f

    // Rows
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    paint.textSize = 9.5f

    order.items.forEachIndexed { index, item ->
      if (index % 2 == 1) {
        paint.color = lightGray
        paint.style = Paint.Style.FILL
        canvas.drawRect(36f, y, 559f, y + 22f, paint)
      }

      paint.color = darkBlack
      paint.style = Paint.Style.FILL
      val name = if (item.productName.length > 32) item.productName.take(30) + "..." else item.productName
      canvas.drawText(name, 44f, y + 15f, paint)

      val variant = listOf(item.size, item.color).filter { it.isNotBlank() }.joinToString(" / ")
      canvas.drawText(variant.ifBlank { "Standard" }, 270f, y + 15f, paint)

      canvas.drawText("${item.quantity}", 365f, y + 15f, paint)
      canvas.drawText(CurrencyFormatter.format(item.unitPrice), 420f, y + 15f, paint)
      canvas.drawText(CurrencyFormatter.format(item.totalPrice), 495f, y + 15f, paint)

      // Light underline
      paint.color = borderGray
      paint.style = Paint.Style.STROKE
      canvas.drawLine(36f, y + 22f, 559f, y + 22f, paint)

      y += 22f
    }

    // 4. Financial Calculation Block
    y += 18f
    val calcX = 350f

    paint.style = Paint.Style.FILL
    paint.color = darkBlack
    paint.textSize = 10f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)

    canvas.drawText("Subtotal:", calcX, y, paint)
    canvas.drawText(CurrencyFormatter.format(order.subtotal), 495f, y, paint)
    y += 18f

    if (order.discount > 0) {
      canvas.drawText("Coupon Discount:", calcX, y, paint)
      canvas.drawText("- ${CurrencyFormatter.format(order.discount)}", 495f, y, paint)
      y += 18f
    }

    canvas.drawText("Delivery Fee:", calcX, y, paint)
    val feeText = if (order.deliveryFee == 0.0) "FREE" else CurrencyFormatter.format(order.deliveryFee)
    canvas.drawText(feeText, 495f, y, paint)
    y += 22f

    // Total Grand Box
    paint.color = darkBlack
    paint.style = Paint.Style.FILL
    canvas.drawRect(calcX - 10f, y - 14f, 559f, y + 18f, paint)

    paint.color = goldColor
    paint.textSize = 12f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    canvas.drawText("Total Payable (COD):", calcX, y + 6f, paint)
    canvas.drawText(CurrencyFormatter.format(order.total), 475f, y + 6f, paint)

    // 5. Footer and Return Policy
    val footerY = pageHeight - 65f
    paint.color = borderGray
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1f
    canvas.drawLine(36f, footerY, 559f, footerY, paint)

    paint.color = textMuted
    paint.style = Paint.Style.FILL
    paint.textSize = 8.5f
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    canvas.drawText("• Thank you for shopping with Arshad Collection. Quality, craftsmanship, and customer trust are our top priorities.", 36f, footerY + 16f, paint)
    canvas.drawText("• 7-Day Exchange & Return Policy: WhatsApp our team at ${settings.whatsappNumber} • Online: https://arshadcollection.store", 36f, footerY + 30f, paint)
    canvas.drawText("• Order ID: ${order.orderNumber} • Cash on Delivery payable upon parcel inspection.", 36f, footerY + 44f, paint)
  }

  fun openPdf(context: Context, order: CustomerOrder, settings: AppSettings = AppSettings()) {
    try {
      val file = generateInvoicePdf(context, order, settings)
      val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.provider",
        file
      )
      val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(Intent.createChooser(intent, "View Invoice PDF"))
    } catch (e: Exception) {
      sharePdf(context, generateInvoicePdf(context, order, settings), order.orderNumber)
    }
  }

  fun printPdf(context: Context, order: CustomerOrder, settings: AppSettings = AppSettings()) {
    try {
      val file = generateInvoicePdf(context, order, settings)
      val printManager = context.getSystemService(Context.PRINT_SERVICE) as? android.print.PrintManager
      if (printManager != null) {
        val printAdapter = object : android.print.PrintDocumentAdapter() {
          override fun onLayout(
            oldAttributes: android.print.PrintAttributes?,
            newAttributes: android.print.PrintAttributes?,
            cancellationSignal: android.os.CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: android.os.Bundle?
          ) {
            if (cancellationSignal?.isCanceled == true) {
              callback?.onLayoutCancelled()
              return
            }
            val pdi = android.print.PrintDocumentInfo.Builder("Invoice-${order.orderNumber}.pdf")
              .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
              .setPageCount(1)
              .build()
            callback?.onLayoutFinished(pdi, true)
          }

          override fun onWrite(
            pages: Array<out android.print.PageRange>?,
            destination: android.os.ParcelFileDescriptor?,
            cancellationSignal: android.os.CancellationSignal?,
            callback: WriteResultCallback?
          ) {
            try {
              java.io.FileInputStream(file).use { input ->
                java.io.FileOutputStream(destination?.fileDescriptor).use { output ->
                  input.copyTo(output)
                }
              }
              callback?.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
            } catch (e: Exception) {
              callback?.onWriteFailed(e.message)
            }
          }
        }
        printManager.print("Invoice_${order.orderNumber}", printAdapter, null)
      } else {
        openPdf(context, order, settings)
      }
    } catch (e: Exception) {
      Toast.makeText(context, "Could not open print dialog: ${e.message}", Toast.LENGTH_SHORT).show()
    }
  }

  fun buildWhatsAppInvoiceMessage(order: CustomerOrder): String {
    val itemsSummary = order.items.joinToString("\n") { "• ${it.productName} (x${it.quantity}) - ${CurrencyFormatter.format(it.totalPrice)}" }
    val normalizedTrackUrl = CourierTrackingUtils.normalizeTrackingUrl(order.trackingUrl)
    val courierSection = buildString {
      if (order.courier.isNotBlank() || order.trackingNumber.isNotBlank() || normalizedTrackUrl.isNotBlank()) {
        appendLine()
        appendLine("🚚 *Courier & Shipment Details:*")
        if (order.courier.isNotBlank()) appendLine("*Courier Name:* ${order.courier}")
        if (order.trackingNumber.isNotBlank()) appendLine("*Tracking ID:* ${order.trackingNumber}")
        if (normalizedTrackUrl.isNotBlank()) appendLine("*Track Your Parcel:* $normalizedTrackUrl")
      }
    }

    return """
      ✨ *ARSHAD COLLECTION - TAX INVOICE* ✨
      ━━━━━━━━━━━━━━━━━━━━━
      *Order ID:* ${order.orderNumber}
      *Invoice #:* INV-${order.orderNumber}
      *Order Status:* ${order.orderStatus.displayName}
      *Date:* ${SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(order.createdAt))}

      *Customer:* ${order.customerName}
      *Phone:* ${order.phone}
      *Address:* ${order.shippingAddress}, ${order.city}

      *Items Ordered:*
      $itemsSummary

      *Subtotal:* ${CurrencyFormatter.format(order.subtotal)}
      *Delivery Charges:* ${if (order.deliveryFee == 0.0) "FREE" else CurrencyFormatter.format(order.deliveryFee)}
      ${if (order.discount > 0) "*Discount:* -${CurrencyFormatter.format(order.discount)}\n" else ""}*Total Payable (COD):* ${CurrencyFormatter.format(order.total)}
      $courierSection
      *Official Store:* https://arshadcollection.store
      *WhatsApp Support:* 0341-3399629
      *Email Support:* info@arshadcollection.store
      ━━━━━━━━━━━━━━━━━━━━━
      Thank you for shopping with Arshad Collection!
    """.trimIndent()
  }

  fun shareInvoiceWhatsApp(context: Context, order: CustomerOrder) {
    WhatsAppHelper.openWhatsApp(context, buildWhatsAppInvoiceMessage(order), order.phone)
  }

  fun sharePdf(context: Context, file: File, orderNumber: String) {
    val uri = FileProvider.getUriForFile(
      context,
      "${context.packageName}.provider",
      file
    )

    val intent = Intent(Intent.ACTION_SEND).apply {
      type = "application/pdf"
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, "Invoice $orderNumber - Arshad Collection")
      putExtra(Intent.EXTRA_TEXT, "Official invoice for order $orderNumber from Arshad Collection (https://arshadcollection.store).")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    val chooser = Intent.createChooser(intent, "Share Invoice PDF")
    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
  }
}
