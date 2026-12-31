package com.tangkinhcac.app.feature.community

import kotlin.math.roundToInt

internal object CommunityImageSize {
    fun height(
        width: Int,
        imageWidth: Int,
        imageHeight: Int,
        maxHeight: Int,
    ): Int {
        if (width <= 0) return 0
        val maximum = minOf((width * 1.4).roundToInt(), maxHeight.coerceAtLeast(1))
        val minimum = minOf((width / 3).coerceAtLeast(1), maximum)
        val natural =
            if (imageWidth > 0 && imageHeight > 0) {
                width.toDouble() * imageHeight / imageWidth
            } else {
                width * 0.75
            }
        return natural.roundToInt().coerceIn(minimum, maximum)
    }
}
