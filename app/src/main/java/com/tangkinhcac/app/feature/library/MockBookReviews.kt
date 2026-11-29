package com.tangkinhcac.app.feature.library

import androidx.annotation.StringRes
import com.tangkinhcac.app.R

// shortcut: reader comments are local samples until the backend exposes reviews.
internal object MockBookReviews {
    private val comments =
        mapOf(
            "tay-du-ky" to (R.string.review_tay_du_ky_one to R.string.review_tay_du_ky_two),
            "kim-ngao-tan-thoai" to (R.string.review_kim_ngao_one to R.string.review_kim_ngao_two),
            "truyen-ky-man-luc" to (R.string.review_truyen_ky_one to R.string.review_truyen_ky_two),
            "truyen-kieu" to
                (R.string.book_detail_mock_review_one_comment to R.string.book_detail_mock_review_two_comment),
            "hoang-le-nhat-thong-chi" to (R.string.review_hoang_le_one to R.string.review_hoang_le_two),
            "tam-quoc-dien-nghia" to (R.string.review_tam_quoc_one to R.string.review_tam_quoc_two),
            "thuy-hu" to (R.string.review_thuy_hu_one to R.string.review_thuy_hu_two),
            "hong-cat-dong-truyen" to (R.string.review_hong_cat_dong_one to R.string.review_hong_cat_dong_two),
        )

    @StringRes
    fun first(bookId: String): Int = requireNotNull(comments[bookId]).first

    @StringRes
    fun second(bookId: String): Int = requireNotNull(comments[bookId]).second
}
