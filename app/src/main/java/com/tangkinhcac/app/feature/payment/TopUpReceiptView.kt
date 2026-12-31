package com.tangkinhcac.app.feature.payment

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.tangkinhcac.app.R
import com.tangkinhcac.app.data.model.PaymentOrder

internal fun LinearLayout.topUpReceipt(
    order: PaymentOrder,
    status: String,
    showInstructions: Boolean,
): View {
    val receipt = LayoutInflater.from(context).inflate(R.layout.view_top_up_receipt, this, false)
    receipt.findViewById<TextView>(R.id.top_up_status).apply {
        text = status
        val color =
            ContextCompat.getColor(
                context,
                when (order.status) {
                    "paid" -> R.color.payment_status_success
                    "pending", "under_review" -> R.color.payment_status_pending
                    else -> R.color.profile_muted
                },
            )
        setTextColor(color)
        setPadding(context.paymentDp(5), context.paymentDp(6), context.paymentDp(5), context.paymentDp(6))
        background =
            GradientDrawable().apply {
                cornerRadius = context.paymentDp(6).toFloat()
                setColor((color and 0x00FFFFFF) or 0x10000000)
                setStroke(context.paymentDp(1), color)
            }
    }
    receipt.findViewById<TextView>(R.id.top_up_amount).text = vnd(order.amountVnd)
    receipt.findViewById<TextView>(R.id.top_up_reference).text = order.reference
    receipt.findViewById<View>(R.id.top_up_instructions).isVisible = showInstructions
    receipt.findViewById<View>(R.id.top_up_window_closed).isVisible =
        !showInstructions &&
        order.status in setOf("pending", "expired")
    if (showInstructions) {
        order.instructions?.let { instructions ->
            val isBidv = isBidvBank(instructions.bankName)
            receipt.findViewById<View>(R.id.top_up_bank_badge).isVisible = isBidv
            receipt.findViewById<TextView>(R.id.top_up_bank_fallback).apply {
                isVisible = !isBidv
                text = instructions.bankName
            }
            receipt.findViewById<View>(R.id.top_up_bank_badge).contentDescription = instructions.bankName
            receipt.findViewById<View>(R.id.top_up_bank_badge).importantForAccessibility =
                View.IMPORTANT_FOR_ACCESSIBILITY_YES
            receipt.bindTransferField(
                R.id.top_up_account_name,
                R.id.top_up_copy_account_name,
                R.string.payment_account_name,
                instructions.accountName,
            )
            receipt.bindTransferField(
                R.id.top_up_account_number,
                R.id.top_up_copy_account_number,
                R.string.payment_account_number,
                instructions.accountNumber,
            )
            receipt.bindTransferField(
                R.id.top_up_transfer_content,
                R.id.top_up_copy_transfer_content,
                R.string.payment_transfer_content,
                instructions.transferContent,
            )
        }
    }
    addView(receipt)
    return receipt
}

internal fun isBidvBank(name: String): Boolean = Regex("\\bBIDV\\b", RegexOption.IGNORE_CASE).containsMatchIn(name)

private fun View.bindTransferField(
    valueId: Int,
    buttonId: Int,
    labelId: Int,
    value: String,
) {
    findViewById<TextView>(valueId).text = value
    val label = context.getString(labelId)
    findViewById<ImageButton>(buttonId).apply {
        contentDescription = context.getString(R.string.payment_copy, label)
        setOnClickListener {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        }
    }
}
