/**
 * View 関連のユーティリティ
 * core 分割時に TpUtils.kt から移動した（パッケージは従来どおり io.github.toyota32k.lib.player.common）。
 */
@file:Suppress("unused")

package io.github.toyota32k.lib.player.common

import android.content.Context
import android.content.ContextWrapper
import android.util.Size
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.FragmentActivity

fun View.measureAndGetSize() :Size {
    this.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
    return Size(this.measuredWidth, this.measuredHeight)
}

fun View.setMargin(left:Int, top:Int, right:Int, bottom:Int) {
    val p = layoutParams as? ViewGroup.MarginLayoutParams
    if(null!=p) {
        p.setMargins(left, top, right, bottom)
        layoutParams = p
    }
}

fun View.getActivity(): FragmentActivity? {
    return context.getActivity()
}

fun Context.getActivity():FragmentActivity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is FragmentActivity) {
            return ctx
        }
        ctx = ctx.baseContext
    }
    return null
}
