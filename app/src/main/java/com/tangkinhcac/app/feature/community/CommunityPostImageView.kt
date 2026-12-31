package com.tangkinhcac.app.feature.community

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import com.google.android.material.imageview.ShapeableImageView
import com.tangkinhcac.app.R

internal class CommunityPostImageView(
    context: Context,
) : ShapeableImageView(context) {
    private var imageWidth = 0
    private var imageHeight = 0

    init {
        scaleType = ScaleType.FIT_CENTER
        val radius = 16 * resources.displayMetrics.density
        shapeAppearanceModel = shapeAppearanceModel.toBuilder().setAllCornerSizes(radius).build()
        background =
            GradientDrawable().apply {
                setColor(ContextCompat.getColor(context, R.color.profile_panel))
                cornerRadius = radius
            }
        clipToOutline = true
    }

    override fun setImageBitmap(bitmap: Bitmap?) {
        imageWidth = bitmap?.width ?: 0
        imageHeight = bitmap?.height ?: 0
        super.setImageBitmap(bitmap)
        requestLayout()
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height =
            CommunityImageSize.height(
                width,
                imageWidth,
                imageHeight,
                (420 * resources.displayMetrics.density).toInt(),
            )
        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(resolveSize(height, heightMeasureSpec), MeasureSpec.EXACTLY),
        )
    }
}
