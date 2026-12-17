package com.tangkinhcac.app.feature.library

import android.view.View
import android.widget.ScrollView
import android.widget.TextView

internal fun TextView.visibleCharacterOffset(scroll: ScrollView): Int {
    val textLayout = layout ?: return 0
    val top = top + (parent as View).top + totalPaddingTop
    val y = (scroll.scrollY + scroll.paddingTop - top).coerceAtLeast(0)
    return textLayout.getLineStart(textLayout.getLineForVertical(y))
}

internal fun TextView.scrollToCharacterOffset(
    scroll: ScrollView,
    offset: Int,
) {
    val textLayout = layout ?: return
    val line = textLayout.getLineForOffset(offset.coerceIn(0, length()))
    val top = top + (parent as View).top + totalPaddingTop
    scroll.scrollTo(0, if (offset == 0) 0 else top + textLayout.getLineTop(line) - scroll.paddingTop)
}
