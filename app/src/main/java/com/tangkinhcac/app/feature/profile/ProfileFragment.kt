package com.tangkinhcac.app.feature.profile

import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.UserAccount
import com.tangkinhcac.app.data.repository.ProfileImageKind
import com.tangkinhcac.app.data.repository.ProfileImageRepository
import com.tangkinhcac.app.feature.community.communityImage
import com.tangkinhcac.app.feature.community.openCommunityAuthor
import com.tangkinhcac.app.feature.community.openCommunityCollection
import com.tangkinhcac.app.feature.home.HomeFragment
import com.tangkinhcac.app.feature.payment.PaymentFragment
import com.tangkinhcac.app.feature.payment.PaymentViewModel
import com.tangkinhcac.app.feature.payment.openPayment
import com.tangkinhcac.app.feature.payment.paymentError
import com.tangkinhcac.app.feature.payment.vnd
import com.tangkinhcac.app.ui.decodeSampledImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Account profile with links to server-backed purchases and membership. */
class ProfileFragment : Fragment() {
    private lateinit var root: LinearLayout
    private val history = mutableListOf<String>()
    private var screen = "profile"
    private val viewModel: ProfileViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = requireActivity().application as TangKinhCacApplication
                ProfileViewModel(app.authRepository, app.profileImageRepository, app.communityRepository)
            }
        }
    }
    private val user: UserAccount? get() = viewModel.state.value.user
    private val walletViewModel: PaymentViewModel by viewModels {
        viewModelFactory {
            initializer {
                PaymentViewModel(
                    (requireActivity().application as TangKinhCacApplication).paymentRepository,
                    createSavedStateHandle(),
                )
            }
        }
    }
    private val userError: Boolean get() = viewModel.state.value.hasUserError
    private val imageJobs = mutableListOf<Job>()
    private var handledUploadVersion = 0
    private val language: String
        get() = AppCompatDelegate.getApplicationLocales()[0]?.language ?: "vi"
    private var selectedLanguage = language
    private val selectedPhoto: android.net.Uri? get() =
        viewModel.state.value.selectedUri
            ?.toUri()
    private val editingCover: Boolean get() = viewModel.state.value.kind == ProfileImageKind.COVER
    private val photoPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                viewModel.select(uri.toString())
            }
        }

    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        root =
            LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(color(R.color.profile_background))
            }
        return root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        screen = savedInstanceState?.getString("profile_screen") ?: screen
        if (screen in
            setOf(
                "public",
                "progress",
                "shelf",
                "notes",
                "activity",
                "filter",
                "posts",
                "wallet",
                "topup",
                "pending",
                "success",
                "failed",
                "vip",
                "renew",
                "vip_history",
                "unlock",
                "insufficient",
            )
        ) {
            screen =
                "profile"
        }
        selectedLanguage = savedInstanceState?.getString("profile_selected_language") ?: language
        val restoredKind =
            when (screen) {
                "cover" -> ProfileImageKind.COVER
                "avatar" -> ProfileImageKind.AVATAR
                else -> null
            }
        if (restoredKind != null && viewModel.state.value.kind != restoredKind) viewModel.choose(restoredKind)
        handledUploadVersion = savedInstanceState?.getInt("profile_upload_version") ?: 0
        walletViewModel.start("wallet", null, null)
        parentFragmentManager.setFragmentResultListener(PaymentFragment.WALLET_CHANGED, viewLifecycleOwner) { _, _ ->
            walletViewModel.refresh()
        }
        render()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    if (state.uploadVersion > handledUploadVersion) {
                        handledUploadVersion = state.uploadVersion
                        if (screen == "avatar" || screen == "cover") {
                            back()
                            return@collect
                        }
                    }
                    render()
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                walletViewModel.state.collect { if (screen == "profile") render() }
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (screen == "profile") {
                        isEnabled = false
                        requireActivity().onBackPressedDispatcher.onBackPressed()
                    } else {
                        back()
                    }
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        loadUser()
        walletViewModel.refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("profile_screen", screen)
        outState.putString("profile_selected_language", selectedLanguage)
        outState.putInt("profile_upload_version", handledUploadVersion)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        imageJobs.forEach { it.cancel() }
        imageJobs.clear()
        (parentFragment as? HomeFragment)?.setProfileNavigationVisible(true)
        super.onDestroyView()
    }

    private fun loadUser() {
        viewModel.load()
    }

    private fun open(next: String) {
        when (next) {
            "wallet" -> {
                openPayment("orders")
                return
            }
            "vip" -> {
                openPayment("vip")
                return
            }
            "public" -> {
                user?.let { openCommunityAuthor(it.id) }
                return
            }
            "posts" -> {
                openCommunityCollection("OWN")
                return
            }
            "activity" -> {
                openCommunityCollection("SAVED")
                return
            }
            "following" -> {
                openCommunityCollection("FOLLOWING")
                return
            }
        }
        history.add(screen)
        screen = next
        render()
    }

    private fun back() {
        screen = history.removeLastOrNull() ?: "profile"
        render()
    }

    // A callback prevents Fragment lint from recursively expanding the render/navigation call graph.
    private val render: () -> Unit = fun() {
        if (!::root.isInitialized) return
        imageJobs.forEach { it.cancel() }
        imageJobs.clear()
        root.removeAllViews()
        (parentFragment as? HomeFragment)?.setProfileNavigationVisible(screen == "profile")
        header()
        val scroll = ScrollView(requireContext()).apply { isFillViewport = true }
        val body =
            LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(20), dp(20), dp(28))
            }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        when (screen) {
            "profile" -> profile(body)
            "edit" -> edit(body)
            "cover", "avatar" -> photo(body)
            "settings" -> settings(body)
            "language" -> language(body)
            "privacy" -> privacy(body)
            "notifications" -> notifications(body)
        }
    }

    private fun header() {
        val line =
            LinearLayout(requireContext()).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), 0, dp(20), 0)
            }
        if (screen != "profile") {
            line.addView(
                icon(R.drawable.ic_profile_back, 24).apply {
                    contentDescription = getString(R.string.profile_quay_lai)
                    setOnClickListener { back() }
                },
                LinearLayout.LayoutParams(dp(40), dp(56)),
            )
        }
        val title =
            when (screen) {
                "profile" -> getString(R.string.profile_ca_nhan)
                "edit" -> getString(R.string.profile_chinh_sua_ho_so)
                "cover" -> getString(R.string.profile_doi_anh_bia)
                "avatar" -> getString(R.string.profile_doi_anh_dai_dien)
                "public" -> getString(R.string.profile_xem_ho_so_cong_khai)
                "activity" -> getString(R.string.profile_nhat_ky_hoat_dong)
                "filter" -> getString(R.string.profile_loc_nhat_ky)
                "posts" -> getString(R.string.profile_bai_viet_danh_gia)
                "settings" -> getString(R.string.profile_cai_dat)
                "language" -> getString(R.string.profile_ngon_ngu)
                "privacy" -> getString(R.string.profile_quyen_rieng_tu)
                else -> getString(R.string.profile_thong_bao)
            }
        line.addView(label(title, 27, true, true), LinearLayout.LayoutParams(0, dp(70), 1f))
        if (screen == "profile") {
            line.addView(
                icon(R.drawable.ic_profile_sliders, 25).apply {
                    contentDescription = getString(R.string.profile_cai_dat)
                    setOnClickListener { open("settings") }
                },
                LinearLayout.LayoutParams(dp(36), dp(50)),
            )
        }
        root.addView(line)
        root.addView(
            View(requireContext()).apply {
                setBackgroundColor(color(R.color.profile_border))
            },
            LinearLayout.LayoutParams(-1, dp(1)),
        )
    }

    private fun profile(body: LinearLayout) {
        val picture = FrameLayout(requireContext())
        picture.addView(
            ImageView(requireContext()).apply {
                displayPhoto(this, user?.coverUrl, ProfileImageKind.COVER)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = shape(R.color.profile_panel, 16)
                clipToOutline = true
            },
            FrameLayout.LayoutParams(-1, dp(130)),
        )
        picture.addView(
            ImageView(requireContext()).apply {
                displayPhoto(this, user?.avatarUrl, ProfileImageKind.AVATAR)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = shape(R.color.profile_surface, 50)
                clipToOutline = true
            },
            FrameLayout.LayoutParams(dp(78), dp(78), Gravity.BOTTOM or Gravity.START).apply { leftMargin = dp(14) },
        )
        body.addView(picture, LinearLayout.LayoutParams(-1, dp(168)))
        body.addView(
            label(
                if (userError) {
                    getString(R.string.profile_khong_tai_duoc_ho_so)
                } else {
                    user?.fullName
                        ?: getString(R.string.profile_dang_tai_ho_so)
                },
                29,
                true,
                true,
            ),
        )
        body.addView(label(getString(R.string.profile_thich_da_su_va_truyen_truyen_ky), 14, false, false).withTop(4))
        if (user != null) socialStats(body)
        if (userError) body.addView(button(getString(R.string.profile_tai_lai_ho_so), false) { loadUser() }.withTop(10))
        val actions = horizontal()
        actions.addView(
            button(getString(R.string.profile_chinh_sua_ho_so), true) {
                open("edit")
            },
            LinearLayout.LayoutParams(0, dp(46), 1f),
        )
        actions.addView(
            button(getString(R.string.profile_xem_cong_khai), false) { open("public") },
            LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                leftMargin =
                    dp(8)
            },
        )
        body.addView(actions.withTop(14))
        accountCard(body)
        section(body, getString(R.string.profile_cong_dong))
        group(
            body,
            listOf(
                row(getString(R.string.social_saved), R.drawable.ic_profile_bookmark) { open("activity") },
                row(getString(R.string.social_own_posts), R.drawable.ic_profile_article) { open("posts") },
                row(getString(R.string.profile_following_posts), R.drawable.ic_community_follow) { open("following") },
            ),
        )
        section(body, getString(R.string.profile_information))
        group(
            body,
            listOf(
                row(getString(R.string.profile_support_title), R.drawable.ic_profile_support) {
                    ProfileInformationDialog.newInstance("support").show(childFragmentManager, "profile_information")
                },
                row(getString(R.string.profile_terms_title), R.drawable.ic_profile_shield) {
                    ProfileInformationDialog.newInstance("terms").show(childFragmentManager, "profile_information")
                },
                row(getString(R.string.profile_guide_title), R.drawable.ic_profile_book) {
                    ProfileInformationDialog.newInstance("guide").show(childFragmentManager, "profile_information")
                },
            ),
        )
    }

    private fun socialStats(body: LinearLayout) {
        val state = viewModel.state.value
        val counts =
            listOf(
                state.socialProfile?.followerCount,
                state.socialProfile?.followingCount,
            ).map { count ->
                count?.let {
                    java.text.NumberFormat
                        .getIntegerInstance()
                        .format(it)
                }
                    ?: getString(R.string.profile_social_count_pending)
            }
        body.addView(
            label(getString(R.string.social_follow_counts, counts[0], counts[1]), 13, false, false).withTop(8),
        )
        if (state.isLoadingSocial) {
            body.addView(
                android.widget.ProgressBar(requireContext()).apply {
                    contentDescription = getString(R.string.social_loading)
                    indeterminateTintList =
                        android.content.res.ColorStateList
                            .valueOf(color(R.color.profile_accent))
                },
                LinearLayout.LayoutParams(dp(22), dp(22)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(6)
                },
            )
        }
        if (state.hasSocialError) {
            body.addView(
                button(getString(R.string.profile_social_retry), false) { viewModel.refreshSocial() }.withTop(6),
            )
        }
    }

    private fun bindWallet(card: View) {
        val state = walletViewModel.state.value
        card.findViewById<TextView>(R.id.profile_wallet_balance).text = state.wallet?.let { vnd(it.balanceVnd) }
            ?: getString(R.string.profile_social_count_pending)
        card.findViewById<View>(R.id.profile_wallet_progress).isVisible = state.isLoading || state.walletLoading
        card.findViewById<TextView>(R.id.profile_wallet_error).apply {
            isVisible = state.error != null || state.wallet?.topUpEnabled == false
            text = state.error?.let { requireContext().paymentError(it) }
                ?: getString(R.string.wallet_top_up_disabled)
            setOnClickListener { walletViewModel.refresh() }
        }
        card.findViewById<View>(R.id.profile_wallet_top_up).apply {
            isVisible = state.wallet?.topUpEnabled == true
            isEnabled = !state.isLoading && state.error == null
            setOnClickListener { openPayment("wallet") }
        }
    }

    private fun accountCard(body: LinearLayout) {
        val card = LayoutInflater.from(requireContext()).inflate(R.layout.view_profile_account, body, false)
        bindWallet(card)
        card.findViewById<TextView>(R.id.profile_membership_title).setText(
            when {
                userError -> R.string.profile_khong_tai_duoc_ho_so
                user == null -> R.string.profile_dang_tai_ho_so
                user?.isVip == true -> R.string.profile_hoi_vien_vip
                else -> R.string.profile_hoi_vien_thuong
            },
        )
        card.findViewById<View>(R.id.profile_membership_action).apply {
            isEnabled = user != null && !userError
            setOnClickListener { open("vip") }
        }
        card.findViewById<View>(R.id.profile_transactions_action).setOnClickListener { open("wallet") }
        body.addView(card.withTop(18))
    }

    private fun edit(body: LinearLayout) {
        body.addView(
            ImageView(requireContext()).apply {
                displayPhoto(this, user?.coverUrl, ProfileImageKind.COVER)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = shape(R.color.profile_panel, 16)
                clipToOutline = true
            },
            LinearLayout.LayoutParams(-1, dp(130)),
        )
        val photos = horizontal()
        photos.addView(
            button(getString(R.string.profile_doi_anh_bia), false) {
                viewModel.choose(ProfileImageKind.COVER)
                open("cover")
            }.apply { isEnabled = !viewModel.state.value.isUploading },
            LinearLayout.LayoutParams(0, dp(46), 1f),
        )
        photos.addView(
            button(getString(R.string.profile_doi_anh_dai_dien), false) {
                viewModel.choose(ProfileImageKind.AVATAR)
                open("avatar")
            }.apply { isEnabled = !viewModel.state.value.isUploading },
            LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                leftMargin =
                    dp(8)
            },
        )
        body.addView(photos.withTop(8))
        body.addView(
            ImageView(requireContext()).apply { displayPhoto(this, user?.avatarUrl, ProfileImageKind.AVATAR) },
            LinearLayout.LayoutParams(dp(76), dp(76)).apply {
                topMargin =
                    dp(24)
            },
        )
        body.addView(label(getString(R.string.profile_anh_xem_truoc), 13, false, false))
        body.addView(label(getString(R.string.profile_ten_hien_thi), 14, true, false).withTop(18))
        val name = input(user?.fullName.orEmpty(), false)
        body.addView(name)
        body.addView(label(getString(R.string.profile_gioi_thieu), 14, true, false).withTop(16))
        val bio = input(getString(R.string.profile_thich_da_su_va_truyen_truyen_ky), true)
        body.addView(bio)
        body.addView(
            button(getString(R.string.profile_luu_thay_doi), true) {
                // Profile editing is a UI preview until the account update endpoint is connected.
                if (name.text.isNotBlank()) {
                    back()
                }
            }.withTop(12),
        )
    }

    private fun photo(body: LinearLayout) {
        val image =
            ImageView(requireContext()).apply {
                val uri = selectedPhoto
                if (uri != null) {
                    previewPhoto(this, uri)
                } else {
                    displayPhoto(
                        this,
                        if (editingCover) user?.coverUrl else user?.avatarUrl,
                        viewModel.state.value.kind,
                    )
                }
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = shape(R.color.profile_panel, 16)
                clipToOutline = true
            }
        body.addView(image, LinearLayout.LayoutParams(-1, dp(220)).apply { topMargin = dp(26) })
        body.addView(label(getString(R.string.profile_xem_truoc_anh_tren_ho_so), 14, false, false).withTop(18))
        body.addView(
            button(getString(R.string.profile_chon_anh_tu_thiet_bi), false) {
                photoPicker.launch("image/*")
            }.apply { isEnabled = !viewModel.state.value.isUploading }.withTop(12),
        )
        val state = viewModel.state.value
        state.error?.let { error ->
            val message =
                when (error) {
                    ProfileImageRepository.Error.INVALID_IMAGE -> getString(R.string.social_error_image)
                    ProfileImageRepository.Error.UNAUTHENTICATED -> getString(R.string.social_error_sign_in)
                    ProfileImageRepository.Error.NETWORK -> getString(R.string.social_error_network)
                    ProfileImageRepository.Error.RATE_LIMITED ->
                        getString(
                            R.string.social_error_rate,
                            state.retryAfterSeconds.toString(),
                        )
                    ProfileImageRepository.Error.SERVER -> getString(R.string.social_error_server)
                }
            body.addView(label(message, 14, false, false).withTop(12))
        }
        body.addView(
            button(
                getString(if (state.isUploading) R.string.profile_image_uploading else R.string.profile_dung_anh_nay),
                true,
            ) {
                uploadPhoto()
            }.apply { isEnabled = selectedPhoto != null && !state.isUploading }.withTop(8),
        )
    }

    private fun displayPhoto(
        image: ImageView,
        url: String?,
        kind: ProfileImageKind,
    ) {
        communityImage(
            image,
            url,
            avatar = kind == ProfileImageKind.AVATAR,
            publicProfile = true,
            placeholder =
                if (kind ==
                    ProfileImageKind.COVER
                ) {
                    R.drawable.community_header_art
                } else {
                    R.drawable.community_avatar_minh_quan
                },
            onUnavailable = { url?.let(viewModel::refreshImage) },
        )?.let(imageJobs::add)
    }

    private fun previewPhoto(
        image: ImageView,
        uri: android.net.Uri,
    ) {
        val resolver = requireContext().contentResolver
        imageJobs.add(
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val bitmap =
                        withContext(Dispatchers.IO) {
                            val upload = readProfileImage(resolver, uri)
                            decodeSampledImage(upload.bytes, 1200)
                        }
                    if (bitmap != null) image.setImageBitmap(bitmap)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    if (!viewModel.state.value.isUploading) viewModel.invalidImage()
                }
            },
        )
    }

    private fun uploadPhoto() {
        val uri = selectedPhoto ?: return
        if (!viewModel.beginUpload()) return
        val resolver = requireContext().contentResolver
        viewLifecycleOwner.lifecycleScope.launch {
            var isSubmitted = false
            try {
                val image = withContext(Dispatchers.IO) { readProfileImage(resolver, uri) }
                viewModel.upload(image)
                isSubmitted = true
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                viewModel.invalidImage()
            } finally {
                if (!isSubmitted) viewModel.cancelPreparation()
            }
        }
    }

    private fun settings(body: LinearLayout) {
        section(body, getString(R.string.profile_tuy_chon))
        group(
            body,
            listOf(
                row(
                    getString(R.string.profile_ngon_ngu),
                    R.drawable.ic_profile_globe,
                    getString(
                        languageOptions
                            .first {
                                it.code ==
                                    language
                            }.nameRes,
                    ),
                ) {
                    selectedLanguage = language
                    open("language")
                },
                row(getString(R.string.profile_thong_bao), R.drawable.ic_profile_bell) { open("notifications") },
                row(getString(R.string.profile_quyen_rieng_tu), R.drawable.ic_profile_shield) { open("privacy") },
            ),
        )
        section(body, getString(R.string.profile_tai_khoan))
        group(
            body,
            listOf(row(getString(R.string.profile_dang_xuat), R.drawable.ic_profile_logout) { confirmLogout() }),
        )
    }

    private fun language(body: LinearLayout) {
        languageOptions.forEach { option ->
            val selected = selectedLanguage == option.code
            val row =
                horizontal().apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                    background =
                        shape(
                            if (selected) R.color.profile_panel else R.color.profile_surface,
                            12,
                            if (selected) R.color.profile_accent else R.color.profile_border,
                        )
                    setOnClickListener {
                        selectedLanguage = option.code
                        render()
                    }
                }
            row.addView(label(getString(option.nameRes), 15, true, false), LinearLayout.LayoutParams(0, dp(38), 1f))
            row.addView(
                ImageView(requireContext()).apply {
                    setImageResource(option.flag)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = getString(option.nameRes)
                },
                LinearLayout.LayoutParams(dp(38), dp(26)),
            )
            body.addView(row, LinearLayout.LayoutParams(-1, dp(60)).apply { topMargin = dp(8) })
        }
        body.addView(
            button(getString(R.string.profile_ap_dung), true) {
                if (selectedLanguage != language) confirmLanguageChange()
            }.withTop(12),
        )
    }

    private fun confirmLanguageChange() {
        val option = languageOptions.first { it.code == selectedLanguage }
        val targetContext =
            requireContext().createConfigurationContext(
                Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(option.code)) },
            )
        com.google.android.material.bottomsheet.BottomSheetDialog(requireContext()).apply {
            val content =
                vertical().apply {
                    setPadding(dp(20), dp(24), dp(20), dp(28))
                    background = shape(R.color.profile_surface, 20)
                }
            content.addView(label(targetContext.getString(R.string.language_change_confirmation), 20, true, true))
            val actions = horizontal()
            actions.addView(
                button(targetContext.getString(R.string.language_change_back), false) {
                    dismiss()
                },
                LinearLayout.LayoutParams(0, dp(48), 1f),
            )
            actions.addView(
                button(targetContext.getString(R.string.language_change_confirm), true) {
                    dismiss()
                    back()
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(option.code))
                },
                LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(8) },
            )
            content.addView(actions.withTop(20))
            setContentView(content)
            show()
        }
    }

    private data class LanguageOption(
        val code: String,
        val nameRes: Int,
        val flag: Int,
    )

    private val languageOptions =
        listOf(
            LanguageOption("vi", R.string.language_vietnamese, R.drawable.ic_profile_flag_vietnam),
            LanguageOption("zh", R.string.language_chinese, R.drawable.ic_profile_flag_china),
            LanguageOption("ko", R.string.language_korean, R.drawable.ic_profile_flag_korea),
            LanguageOption("ja", R.string.language_japanese, R.drawable.ic_profile_flag_japan),
        )

    private fun privacy(body: LinearLayout) {
        card(
            body,
            getString(R.string.profile_thong_tin_cong_khai),
            getString(R.string.profile_anh_bia_anh_dai_dien_ten_gioi_thieu_bai_da_duyet_va_danh_gia),
        )
        card(
            body,
            getString(R.string.profile_chi_minh_ban_thay),
            getString(R.string.profile_private_information),
        )
        body.addView(button(getString(R.string.profile_xem_ho_so_cong_khai), true) { open("public") }.withTop(12))
    }

    private fun notifications(body: LinearLayout) {
        card(
            body,
            getString(R.string.profile_thong_bao),
            getString(R.string.profile_cai_dat_thong_bao_se_duoc_bo_sung_khi_dich_vu_tuong_ung_san_sang),
        )
    }

    private fun confirmLogout() {
        com.google.android.material.bottomsheet.BottomSheetDialog(requireContext()).apply {
            val content =
                LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20), dp(24), dp(20), dp(28))
                    background = shape(R.color.profile_surface, 20)
                }
            content.addView(label(getString(R.string.profile_dang_xuat_2), 25, true, true))
            content.addView(
                label(getString(R.string.profile_ban_se_quay_ve_man_hinh_dang_nhap), 14, false, false).withTop(8),
            )
            val actions = horizontal()
            actions.addView(
                button(getString(R.string.profile_o_lai), false) {
                    dismiss()
                },
                LinearLayout.LayoutParams(0, dp(48), 1f),
            )
            actions.addView(
                button(getString(R.string.profile_dang_xuat), true) {
                    dismiss()
                    (parentFragment as? HomeFragment)?.signOutFromProfile()
                },
                LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    leftMargin =
                        dp(8)
                },
            )
            content.addView(actions.withTop(16))
            setContentView(content)
            show()
        }
    }

    private fun section(
        parent: LinearLayout,
        title: String,
    ) {
        parent.addView(label(title, 20, true, true).withTop(18))
    }

    private fun group(
        parent: LinearLayout,
        rows: List<View>,
    ) {
        val box = vertical().apply { background = shape(R.color.profile_surface, 14, R.color.profile_border) }
        rows.forEachIndexed { index, row ->
            if (index >
                0
            ) {
                box.addView(
                    View(requireContext()).apply {
                        setBackgroundColor(color(R.color.profile_border))
                    },
                    LinearLayout.LayoutParams(-1, dp(1)),
                )
            }
            box.addView(row)
        }
        parent.addView(box.withTop(8))
    }

    private fun row(
        title: String,
        iconId: Int,
        subtitle: String = "",
        click: () -> Unit,
    ): View {
        val line =
            horizontal().apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(4), dp(12), dp(4))
                setOnClickListener { click() }
            }
        line.addView(icon(iconId, 22), LinearLayout.LayoutParams(dp(26), dp(48)))
        line.addView(
            label(title, 15, true, false).apply { minHeight = dp(56) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(10) },
        )
        if (subtitle.isNotEmpty()) line.addView(label(subtitle, 12, false, false))
        line.addView(
            icon(R.drawable.ic_profile_chevron, 17),
            LinearLayout.LayoutParams(dp(25), dp(48)).apply {
                leftMargin =
                    dp(8)
            },
        )
        return line
    }

    private fun card(
        parent: LinearLayout,
        title: String,
        detail: String,
        action: String? = null,
        click: (() -> Unit)? = null,
    ) {
        val box =
            vertical().apply {
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = shape(R.color.profile_surface, 14, R.color.profile_border)
            }
        box.addView(label(title, 19, true, true))
        box.addView(label(detail, 14, false, false).withTop(6))
        if (action != null && click != null) box.addView(button(action, true, click).withTop(12))
        parent.addView(box.withTop(12))
    }

    private fun button(
        text: String,
        filled: Boolean,
        click: () -> Unit,
    ): TextView =
        label(text, 14, true, false).apply {
            gravity = Gravity.CENTER
            setTextColor(color(if (filled) R.color.profile_surface else R.color.profile_text))
            background =
                shape(
                    if (filled) R.color.profile_accent else R.color.profile_surface,
                    11,
                    if (filled) null else R.color.profile_border,
                )
            minHeight = dp(46)
            setOnClickListener { click() }
        }

    private fun input(
        value: String,
        multiline: Boolean,
    ): EditText =
        EditText(requireContext()).apply {
            setText(value)
            textSize = 16f
            setTextColor(color(R.color.profile_text))
            background = shape(R.color.profile_surface, 10, R.color.profile_border)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minHeight = dp(if (multiline) 95 else 50)
            if (multiline) gravity = Gravity.TOP
        }

    private fun icon(
        id: Int,
        size: Int,
    ): ImageView =
        ImageView(requireContext()).apply {
            setImageResource(id)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            minimumWidth = dp(size)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            contentDescription = null
        }

    private fun label(
        value: String,
        size: Int,
        bold: Boolean,
        serif: Boolean,
    ): TextView =
        TextView(requireContext()).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color(if (bold) R.color.profile_text else R.color.profile_muted))
            typeface =
                Typeface.create(if (serif) "serif" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun shape(
        fill: Int,
        radius: Int,
        stroke: Int? = null,
    ): GradientDrawable =
        GradientDrawable().apply {
            setColor(color(fill))
            cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1), color(stroke))
        }

    private fun horizontal() = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }

    private fun vertical() = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }

    private fun color(id: Int) = ContextCompat.getColor(requireContext(), id)

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun <T : View> T.withTop(margin: Int): T =
        apply {
            layoutParams =
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(margin) }
        }
}
