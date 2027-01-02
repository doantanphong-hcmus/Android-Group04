package com.tangkinhcac.app.feature.payment

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.repository.PaymentResult
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun Context.paymentColumn() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun Context.paymentText(
    value: String,
    heading: Boolean = false,
) = TextView(this).apply {
    text = value
    textSize = if (heading) 21f else 16f
    setTextColor(ContextCompat.getColor(context, R.color.profile_text))
    typeface = Typeface.create(if (heading) "serif" else "sans-serif", if (heading) Typeface.BOLD else Typeface.NORMAL)
    setPadding(0, paymentDp(8), 0, paymentDp(8))
    setTextIsSelectable(true)
}

internal fun LinearLayout.paymentButton(
    label: String,
    action: () -> Unit,
): Button =
    Button(context).apply {
        text = label
        isAllCaps = false
        minHeight = context.paymentDp(48)
        setTextColor(ContextCompat.getColor(context, R.color.profile_surface))
        backgroundTintList =
            android.content.res.ColorStateList
                .valueOf(ContextCompat.getColor(context, R.color.profile_accent))
        setOnClickListener { action() }
        this@paymentButton.addView(this, LinearLayout.LayoutParams(-1, -2))
    }

internal fun LinearLayout.paymentCard(): LinearLayout =
    context.paymentColumn().apply {
        setPadding(context.paymentDp(16), context.paymentDp(12), context.paymentDp(16), context.paymentDp(12))
        background =
            GradientDrawable().apply {
                setColor(ContextCompat.getColor(context, R.color.profile_surface))
                cornerRadius = context.paymentDp(14).toFloat()
                setStroke(context.paymentDp(1), ContextCompat.getColor(context, R.color.profile_border))
            }
        this@paymentCard.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.paymentDp(12) })
    }

internal fun LinearLayout.paymentLine(
    label: String,
    value: String,
    emphasized: Boolean = false,
) {
    val row = LinearLayout(context).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
    row.addView(
        context.paymentText(label).apply {
            textSize = 14f
            setTextColor(ContextCompat.getColor(context, R.color.profile_muted))
        },
        LinearLayout.LayoutParams(0, -2, 1f),
    )
    row.addView(
        context.paymentText(value, emphasized).apply {
            textSize = if (emphasized) 23f else 15f
            if (emphasized) setTextColor(ContextCompat.getColor(context, R.color.profile_accent))
        },
    )
    addView(row)
}

internal fun LinearLayout.paymentCopy(
    label: String,
    value: String,
) {
    addView(context.paymentText(context.getString(R.string.payment_field, label, value)))
    paymentButton(context.getString(R.string.payment_copy, label)) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    }
}

internal fun Context.paymentDp(value: Int) = (value * resources.displayMetrics.density).toInt()

internal fun vnd(amount: Long): String =
    NumberFormat
        .getCurrencyInstance(Locale.forLanguageTag("vi-VN"))
        .apply {
            maximumFractionDigits = 0
        }.format(amount)

internal fun paymentDate(value: String?): String =
    value
        ?.let {
            runCatching {
                DateTimeFormatter
                    .ofPattern(
                        "dd/MM/yyyy HH:mm",
                        Locale.getDefault(),
                    ).withZone(ZoneId.systemDefault())
                    .format(Instant.parse(it))
            }.getOrDefault(it)
        }.orEmpty()

internal fun Context.paymentError(error: PaymentResult.Failure): String {
    val message =
        getString(
            when (error.code) {
                "UNAUTHENTICATED" -> R.string.payment_error_auth
                "INSUFFICIENT_BALANCE" -> R.string.wallet_insufficient
                "PURCHASE_REQUEST_REUSED" -> R.string.wallet_request_reused
                "NETWORK" -> R.string.payment_error_network
                "CHECKOUT_DISABLED" -> R.string.payment_error_disabled
                "BOOK_ALREADY_OWNED" -> R.string.payment_error_owned
                "BOOK_NOT_PURCHASABLE" -> R.string.payment_error_not_for_sale
                "PROMO_CODE_INVALID" -> R.string.payment_error_promo_invalid
                "PROMO_CODE_EXPIRED" -> R.string.payment_error_promo_expired
                "PROMO_CODE_NOT_APPLICABLE" -> R.string.payment_error_promo_not_applicable
                "PROMO_CODE_ALREADY_USED" -> R.string.payment_error_promo_already_used
                "PROMO_CODE_NOT_ELIGIBLE" -> R.string.payment_error_promo_not_eligible
                "PROMO_CODE_USED_UP" -> R.string.payment_error_promo_used_up
                "ORDER_NOT_CANCELLABLE" -> R.string.payment_error_cancel
                "TOO_MANY_PENDING_ORDERS" -> R.string.payment_error_pending_limit
                "TOO_MANY_REQUESTS" -> R.string.payment_error_rate
                "BOOK_NOT_FOUND", "VIP_PACKAGE_NOT_FOUND", "NOT_FOUND" -> R.string.payment_error_missing
                "VALIDATION_ERROR" -> R.string.payment_error_validation
                else -> R.string.payment_error_server
            },
        )
    return if (error.requestId ==
        null
    ) {
        message
    } else {
        "$message\n${getString(R.string.payment_request_id, error.requestId)}"
    }
}

internal fun paymentQr(
    payload: String,
    size: Int,
): Bitmap {
    val matrix =
        QRCodeWriter().encode(
            payload,
            BarcodeFormat.QR_CODE,
            size,
            size,
            mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 4),
        )
    val pixels = IntArray(size * size) { index -> if (matrix[index % size, index / size]) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}
