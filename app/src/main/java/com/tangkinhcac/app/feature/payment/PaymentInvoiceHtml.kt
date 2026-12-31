package com.tangkinhcac.app.feature.payment

import com.tangkinhcac.app.data.model.PaymentOrder

internal object PaymentInvoiceHtml {
    fun render(
        order: PaymentOrder,
        labels: Map<String, String>,
    ): String {
        require(order.status == "paid" && order.fulfilment != null)

        fun label(key: String) = escape(labels.getValue(key))
        val title = escape(if (order.product.isTopUp) labels.getValue("top_up") else order.product.title)
        val listPrice = escape(vnd(order.listPriceVnd))
        val discount = escape(vnd(order.discountVnd))
        val total = escape(vnd(order.amountVnd))
        val reference = escape(order.reference)
        val created = escape(paymentDate(order.createdAt))
        val refund =
            when (order.refundStatus) {
                "pending" -> labels.getValue("refund_pending")
                "completed" -> labels.getValue("refund_completed")
                else -> ""
            }
        val paidAt =
            order.paidAt
                ?.let { date ->
                    val text = escape(paymentDate(date))
                    "<p>${label("paid_at")}: $text</p>"
                }.orEmpty()
        val bookMark =
            "M3,5.5C5.8,4.4 8.8,4.7 12,6.5V20C8.8,18.2 5.8,17.9 3,19V5.5Z" +
                "M21,5.5C18.2,4.4 15.2,4.7 12,6.5V20C15.2,18.2 18.2,17.9 21,19V5.5Z"
        return """
            <!doctype html><html><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <meta http-equiv="Content-Security-Policy"
            content="default-src 'none'; style-src 'unsafe-inline'; img-src data:">
            <style>
            *{box-sizing:border-box}body{margin:0;background:#f8f4ec;color:#352b25;
            font:15px Georgia,serif}main{position:relative;max-width:800px;margin:16px auto;
            padding:28px 22px;background:#fffcf7;border:1px solid #e8dac9;overflow:hidden}
            header{display:flex;align-items:center;gap:12px;border-bottom:2px solid #963126;
            padding-bottom:16px}svg{width:44px;height:44px;flex-shrink:0}
            .brand{font-weight:bold;letter-spacing:2px;color:#963126}
            .subtitle{font-size:11px;margin-top:6px}h1{text-align:center;font-size:23px;margin:28px 0 12px}
            p{font-size:12px;line-height:1.6;overflow-wrap:anywhere}
            .watermark{position:absolute;top:43%;left:0;width:100%;text-align:center;
            transform:rotate(-28deg);opacity:.045;font-size:52px;font-weight:bold;
            pointer-events:none;white-space:nowrap}.content{position:relative}
            table{width:100%;border-collapse:collapse;table-layout:fixed;margin:24px 0}
            th,td{border:1px solid #b8a38b;padding:10px 6px;font-size:12px;overflow-wrap:anywhere}
            th{background:#efe7dc;font-weight:normal}
            td:nth-child(n+2){text-align:right;font-variant-numeric:tabular-nums}
            .totals{margin-left:auto;width:100%;max-width:340px}
            .line{display:flex;justify-content:space-between;gap:16px;font-size:14px;padding:8px 0}
            .total{border-top:1px solid #963126;color:#963126;font-size:18px;font-weight:bold}
            .stamp{display:inline-block;margin-top:20px;border:2px solid #35634d;color:#35634d;
            padding:9px 14px;transform:rotate(-5deg);font-size:13px}
            .notice{margin-top:32px;padding-top:14px;border-top:1px dashed #b8a38b;color:#806e61;font-size:11px}
            @media print{body{background:white}
            main{margin:0;border:0;max-width:none;padding:12px;background:white}}
            </style></head><body><main>
            <div class="watermark" aria-hidden="true">${label("brand")}</div><div class="content">
            <header><svg viewBox="0 0 24 24" aria-hidden="true">
            <path fill="none" stroke="#963126" stroke-width="1.5" stroke-linejoin="round" d="$bookMark"/>
            </svg><div><div class="brand">${label("brand")}</div>
            <div class="subtitle">${label("method")}</div></div></header>
            <h1>${label("title")}</h1>
            <p>${label("reference")}: <strong>$reference</strong></p>
            <p>${label("created")}: $created</p>$paidAt
            <table><colgroup><col style="width:38%"><col style="width:8%">
            <col style="width:27%"><col style="width:27%"></colgroup>
            <thead><tr><th>${label("item")}</th><th>${label("quantity")}</th>
            <th>${label("unit_price")}</th><th>${label("line_total")}</th></tr></thead>
            <tbody><tr><td>$title</td><td>1</td><td>$listPrice</td><td>$listPrice</td></tr></tbody></table>
            <div class="totals"><div class="line"><span>${label("discount")}</span><span>$discount</span></div>
            <div class="line total"><span>${label("total")}</span><span>$total</span></div></div>
            <div class="stamp">${label("paid")}</div>
            <p>${escape(refund)}</p><p>${escape(order.supportContact.orEmpty())}</p>
            <p class="notice">${label("notice")}</p></div></main></body></html>
            """.trimIndent()
    }

    private fun escape(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
