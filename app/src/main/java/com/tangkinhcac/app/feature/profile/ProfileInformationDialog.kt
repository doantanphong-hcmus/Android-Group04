package com.tangkinhcac.app.feature.profile

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.tangkinhcac.app.R

class ProfileInformationDialog : BottomSheetDialogFragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val context = requireContext()
        val root =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(12), dp(20), dp(16))
                setBackgroundResource(R.drawable.bg_payment_parchment)
            }
        val close =
            MaterialButton(context, null, 0).apply {
                setText(R.string.social_close)
                setTextColor(ContextCompat.getColor(context, R.color.profile_accent))
                backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                minHeight = dp(48)
                setOnClickListener { dismiss() }
            }
        root.addView(close, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END })
        val body =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, dp(24))
            }
        body.addView(
            ImageView(context).apply {
                setImageResource(R.drawable.ic_brand_book)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(72), dp(72)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        body.addView(text(R.string.app_name, 24, true).apply { gravity = Gravity.CENTER })
        body.addView(text(R.string.profile_information_subtitle, 12).apply { gravity = Gravity.CENTER })
        val page = requireArguments().getString("page")
        val title =
            when (page) {
                "support" -> R.string.profile_support_title
                "terms" -> R.string.profile_terms_title
                else -> R.string.profile_guide_title
            }
        body.addView(text(title, 25, true))
        body.addView(
            View(context).apply { setBackgroundResource(R.color.payment_gold) },
            LinearLayout.LayoutParams(-1, dp(1)).apply {
                topMargin = dp(12)
                bottomMargin = dp(8)
            },
        )
        when (page) {
            "support" -> {
                body.addView(text(R.string.profile_support_intro, 15))
                contact(body, R.string.profile_support_email, R.string.profile_email_address) {
                    openContact(
                        Intent(Intent.ACTION_SENDTO, "mailto:${getString(R.string.profile_email_address)}".toUri()),
                    )
                }
                contact(body, R.string.profile_support_zalo, R.string.profile_zalo_number) {
                    openContact(Intent(Intent.ACTION_VIEW, "https://zalo.me/84374560408".toUri()))
                }
                section(body, R.string.profile_support_request_title, R.string.profile_support_request_body)
                section(body, R.string.profile_support_safety_title, R.string.profile_support_safety_body)
            }
            "terms" -> {
                body.addView(text(R.string.profile_terms_intro, 15))
                section(body, R.string.profile_terms_account_title, R.string.profile_terms_account_body)
                section(body, R.string.profile_terms_content_title, R.string.profile_terms_content_body)
                section(body, R.string.profile_terms_payment_title, R.string.profile_terms_payment_body)
                section(body, R.string.profile_terms_data_title, R.string.profile_terms_data_body)
                section(body, R.string.profile_terms_ai_title, R.string.profile_terms_ai_body)
                section(body, R.string.profile_terms_contact_title, R.string.profile_terms_contact_body)
            }
            else -> {
                section(body, R.string.profile_guide_discover_title, R.string.profile_guide_discover_body)
                section(body, R.string.profile_guide_library_title, R.string.profile_guide_library_body)
                section(body, R.string.profile_guide_read_title, R.string.profile_guide_read_body)
                section(body, R.string.profile_guide_listen_title, R.string.profile_guide_listen_body)
                section(body, R.string.profile_guide_isbn_title, R.string.profile_guide_isbn_body)
                section(body, R.string.profile_guide_wallet_title, R.string.profile_guide_wallet_body)
                section(body, R.string.profile_guide_community_title, R.string.profile_guide_community_body)
            }
        }
        root.addView(ScrollView(context).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        return root
    }

    override fun onStart() {
        super.onStart()
        val sheet = dialog as? BottomSheetDialog ?: return
        view?.apply { layoutParams = layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT } }
        (view?.parent as? View)?.apply {
            layoutParams = layoutParams.apply { height = (resources.displayMetrics.heightPixels * 0.88f).toInt() }
        }
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun section(
        body: LinearLayout,
        title: Int,
        detail: Int,
    ) {
        body.addView(text(title, 18, true))
        body.addView(text(detail, 15))
    }

    private fun contact(
        body: LinearLayout,
        title: Int,
        value: Int,
        action: () -> Unit,
    ) {
        body.addView(text(title, 18, true))
        body.addView(text(value, 15).apply { setTextIsSelectable(true) })
        val actions = layoutInflater.inflate(R.layout.view_payment_quote_actions, body, false)
        actions.findViewById<MaterialButton>(R.id.payment_quote_confirm).apply {
            setText(R.string.profile_contact_open)
            setOnClickListener { action() }
        }
        actions.findViewById<MaterialButton>(R.id.payment_quote_cancel).apply {
            setText(R.string.profile_contact_copy)
            setOnClickListener {
                val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(getString(title), getString(value)))
                Toast.makeText(context, R.string.profile_contact_copied, Toast.LENGTH_SHORT).show()
            }
        }
        body.addView(actions)
    }

    private fun openContact(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.profile_contact_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    private fun text(
        resource: Int,
        size: Int,
        heading: Boolean = false,
    ) = TextView(requireContext()).apply {
        setText(resource)
        textSize = size.toFloat()
        setTextColor(ContextCompat.getColor(context, if (heading) R.color.profile_accent else R.color.profile_text))
        if (heading) typeface = Typeface.create("serif", Typeface.BOLD)
        setLineSpacing(dp(3).toFloat(), 1.1f)
        setPadding(0, dp(if (heading) 20 else 8), 0, 0)
        ViewCompat.setAccessibilityHeading(this, heading)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        fun newInstance(page: String) =
            ProfileInformationDialog().apply {
                arguments = Bundle().apply { putString("page", page) }
            }
    }
}
