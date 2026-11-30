package com.tangkinhcac.app.feature.profile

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
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.tangkinhcac.app.R
import com.tangkinhcac.app.TangKinhCacApplication
import com.tangkinhcac.app.data.model.UserAccount
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.feature.home.HomeFragment
import com.tangkinhcac.app.feature.library.BookDetailFragment
import com.tangkinhcac.app.feature.library.LibrarySearchCatalog

/** Profile prototype: account and catalog data are live; personal collections and payments are previews. */
class ProfileFragment : Fragment() {
    private lateinit var root: LinearLayout
    private val history = mutableListOf<String>()
    private var screen = "profile"
    private var user: UserAccount? = null
    private var userError = false
    private var language = "Tiếng Việt"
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
        language = savedInstanceState?.getString("profile_language") ?: language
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
        outState.putString("profile_language", language)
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

    private fun render() {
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
                    "Đang chờ xác nhận",
                    "Số dư cập nhật sau khi thanh toán được xác nhận.",
                    "Kiểm tra trạng thái",
                    "failed",
                )
            "success" ->
                result(
                    body,
                    "Nạp thành công",
                    "Số Ngân Lượng vừa nạp đã được cộng vào ví.",
                    "Về Ngân Lượng",
                    "wallet",
                )
            "failed" ->
                result(
                    body,
                    "Nạp chưa thành công",
                    "Số dư ví chưa thay đổi. Kiểm tra lại giao dịch trước khi thử lại.",
                    "Thử lại",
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
                    contentDescription = "Quay lại"
                    setOnClickListener { back() }
                },
                LinearLayout.LayoutParams(dp(40), dp(56)),
            )
        }
        val title =
            when (screen) {
                "profile" -> "Cá nhân"
                "edit" -> "Chỉnh sửa hồ sơ"
                "cover" -> "Đổi ảnh bìa"
                "avatar" -> "Đổi ảnh đại diện"
                "public" -> "Xem hồ sơ công khai"
                "progress" -> "Đọc & nghe tiếp"
                "shelf" -> "Tủ sách của tôi"
                "notes" -> "Ghi chú & đánh dấu"
                "activity" -> "Nhật ký hoạt động"
                "filter" -> "Lọc nhật ký"
                "posts" -> "Bài viết & đánh giá"
                "wallet" -> "Ngân Lượng"
                "topup" -> "Nạp Ngân Lượng"
                "pending" -> "Xác nhận nạp"
                "success", "failed" -> "Kết quả nạp"
                "vip" -> "Hội viên VIP"
                "renew" -> "Gia hạn VIP"
                "vip_history" -> "Lịch sử VIP"
                "unlock" -> "Mở khóa tác phẩm"
                "insufficient" -> "Mua lẻ tác phẩm"
                "settings" -> "Cài đặt"
                "language" -> "Ngôn ngữ"
                "privacy" -> "Quyền riêng tư"
                else -> "Thông báo"
            }
        line.addView(label(title, 27, true, true), LinearLayout.LayoutParams(0, dp(70), 1f))
        if (screen == "profile") {
            line.addView(
                icon(R.drawable.ic_profile_sliders, 25).apply {
                    contentDescription = "Cài đặt"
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
            label(if (userError) "Không tải được hồ sơ" else user?.fullName ?: "Đang tải hồ sơ…", 29, true, true),
        )
        body.addView(label("Thích dã sử và truyện truyền kỳ.", 14, false, false).withTop(4))
        if (userError) body.addView(button("Tải lại hồ sơ", false) { loadUser() }.withTop(10))
        val actions = horizontal()
        actions.addView(button("Chỉnh sửa hồ sơ", true) { open("edit") }, LinearLayout.LayoutParams(0, dp(46), 1f))
        actions.addView(
            button("Xem công khai", false) { open("public") },
            LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                leftMargin =
                    dp(8)
            },
        )
        body.addView(actions.withTop(14))
        val summary = horizontal().apply { background = shape(R.color.profile_panel, 14) }
        summary.addView(
            summaryCell("120 Ngân Lượng", "Số dư minh họa") {
                open("wallet")
            },
            LinearLayout.LayoutParams(0, dp(66), 1f),
        )
        summary.addView(
            summaryCell(
                if (user?.isVip ==
                    true
                ) {
                    "Hội viên VIP"
                } else {
                    "Hội viên thường"
                },
                if (user?.isVip ==
                    true
                ) {
                    "Đang hoạt động"
                } else {
                    "Xem quyền lợi"
                },
            ) { open("vip") },
            LinearLayout.LayoutParams(0, dp(66), 1f),
        )
        body.addView(summary.withTop(18))
        section(body, "Đọc và nghe")
        group(
            body,
            listOf(
                row("Đọc & nghe tiếp", R.drawable.ic_profile_play, "4 tác phẩm") { open("progress") },
                row("Tủ sách của tôi", R.drawable.ic_profile_book) { open("shelf") },
                row("Ghi chú & đánh dấu", R.drawable.ic_profile_bookmark) { open("notes") },
            ),
        )
        section(body, "Cộng đồng")
        group(
            body,
            listOf(
                row("Nhật ký hoạt động", R.drawable.ic_profile_clock) { open("activity") },
                row("Bài viết & đánh giá", R.drawable.ic_profile_article) { open("posts") },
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
            button("Đổi ảnh bìa", false) {
                editingCover = true
                selectedPhoto = null
                open("cover")
            },
            LinearLayout.LayoutParams(0, dp(46), 1f),
        )
        photos.addView(
            button("Đổi ảnh đại diện", false) {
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
        body.addView(label("Ảnh xem trước", 13, false, false))
        body.addView(label("Tên hiển thị", 14, true, false).withTop(18))
        val name = input(user?.fullName.orEmpty(), false)
        body.addView(name)
        body.addView(label("Giới thiệu", 14, true, false).withTop(16))
        val bio = input("Thích dã sử và truyện truyền kỳ.", true)
        body.addView(bio)
        body.addView(
            button("Lưu thay đổi", true) {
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
        body.addView(label("Xem trước ảnh trên hồ sơ.", 14, false, false).withTop(18))
        body.addView(button("Chọn ảnh từ thiết bị", false) { photoPicker.launch("image/*") }.withTop(12))
        body.addView(button("Dùng ảnh này", true) { back() }.withTop(8))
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
        body.addView(label(user?.fullName ?: "Đang tải hồ sơ…", 28, true, true).withTop(10))
        body.addView(label("Thích dã sử và truyện truyền kỳ.", 14, false, false))
        tabs(body, listOf("Bài viết", "Đánh giá"), postTab) {
            postTab = it
            render()
        }
        if (postTab == 0) {
            card(body, "Đọc lại Truyện Kiều", "Một vài ghi chép sau lần đọc thứ hai.")
        } else {
            bookCard(body, "truyen-kieu", "★★★★★  Đọc lại vẫn thấy mới.") { openBook("truyen-kieu") }
        }
    }

    private fun progress(body: LinearLayout) {
        previewNote(body)
        tabs(body, listOf("Đang đọc", "Đang nghe", "Đã hoàn thành"), progressTab) {
            progressTab = it
            render()
        }
        when (progressTab) {
            0 -> {
                bookCard(body, "truyen-kieu", "Chương 4 · 42%", "Đọc tiếp") { openBook("truyen-kieu") }
                bookCard(body, "truyen-ky-man-luc", "Chương 2 · 18%", "Đọc tiếp") { openBook("truyen-ky-man-luc") }
            }
            1 -> {
                bookCard(
                    body,
                    "tam-quoc-dien-nghia",
                    "Hồi 3 · 18:24 / 36:10",
                    "Nghe tiếp",
                ) { openBook("tam-quoc-dien-nghia") }
                bookCard(body, "tay-du-ky", "Hồi 2 · 06:40 / 29:10", "Nghe tiếp") { openBook("tay-du-ky") }
            }
            else ->
                empty(
                    body,
                    "Chưa có tác phẩm hoàn thành",
                    "Sách đọc hoặc nghe xong sẽ xuất hiện ở đây.",
                    "Tiếp tục đọc",
                ) {
                    progressTab =
                        0
                    ; render()
                }
        }
    }

    private fun shelf(body: LinearLayout) {
        previewNote(body)
        tabs(body, listOf("Yêu thích", "Đã mua"), shelfTab) {
            shelfTab = it
            render()
        }
        if (shelfTab == 0) {
            bookCard(body, "truyen-kieu", "", "Đọc tiếp") { openBook("truyen-kieu") }
            bookCard(body, "truyen-ky-man-luc", "", "Mở tác phẩm") { openBook("truyen-ky-man-luc") }
            bookCard(body, "tam-quoc-dien-nghia", "Sách VIP", "Xem quyền truy cập") { open("unlock") }
        } else {
            bookCard(body, "thuy-hu", "Sở hữu vĩnh viễn", "Đọc / Nghe") { openBook("thuy-hu") }
            bookCard(body, "tay-du-ky", "Sở hữu vĩnh viễn", "Đọc / Nghe") { openBook("tay-du-ky") }
            card(body, "Đọc và nghe bất cứ lúc nào", "Các tác phẩm trên vẫn mở được sau khi VIP hết hạn.")
        }
    }

    private fun notes(body: LinearLayout) {
        previewNote(body)
        tabs(body, listOf("Ghi chú", "Đánh dấu"), noteTab) {
            noteTab = it
            render()
        }
        if (noteTab ==
            0
        ) {
            card(
                body,
                "Trăm năm trong cõi người ta",
                "Truyện Kiều · Chương 1\nGhi chú: Câu mở đầu.",
                "Mở vị trí đã lưu",
            ) {
                openBook("truyen-kieu")
            }
        } else {
            card(
                body,
                "Truyện Kiều · Chương 4",
                "Vị trí đã đánh dấu",
                "Mở vị trí đã lưu",
            ) { openBook("truyen-kieu") }
        }
    }

    private fun activity(body: LinearLayout) {
        previewNote(body)
        tabs(body, listOf("Bình luận", "Đã thích", "Đã lưu"), activityTab) {
            activityTab = it
            render()
        }
        body.addView(button("☰  Lọc theo thời gian", false) { open("filter") }.withTop(16))
        if (timeFilter == 2) return
        when (activityTab) {
            0 ->
                card(
                    body,
                    "Đọc lại Truyện Kiều",
                    "28/11/2026 · Bình luận\nTôi cũng thích đoạn này.",
                    "Đến bình luận",
                ) {
                    open("posts")
                }
            1 -> card(body, "Bàn về Thủy Hử", "27/11/2026 · Đã thích", "Mở bài viết") { open("posts") }
            else -> card(body, "Đọc lại Truyện Kiều", "26/11/2026 · Đã lưu", "Mở bài viết") { open("posts") }
        }
    }

    private fun filter(body: LinearLayout) {
        section(body, "Khoảng thời gian")
        listOf("Tất cả hoạt động", "30 ngày gần đây", "Hôm nay").forEachIndexed { index, text ->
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
        tabs(body, listOf("Bài viết", "Đánh giá"), postTab) {
            postTab = it
            render()
        }
        if (postTab == 0) {
            card(body, "Đọc lại Truyện Kiều", "Đã đăng · 28/11/2026\nMột vài ghi chép sau lần đọc thứ hai.")
            card(body, "Một lần đọc Thủy Hử", "Chờ duyệt\nBài vừa gửi sẽ xuất hiện trên hồ sơ sau khi được duyệt.")
            card(
                body,
                "Nhân vật trong Tây Du Ký",
                "Cần sửa\nĐiều chỉnh phần trích dẫn trước khi gửi lại.",
                "Xem lý do",
            ) {
                open("posts")
            }
        } else {
            bookCard(body, "truyen-kieu", "★★★★★  Đọc lại vẫn thấy mới.", "Chỉnh sửa") { openBook("truyen-kieu") }
        }
    }

    private fun wallet(body: LinearLayout) {
        previewNote(body)
        card(body, "Số dư hiện tại", "120 Ngân Lượng · dữ liệu minh họa", "Nạp Ngân Lượng") { open("topup") }
        section(body, "Lịch sử giao dịch")
        group(
            body,
            listOf(
                row("Mua Thủy Hử", R.drawable.ic_profile_book, "27/11/2026 · Thành công · −80") { open("unlock") },
                row(
                    "Nạp Ngân Lượng",
                    R.drawable.ic_profile_coins,
                    "25/11/2026 · Thành công · +200",
                ) { open("success") },
                row("Nạp Ngân Lượng", R.drawable.ic_profile_coins, "24/11/2026 · Thất bại · +0") { open("failed") },
            ),
        )
    }

    private fun topup(body: LinearLayout) {
        section(body, "Chọn số lượng")
        listOf(100, 200, 500).forEach { amount ->
            body.addView(
                choice("$amount Ngân Lượng", quantity == amount) {
                    quantity =
                        amount
                    ; render()
                }.withTop(8),
            )
        }
        card(body, "Tạm tính", "${quantity * 200} đ\nGiá minh họa", "Tiếp tục") { open("pending") }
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
                    "×"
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
        if (screen == "pending") body.addView(button("Xem trạng thái thất bại", false) { open("failed") }.withTop(16))
        if (screen == "failed") body.addView(button("Về lịch sử giao dịch", false) { open("wallet") }.withTop(16))
    }

    private fun vip(body: LinearLayout) {
        val active = user?.isVip == true
        card(
            body,
            "Hội viên Tàng Kinh Các",
            if (active) "Đang hoạt động\nQuyền VIP của tài khoản hiện tại" else "Chưa có hội viên VIP",
            "${if (active) "Gia hạn" else "Đăng ký"} VIP",
        ) {
            open("renew")
        }
        group(
            body,
            listOf(
                row("Lịch sử đăng ký", R.drawable.ic_profile_clock) { open("vip_history") },
                row("Xem sách đã mua", R.drawable.ic_profile_book) {
                    shelfTab = 1
                    open("shelf")
                },
            ),
        )
        section(body, "Quyền truy cập")
        card(body, "Sách mua lẻ vẫn thuộc về bạn", "Mở tủ sách Đã mua để đọc và nghe các tác phẩm đã sở hữu.")
    }

    private fun renew(body: LinearLayout) {
        section(body, "Chọn thời hạn")
        listOf(1, 3).forEach { months ->
            body.addView(
                choice("$months tháng", vipMonths == months) {
                    vipMonths = months
                    render()
                }.withTop(8),
            )
        }
        card(
            body,
            "Giá chưa chốt",
            "Thời hạn minh họa cho tài khoản còn VIP.",
            "Xem xác nhận gia hạn",
        ) { open("pending") }
    }

    private fun vipHistory(body: LinearLayout) {
        previewNote(body)
        card(body, "20/11/2026 – 20/12/2026", "Hội viên 1 tháng\nĐang hoạt động · dữ liệu minh họa")
        card(body, "20/10/2026 – 20/11/2026", "Hội viên 1 tháng\nĐã hết hạn · dữ liệu minh họa")
    }

    private fun unlock(body: LinearLayout) {
        bookCard(body, "tam-quoc-dien-nghia", "Sách VIP") { openBook("tam-quoc-dien-nghia") }
        body.addView(
            choice("Mua lẻ bằng Ngân Lượng\nĐọc và nghe vĩnh viễn · 160 Ngân Lượng", !unlockWithVip) {
                unlockWithVip =
                    false
                ; render()
            }.withTop(12),
        )
        body.addView(
            choice("Dùng hội viên VIP\nĐọc và nghe trong thời hạn hội viên", unlockWithVip) {
                unlockWithVip =
                    true
                ; render()
            }.withTop(8),
        )
        body.addView(
            button(if (unlockWithVip) "Tiếp tục với VIP" else "Tiếp tục mua lẻ", true) {
                if (unlockWithVip) open("vip") else open("insufficient")
            }.withTop(10),
        )
    }

    private fun insufficient(body: LinearLayout) {
        bookCard(body, "tam-quoc-dien-nghia", "") { openBook("tam-quoc-dien-nghia") }
        card(body, "Thiếu 40 Ngân Lượng", "Giá sách 160 · Số dư minh họa 120. Tác phẩm chưa được mở khóa.")
        body.addView(button("Nạp thêm Ngân Lượng", true) { open("topup") }.withTop(12))
        body.addView(button("Xem hội viên VIP", false) { open("vip") }.withTop(8))
    }

    private fun settings(body: LinearLayout) {
        section(body, "Tùy chọn")
        group(
            body,
            listOf(
                row("Ngôn ngữ", R.drawable.ic_profile_globe, language) {
                    selectedLanguage = language
                    open("language")
                },
                row("Thông báo", R.drawable.ic_profile_bell) { open("notifications") },
                row("Quyền riêng tư", R.drawable.ic_profile_shield) { open("privacy") },
            ),
        )
        section(body, "Tài khoản")
        group(body, listOf(row("Đăng xuất", R.drawable.ic_profile_logout) { confirmLogout() }))
    }

    private fun language(body: LinearLayout) {
        languageOptions.forEach { option ->
            val selected = selectedLanguage == option.name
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
                        selectedLanguage = option.name
                        render()
                    }
                }
            row.addView(label(option.name, 15, true, false), LinearLayout.LayoutParams(0, dp(38), 1f))
            row.addView(
                ImageView(requireContext()).apply {
                    setImageResource(option.flag)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = option.name
                },
                LinearLayout.LayoutParams(dp(38), dp(26)),
            )
            body.addView(row, LinearLayout.LayoutParams(-1, dp(60)).apply { topMargin = dp(8) })
        }
        body.addView(
            button("Áp dụng", true) {
                if (selectedLanguage != language) confirmLanguageChange()
            }.withTop(12),
        )
    }

    private fun confirmLanguageChange() {
        val option = languageOptions.first { it.name == selectedLanguage }
        com.google.android.material.bottomsheet.BottomSheetDialog(requireContext()).apply {
            val content =
                vertical().apply {
                    setPadding(dp(20), dp(24), dp(20), dp(28))
                    background = shape(R.color.profile_surface, 20)
                }
            content.addView(label(option.confirmation, 20, true, true))
            val actions = horizontal()
            actions.addView(button(option.back, false) { dismiss() }, LinearLayout.LayoutParams(0, dp(48), 1f))
            actions.addView(
                button(option.confirm, true) {
                    language = option.name
                    dismiss()
                    back()
                },
                LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(8) },
            )
            content.addView(actions.withTop(20))
            setContentView(content)
            show()
        }
    }

    private data class LanguageOption(
        val name: String,
        val flag: Int,
        val confirmation: String,
        val confirm: String,
        val back: String,
    )

    private val languageOptions =
        listOf(
            LanguageOption(
                "Tiếng Việt",
                R.drawable.ic_profile_flag_vietnam,
                "Bạn có chắc muốn thay đổi ngôn ngữ thành tiếng Việt không?",
                "Xác nhận",
                "Quay lại",
            ),
            LanguageOption("Tiếng Trung", R.drawable.ic_profile_flag_china, "您确定要将语言更改为中文吗？", "确认", "返回"),
            LanguageOption("Tiếng Hàn", R.drawable.ic_profile_flag_korea, "언어를 한국어로 변경하시겠습니까?", "확인", "돌아가기"),
            LanguageOption("Tiếng Nhật", R.drawable.ic_profile_flag_japan, "言語を日本語に変更してもよろしいですか？", "確認", "戻る"),
        )

    private fun privacy(body: LinearLayout) {
        card(body, "Thông tin công khai", "Ảnh bìa, ảnh đại diện, tên, giới thiệu, bài đã duyệt và đánh giá.")
        card(body, "Chỉ mình bạn thấy", "Số dư, hội viên, sách đã mua, tiến độ, ghi chú và nhật ký hoạt động.")
        body.addView(button("Xem hồ sơ công khai", true) { open("public") }.withTop(12))
    }

    private fun notifications(body: LinearLayout) {
        card(body, "Thông báo", "Cài đặt thông báo sẽ được bổ sung khi dịch vụ tương ứng sẵn sàng.")
    }

    private fun confirmLogout() {
        com.google.android.material.bottomsheet.BottomSheetDialog(requireContext()).apply {
            val content =
                LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20), dp(24), dp(20), dp(28))
                    background = shape(R.color.profile_surface, 20)
                }
            content.addView(label("Đăng xuất?", 25, true, true))
            content.addView(label("Bạn sẽ quay về màn hình đăng nhập.", 14, false, false).withTop(8))
            val actions = horizontal()
            actions.addView(button("Ở lại", false) { dismiss() }, LinearLayout.LayoutParams(0, dp(48), 1f))
            actions.addView(
                button("Đăng xuất", true) {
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
        parent.addView(label("Dữ liệu minh họa", 12, false, false))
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
        val book = LibrarySearchCatalog.books.firstOrNull { it.id == id } ?: return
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
