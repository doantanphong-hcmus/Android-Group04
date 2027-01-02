package com.tangkinhcac.app.feature.promotion

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A discount code when [code] is set, otherwise a sale on [bookIds]. */
internal data class Promotion(
    val id: String,
    val title: String,
    val discountPercent: Int,
    val startsOn: LocalDate,
    val endsOn: LocalDate,
    val intro: String,
    val appliesTo: String,
    val howToUse: String,
    val vipNote: String,
    val code: String? = null,
    val bookIds: List<String> = emptyList(),
) {
    val daysLeft: Int get() = ChronoUnit.DAYS.between(LocalDate.now(), endsOn).toInt()
}

// shortcut: sample data with dates relative to today, replace when the server has a promotions endpoint.
internal object PromotionMockData {
    private val today = LocalDate.now()

    /** Ending soonest first. */
    val promotions =
        listOf(
            Promotion(
                id = "co-dien-trung-hoa",
                title = "Cổ điển Trung Hoa",
                discountPercent = 20,
                startsOn = today.minusDays(4),
                endsOn = today.plusDays(3),
                intro =
                    "Theo thầy trò Đường Tăng đi thỉnh kinh, xem ba nước tranh hùng, rồi lên Lương Sơn Bạc " +
                        "tụ nghĩa. Ba bộ kinh điển, cùng giảm 20%.",
                appliesTo = "Tây Du Ký, Tam Quốc Diễn Nghĩa và Thủy Hử.",
                howToUse = "Chọn sách rồi mua như bình thường, giá tự giảm khi thanh toán.",
                vipNote = "Giảm 10% trước, rồi giảm tiếp 20%. Sách 100.000đ chỉ còn 72.000đ.",
                bookIds = listOf("tay-du-ky", "tam-quoc-dien-nghia", "thuy-hu"),
            ),
            Promotion(
                id = "doc-gia-moi",
                title = "Chào độc giả mới",
                discountPercent = 15,
                startsOn = today.minusDays(7),
                endsOn = today.plusDays(7),
                intro = "Lần đầu ghé Tàng Kinh Các? Tặng bạn mã giảm 15% cho cuốn sách đầu tiên.",
                appliesTo = "Một cuốn bất kỳ, trong lần mua đầu tiên.",
                howToUse = "Chép mã DOCGIAMOI, rồi dán vào ô mã giảm giá khi thanh toán.",
                vipNote = "Giảm 10% trước, rồi giảm tiếp 15%. Sách 100.000đ chỉ còn 76.500đ.",
                code = "DOCGIAMOI",
            ),
            Promotion(
                id = "truyen-xua-han-quoc",
                title = "Chuyện xưa xứ Hàn",
                discountPercent = 30,
                startsOn = today.minusDays(2),
                endsOn = today.plusDays(12),
                intro = "Một người hùng cướp của nhà giàu chia cho dân nghèo, và những chuyện kỳ ảo bên núi Kim Ngao.",
                appliesTo = "Hồng Cát Đồng Truyện và Kim Ngao Tân Thoại.",
                howToUse = "Chọn sách rồi mua như bình thường, giá tự giảm khi thanh toán.",
                vipNote = "Giảm 10% trước, rồi giảm tiếp 30%. Sách 100.000đ chỉ còn 63.000đ.",
                bookIds = listOf("hong-cat-dong-truyen", "kim-ngao-tan-thoai"),
            ),
        )
}
