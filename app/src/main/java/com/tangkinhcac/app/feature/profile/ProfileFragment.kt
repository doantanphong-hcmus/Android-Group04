package com.tangkinhcac.app.feature.profile

import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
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
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.Fragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.UserAccount
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.feature.home.HomeFragment
import com.tangkinhcac.app.feature.library.BookDetailFragment
import com.tangkinhcac.app.feature.library.LibrarySearchCatalog
import java.util.Locale

/** Profile prototype: account and catalog data are live; personal collections and payments are previews. */
class ProfileFragment : Fragment() {
    private lateinit var root: LinearLayout
    private val history = mutableListOf<String>()
    private var screen = "profile"
    private var user: UserAccount? = null
    private var userError = false
    private val language: String
        get() = AppCompatDelegate.getApplicationLocales()[0]?.language ?: "vi"
    private var selectedLanguage = language
    private var activityTab = 0
    private var shelfTab = 0
    private var progressTab = 0
    private var postTab = 0
    private var noteTab = 0
    private var timeFilter = 0
    private var quantity = 200
    private var vipMonths = 1
    private var unlockWithVip = false
    private var selectedPhoto: android.net.Uri? = null
    private var editingCover = false
    private val photoPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                selectedPhoto = uri
                render()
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
        selectedLanguage = savedInstanceState?.getString("profile_selected_language") ?: language
        render()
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
        loadUser()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("profile_screen", screen)
        outState.putString("profile_selected_language", selectedLanguage)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        (parentFragment as? HomeFragment)?.setProfileNavigationVisible(true)
        super.onDestroyView()
    }

    private fun loadUser() {
        val repository = (requireActivity().application as TangKinhCacApplication).authRepository
        repository.getCurrentUser { result ->
            activity?.runOnUiThread {
                if (!isAdded || view == null) return@runOnUiThread
                when (result) {
                    is AuthRepository.CurrentUserResult.Success -> {
                        user = result.user
                        userError = false
                    }
                    else -> userError = true
                }
                render()
            }
        }
    }

    private fun open(next: String) {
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
            "public" -> publicProfile(body)
            "progress" -> progress(body)
            "shelf" -> shelf(body)
            "notes" -> notes(body)
            "activity" -> activity(body)
            "filter" -> filter(body)
            "posts" -> posts(body)
            "wallet" -> wallet(body)
            "topup" -> topup(body)
            "pending" ->
                result(
                    body,
                    getString(R.string.profile_dang_cho_xac_nhan),
                    getString(R.string.profile_so_du_cap_nhat_sau_khi_thanh_toan_duoc_xac_nhan),
                    getString(R.string.profile_kiem_tra_trang_thai),
                    "failed",
                )
            "success" ->
                result(
                    body,
                    getString(R.string.profile_nap_thanh_cong),
                    getString(R.string.profile_so_ngan_luong_vua_nap_da_duoc_cong_vao_vi),
                    getString(R.string.profile_ve_ngan_luong),
                    "wallet",
                )
            "failed" ->
                result(
                    body,
                    getString(R.string.profile_nap_chua_thanh_cong),
                    getString(R.string.profile_so_du_vi_chua_thay_doi_kiem_tra_lai_giao_dich_truoc_khi_thu_lai),
                    getString(R.string.profile_thu_lai),
                    "topup",
                )
            "vip" -> vip(body)
            "renew" -> renew(body)
            "vip_history" -> vipHistory(body)
            "unlock" -> unlock(body)
            "insufficient" -> insufficient(body)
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
                "progress" -> getString(R.string.profile_doc_nghe_tiep)
                "shelf" -> getString(R.string.profile_tu_sach_cua_toi)
                "notes" -> getString(R.string.profile_ghi_chu_danh_dau)
                "activity" -> getString(R.string.profile_nhat_ky_hoat_dong)
                "filter" -> getString(R.string.profile_loc_nhat_ky)
                "posts" -> getString(R.string.profile_bai_viet_danh_gia)
                "wallet" -> getString(R.string.profile_ngan_luong)
                "topup" -> getString(R.string.profile_nap_ngan_luong)
                "pending" -> getString(R.string.profile_xac_nhan_nap)
                "success", "failed" -> getString(R.string.profile_ket_qua_nap)
                "vip" -> getString(R.string.profile_hoi_vien_vip)
                "renew" -> getString(R.string.profile_gia_han_vip)
                "vip_history" -> getString(R.string.profile_lich_su_vip)
                "unlock" -> getString(R.string.profile_mo_khoa_tac_pham)
                "insufficient" -> getString(R.string.profile_mua_le_tac_pham)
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
                setImageResource(R.drawable.community_header_art)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = shape(R.color.profile_panel, 16)
                clipToOutline = true
            },
            FrameLayout.LayoutParams(-1, dp(130)),
        )
        picture.addView(
            ImageView(requireContext()).apply {
                setImageResource(R.drawable.community_avatar_minh_quan)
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
        val summary = horizontal().apply { background = shape(R.color.profile_panel, 14) }
        summary.addView(
            summaryCell(getString(R.string.profile_120_ngan_luong), getString(R.string.profile_so_du_minh_hoa)) {
                open("wallet")
            },
            LinearLayout.LayoutParams(0, dp(66), 1f),
        )
        summary.addView(
            summaryCell(
                if (user?.isVip ==
                    true
                ) {
                    getString(R.string.profile_hoi_vien_vip)
                } else {
                    getString(R.string.profile_hoi_vien_thuong)
                },
                if (user?.isVip ==
                    true
                ) {
                    getString(R.string.profile_dang_hoat_dong)
                } else {
                    getString(R.string.profile_xem_quyen_loi)
                },
            ) { open("vip") },
            LinearLayout.LayoutParams(0, dp(66), 1f),
        )
        body.addView(summary.withTop(18))
        section(body, getString(R.string.profile_doc_va_nghe))
        group(
            body,
            listOf(
                row(
                    getString(R.string.profile_doc_nghe_tiep),
                    R.drawable.ic_profile_play,
                    getString(R.string.profile_4_tac_pham),
                ) {
                    open("progress")
                },
                row(getString(R.string.profile_tu_sach_cua_toi), R.drawable.ic_profile_book) { open("shelf") },
                row(getString(R.string.profile_ghi_chu_danh_dau), R.drawable.ic_profile_bookmark) { open("notes") },
            ),
        )
        section(body, getString(R.string.profile_cong_dong))
        group(
            body,
            listOf(
                row(getString(R.string.profile_nhat_ky_hoat_dong), R.drawable.ic_profile_clock) { open("activity") },
                row(getString(R.string.profile_bai_viet_danh_gia), R.drawable.ic_profile_article) { open("posts") },
            ),
        )
    }

    private fun edit(body: LinearLayout) {
        body.addView(
            ImageView(requireContext()).apply {
                setImageResource(R.drawable.community_header_art)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = shape(R.color.profile_panel, 16)
                clipToOutline = true
            },
            LinearLayout.LayoutParams(-1, dp(130)),
        )
        val photos = horizontal()
        photos.addView(
            button(getString(R.string.profile_doi_anh_bia), false) {
                editingCover = true
                selectedPhoto = null
                open("cover")
            },
            LinearLayout.LayoutParams(0, dp(46), 1f),
        )
        photos.addView(
            button(getString(R.string.profile_doi_anh_dai_dien), false) {
                editingCover = false
                selectedPhoto = null
                open("avatar")
            },
            LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                leftMargin =
                    dp(8)
            },
        )
        body.addView(photos.withTop(8))
        body.addView(
            ImageView(requireContext()).apply { setImageResource(R.drawable.community_avatar_minh_quan) },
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
                if (selectedPhoto !=
                    null
                ) {
                    setImageURI(selectedPhoto)
                } else {
                    setImageResource(
                        if (editingCover) R.drawable.community_header_art else R.drawable.community_avatar_minh_quan,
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
            }.withTop(12),
        )
        body.addView(button(getString(R.string.profile_dung_anh_nay), true) { back() }.withTop(8))
    }

    private fun publicProfile(body: LinearLayout) {
        body.addView(
            ImageView(requireContext()).apply {
                setImageResource(R.drawable.community_header_art)
                scaleType =
                    ImageView.ScaleType.CENTER_CROP
            },
            LinearLayout.LayoutParams(-1, dp(130)),
        )
        body.addView(label(user?.fullName ?: getString(R.string.profile_dang_tai_ho_so), 28, true, true).withTop(10))
        body.addView(label(getString(R.string.profile_thich_da_su_va_truyen_truyen_ky), 14, false, false))
        tabs(body, listOf(getString(R.string.profile_bai_viet), getString(R.string.profile_danh_gia)), postTab) {
            postTab = it
            render()
        }
        if (postTab == 0) {
            card(
                body,
                getString(R.string.profile_doc_lai_truyen_kieu),
                getString(R.string.profile_mot_vai_ghi_chep_sau_lan_doc_thu_hai),
            )
        } else {
            bookCard(body, "truyen-kieu", getString(R.string.profile_doc_lai_van_thay_moi)) { openBook("truyen-kieu") }
        }
    }

    private fun progress(body: LinearLayout) {
        previewNote(body)
        tabs(
            body,
            listOf(
                getString(R.string.profile_dang_doc),
                getString(R.string.profile_dang_nghe),
                getString(R.string.profile_da_hoan_thanh),
            ),
            progressTab,
        ) {
            progressTab = it
            render()
        }
        when (progressTab) {
            0 -> {
                bookCard(
                    body,
                    "truyen-kieu",
                    getString(R.string.profile_chuong_4_42),
                    getString(R.string.profile_doc_tiep),
                ) {
                    openBook("truyen-kieu")
                }
                bookCard(
                    body,
                    "truyen-ky-man-luc",
                    getString(R.string.profile_chuong_2_18),
                    getString(R.string.profile_doc_tiep),
                ) {
                    openBook("truyen-ky-man-luc")
                }
            }
            1 -> {
                bookCard(
                    body,
                    "tam-quoc-dien-nghia",
                    getString(R.string.profile_hoi_3_18_24_36_10),
                    getString(R.string.profile_nghe_tiep),
                ) { openBook("tam-quoc-dien-nghia") }
                bookCard(
                    body,
                    "tay-du-ky",
                    getString(R.string.profile_hoi_2_06_40_29_10),
                    getString(R.string.profile_nghe_tiep),
                ) {
                    openBook("tay-du-ky")
                }
            }
            else ->
                empty(
                    body,
                    getString(R.string.profile_chua_co_tac_pham_hoan_thanh),
                    getString(R.string.profile_sach_doc_hoac_nghe_xong_se_xuat_hien_o_day),
                    getString(R.string.profile_tiep_tuc_doc),
                ) {
                    progressTab =
                        0
                    ; render()
                }
        }
    }

    private fun shelf(body: LinearLayout) {
        previewNote(body)
        tabs(body, listOf(getString(R.string.profile_yeu_thich), getString(R.string.profile_da_mua)), shelfTab) {
            shelfTab = it
            render()
        }
        if (shelfTab == 0) {
            bookCard(body, "truyen-kieu", "", getString(R.string.profile_doc_tiep)) { openBook("truyen-kieu") }
            bookCard(
                body,
                "truyen-ky-man-luc",
                "",
                getString(R.string.profile_mo_tac_pham),
            ) { openBook("truyen-ky-man-luc") }
            bookCard(
                body,
                "tam-quoc-dien-nghia",
                getString(R.string.profile_sach_vip),
                getString(R.string.profile_xem_quyen_truy_cap),
            ) {
                open("unlock")
            }
        } else {
            bookCard(
                body,
                "thuy-hu",
                getString(R.string.profile_so_huu_vinh_vien),
                getString(R.string.profile_doc_nghe),
            ) {
                openBook("thuy-hu")
            }
            bookCard(
                body,
                "tay-du-ky",
                getString(R.string.profile_so_huu_vinh_vien),
                getString(R.string.profile_doc_nghe),
            ) {
                openBook("tay-du-ky")
            }
            card(
                body,
                getString(R.string.profile_doc_va_nghe_bat_cu_luc_nao),
                getString(R.string.profile_cac_tac_pham_tren_van_mo_duoc_sau_khi_vip_het_han),
            )
        }
    }

    private fun notes(body: LinearLayout) {
        previewNote(body)
        tabs(body, listOf(getString(R.string.profile_ghi_chu), getString(R.string.profile_danh_dau)), noteTab) {
            noteTab = it
            render()
        }
        if (noteTab ==
            0
        ) {
            card(
                body,
                getString(R.string.profile_tram_nam_trong_coi_nguoi_ta),
                getString(R.string.profile_truyen_kieu_chuong_1_ghi_chu_cau_mo_dau),
                getString(R.string.profile_mo_vi_tri_da_luu),
            ) {
                openBook("truyen-kieu")
            }
        } else {
            card(
                body,
                getString(R.string.profile_truyen_kieu_chuong_4),
                getString(R.string.profile_vi_tri_da_danh_dau),
                getString(R.string.profile_mo_vi_tri_da_luu),
            ) { openBook("truyen-kieu") }
        }
    }

    private fun activity(body: LinearLayout) {
        previewNote(body)
        tabs(
            body,
            listOf(
                getString(R.string.profile_binh_luan),
                getString(R.string.profile_da_thich),
                getString(R.string.profile_da_luu),
            ),
            activityTab,
        ) {
            activityTab = it
            render()
        }
        body.addView(button(getString(R.string.profile_loc_theo_thoi_gian), false) { open("filter") }.withTop(16))
        if (timeFilter == 2) return
        when (activityTab) {
            0 ->
                card(
                    body,
                    getString(R.string.profile_doc_lai_truyen_kieu),
                    getString(R.string.profile_28_11_2026_binh_luan_toi_cung_thich_doan_nay),
                    getString(R.string.profile_den_binh_luan),
                ) {
                    open("posts")
                }
            1 ->
                card(
                    body,
                    getString(R.string.profile_ban_ve_thuy_hu),
                    getString(R.string.profile_27_11_2026_da_thich),
                    getString(R.string.profile_mo_bai_viet),
                ) {
                    open("posts")
                }
            else ->
                card(
                    body,
                    getString(R.string.profile_doc_lai_truyen_kieu),
                    getString(R.string.profile_26_11_2026_da_luu),
                    getString(R.string.profile_mo_bai_viet),
                ) {
                    open("posts")
                }
        }
    }

    private fun filter(body: LinearLayout) {
        section(body, getString(R.string.profile_khoang_thoi_gian))
        listOf(
            getString(R.string.profile_tat_ca_hoat_dong),
            getString(R.string.profile_30_ngay_gan_day),
            getString(R.string.profile_hom_nay),
        ).forEachIndexed {
            index,
            text,
            ->
            body.addView(
                choice(text, timeFilter == index) {
                    timeFilter = index
                    back()
                }.withTop(8),
            )
        }
    }

    private fun posts(body: LinearLayout) {
        previewNote(body)
        tabs(body, listOf(getString(R.string.profile_bai_viet), getString(R.string.profile_danh_gia)), postTab) {
            postTab = it
            render()
        }
        if (postTab == 0) {
            card(
                body,
                getString(R.string.profile_doc_lai_truyen_kieu),
                getString(R.string.profile_da_dang_28_11_2026_mot_vai_ghi_chep_sau_lan_doc_thu_hai),
            )
            card(
                body,
                getString(R.string.profile_mot_lan_doc_thuy_hu),
                getString(R.string.profile_cho_duyet_bai_vua_gui_se_xuat_hien_tren_ho_so_sau_khi_duoc_duyet),
            )
            card(
                body,
                getString(R.string.profile_nhan_vat_trong_tay_du_ky),
                getString(R.string.profile_can_sua_dieu_chinh_phan_trich_dan_truoc_khi_gui_lai),
                getString(R.string.profile_xem_ly_do),
            ) {
                open("posts")
            }
        } else {
            bookCard(
                body,
                "truyen-kieu",
                getString(R.string.profile_doc_lai_van_thay_moi),
                getString(R.string.profile_chinh_sua),
            ) {
                openBook("truyen-kieu")
            }
        }
    }

    private fun wallet(body: LinearLayout) {
        previewNote(body)
        card(
            body,
            getString(R.string.profile_so_du_hien_tai),
            getString(R.string.profile_120_ngan_luong_du_lieu_minh_hoa),
            getString(R.string.profile_nap_ngan_luong),
        ) {
            open("topup")
        }
        section(body, getString(R.string.profile_lich_su_giao_dich))
        group(
            body,
            listOf(
                row(
                    getString(R.string.profile_mua_thuy_hu),
                    R.drawable.ic_profile_book,
                    getString(R.string.profile_27_11_2026_thanh_cong_80),
                ) {
                    open("unlock")
                },
                row(
                    getString(R.string.profile_nap_ngan_luong),
                    R.drawable.ic_profile_coins,
                    getString(R.string.profile_25_11_2026_thanh_cong_200),
                ) { open("success") },
                row(
                    getString(R.string.profile_nap_ngan_luong),
                    R.drawable.ic_profile_coins,
                    getString(R.string.profile_24_11_2026_that_bai_0),
                ) {
                    open("failed")
                },
            ),
        )
    }

    private fun topup(body: LinearLayout) {
        section(body, getString(R.string.profile_chon_so_luong))
        listOf(100, 200, 500).forEach { amount ->
            body.addView(
                choice(getString(R.string.profile_coins_format, amount), quantity == amount) {
                    quantity =
                        amount
                    ; render()
                }.withTop(8),
            )
        }
        card(
            body,
            getString(R.string.profile_tam_tinh),
            getString(R.string.profile_price_preview_format, quantity * 200),
            getString(R.string.profile_tiep_tuc),
        ) {
            open("pending")
        }
    }

    private fun result(
        body: LinearLayout,
        title: String,
        detail: String,
        action: String,
        next: String,
    ) {
        body.addView(
            label(
                if (screen ==
                    "failed"
                ) {
                    getString(R.string.profile_)
                } else if (screen == "pending") {
                    "◷"
                } else {
                    "✓"
                },
                46,
                false,
                false,
            ).apply {
                gravity = Gravity.CENTER
                setTextColor(color(R.color.profile_accent))
            },
            LinearLayout.LayoutParams(-1, dp(110)).apply { topMargin = dp(50) },
        )
        body.addView(label(title, 24, true, true).apply { gravity = Gravity.CENTER })
        body.addView(label(detail, 14, false, false).apply { gravity = Gravity.CENTER }.withTop(10))
        body.addView(button(action, true) { open(next) }.withTop(22))
        if (screen ==
            "pending"
        ) {
            body.addView(
                button(getString(R.string.profile_xem_trang_thai_that_bai), false) { open("failed") }.withTop(16),
            )
        }
        if (screen ==
            "failed"
        ) {
            body.addView(
                button(getString(R.string.profile_ve_lich_su_giao_dich), false) { open("wallet") }.withTop(16),
            )
        }
    }

    private fun vip(body: LinearLayout) {
        val active = user?.isVip == true
        card(
            body,
            getString(R.string.profile_hoi_vien_tang_kinh_cac),
            if (active) {
                getString(
                    R.string.profile_dang_hoat_dong_quyen_vip_cua_tai_khoan_hien_tai,
                )
            } else {
                getString(R.string.profile_chua_co_hoi_vien_vip)
            },
            getString(if (active) R.string.profile_vip_renew else R.string.profile_vip_register),
        ) {
            open("renew")
        }
        group(
            body,
            listOf(
                row(getString(R.string.profile_lich_su_dang_ky), R.drawable.ic_profile_clock) { open("vip_history") },
                row(getString(R.string.profile_xem_sach_da_mua), R.drawable.ic_profile_book) {
                    shelfTab = 1
                    open("shelf")
                },
            ),
        )
        section(body, getString(R.string.profile_quyen_truy_cap))
        card(
            body,
            getString(R.string.profile_sach_mua_le_van_thuoc_ve_ban),
            getString(R.string.profile_mo_tu_sach_da_mua_de_doc_va_nghe_cac_tac_pham_da_so_huu),
        )
    }

    private fun renew(body: LinearLayout) {
        section(body, getString(R.string.profile_chon_thoi_han))
        listOf(1, 3).forEach { months ->
            body.addView(
                choice(getString(R.string.profile_months_format, months), vipMonths == months) {
                    vipMonths = months
                    render()
                }.withTop(8),
            )
        }
        card(
            body,
            getString(R.string.profile_gia_chua_chot),
            getString(R.string.profile_thoi_han_minh_hoa_cho_tai_khoan_con_vip),
            getString(R.string.profile_xem_xac_nhan_gia_han),
        ) { open("pending") }
    }

    private fun vipHistory(body: LinearLayout) {
        previewNote(body)
        card(
            body,
            "20/11/2026 – 20/12/2026",
            getString(R.string.profile_hoi_vien_1_thang_dang_hoat_dong_du_lieu_minh_hoa),
        )
        card(body, "20/10/2026 – 20/11/2026", getString(R.string.profile_hoi_vien_1_thang_da_het_han_du_lieu_minh_hoa))
    }

    private fun unlock(body: LinearLayout) {
        bookCard(body, "tam-quoc-dien-nghia", getString(R.string.profile_sach_vip)) { openBook("tam-quoc-dien-nghia") }
        body.addView(
            choice(
                getString(R.string.profile_mua_le_bang_ngan_luong_doc_va_nghe_vinh_vien_160_ngan_luong),
                !unlockWithVip,
            ) {
                unlockWithVip =
                    false
                ; render()
            }.withTop(12),
        )
        body.addView(
            choice(getString(R.string.profile_dung_hoi_vien_vip_doc_va_nghe_trong_thoi_han_hoi_vien), unlockWithVip) {
                unlockWithVip =
                    true
                ; render()
            }.withTop(8),
        )
        body.addView(
            button(
                if (unlockWithVip) {
                    getString(
                        R.string.profile_tiep_tuc_voi_vip,
                    )
                } else {
                    getString(R.string.profile_tiep_tuc_mua_le)
                },
                true,
            ) {
                if (unlockWithVip) open("vip") else open("insufficient")
            }.withTop(10),
        )
    }

    private fun insufficient(body: LinearLayout) {
        bookCard(body, "tam-quoc-dien-nghia", "") { openBook("tam-quoc-dien-nghia") }
        card(
            body,
            getString(R.string.profile_thieu_40_ngan_luong),
            getString(R.string.profile_gia_sach_160_so_du_minh_hoa_120_tac_pham_chua_duoc_mo_khoa),
        )
        body.addView(button(getString(R.string.profile_nap_them_ngan_luong), true) { open("topup") }.withTop(12))
        body.addView(button(getString(R.string.profile_xem_hoi_vien_vip), false) { open("vip") }.withTop(8))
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
            getString(R.string.profile_so_du_hoi_vien_sach_da_mua_tien_do_ghi_chu_va_nhat_ky_hoat_dong),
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

    private fun openBook(id: String) {
        val detail = BookDetailFragment.newInstance(id)
        parentFragmentManager
            .beginTransaction()
            .replace(R.id.main_content_container, detail)
            .setPrimaryNavigationFragment(detail)
            .addToBackStack(null)
            .commit()
    }

    private fun section(
        parent: LinearLayout,
        title: String,
    ) {
        parent.addView(label(title, 20, true, true).withTop(18))
    }

    private fun previewNote(parent: LinearLayout) {
        parent.addView(label(getString(R.string.profile_du_lieu_minh_hoa), 12, false, false))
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
            label(title, 15, true, false),
            LinearLayout.LayoutParams(0, dp(56), 1f).apply { leftMargin = dp(10) },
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

    private fun summaryCell(
        title: String,
        detail: String,
        click: () -> Unit,
    ): View =
        vertical().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(4), 0)
            addView(label(title, 14, true, false))
            addView(label(detail, 12, false, false))
            setOnClickListener { click() }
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

    private fun bookCard(
        parent: LinearLayout,
        id: String,
        detail: String,
        action: String? = null,
        click: () -> Unit,
    ) {
        val book = LibrarySearchCatalog.books(resources).firstOrNull { it.id == id } ?: return
        val box =
            horizontal().apply {
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = shape(R.color.profile_surface, 14, R.color.profile_border)
                gravity = Gravity.TOP
                setOnClickListener { click() }
            }
        box.addView(
            ImageView(requireContext()).apply {
                setImageResource(book.coverResId)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = shape(R.color.profile_panel, 7)
                clipToOutline = true
                contentDescription = book.title
            },
            LinearLayout.LayoutParams(dp(62), dp(90)),
        )
        val info = vertical().apply { setPadding(dp(12), 0, 0, 0) }
        info.addView(label(book.title, 19, true, true))
        info.addView(label(book.author, 13, false, false))
        if (detail.isNotBlank()) info.addView(label(detail, 13, false, false).withTop(4))
        if (action != null) info.addView(button(action, true, click).withTop(8))
        box.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        parent.addView(box.withTop(12))
    }

    private fun tabs(
        parent: LinearLayout,
        options: List<String>,
        selected: Int,
        onSelect: (Int) -> Unit,
    ) {
        val bar =
            horizontal().apply {
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = shape(R.color.profile_panel, 12)
            }
        options.forEachIndexed { index, option ->
            val tab =
                label(option, 13, selected == index, false).apply {
                    gravity = Gravity.CENTER
                    if (selected == index) {
                        setTextColor(color(R.color.profile_accent))
                        background = shape(R.color.profile_surface, 9)
                    }
                    setOnClickListener { onSelect(index) }
                }
            bar.addView(tab, LinearLayout.LayoutParams(0, dp(42), 1f))
        }
        parent.addView(bar)
    }

    private fun choice(
        text: String,
        selected: Boolean,
        click: () -> Unit,
    ): View =
        horizontal().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background =
                shape(
                    if (selected) R.color.profile_panel else R.color.profile_surface,
                    12,
                    if (selected) R.color.profile_accent else R.color.profile_border,
                )
            addView(
                icon(if (selected) R.drawable.ic_profile_radio_on else R.drawable.ic_profile_radio_off, 18),
                LinearLayout.LayoutParams(dp(26), dp(38)),
            )
            addView(label(text, 14, true, false), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(8) })
            setOnClickListener { click() }
        }

    private fun empty(
        parent: LinearLayout,
        title: String,
        detail: String,
        action: String,
        click: () -> Unit,
    ) {
        parent.addView(
            label("✓", 40, false, false).apply {
                gravity = Gravity.CENTER
                setTextColor(color(R.color.profile_accent))
            },
            LinearLayout.LayoutParams(-1, dp(120)).apply {
                topMargin =
                    dp(60)
            },
        )
        parent.addView(label(title, 23, true, true).apply { gravity = Gravity.CENTER })
        parent.addView(label(detail, 14, false, false).apply { gravity = Gravity.CENTER }.withTop(8))
        parent.addView(button(action, true, click).withTop(16))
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
