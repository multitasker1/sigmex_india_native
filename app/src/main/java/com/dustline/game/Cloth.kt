package com.dustline.game

import android.content.Context

/** Id of equipped store overlay metadata (kept for account store compatibility). */
object Wear { @Volatile var id: String? = null; @Volatile var pants: String? = null }

class WearCfg(val chId: String, val hide: IntArray, val cut: Map<Int, String>, val w: FloatArray, val tt: Float, val skin: Int, val pantsHide: IntArray = intArrayOf())

object Cloth {
    // 11 GLB character models carry full built-in outfits, so survivor-era mesh cutting is empty.
    val CFG: Map<String, WearCfg> = emptyMap()
}

class ClothRenderer(@Suppress("UNUSED_PARAMETER") private val ctx: Context) {
    fun init() {}
    fun has(@Suppress("UNUSED_PARAMETER") id: String?): Boolean = false
    fun draw(
        @Suppress("UNUSED_PARAMETER") wearId: String?,
        @Suppress("UNUSED_PARAMETER") pantsId: String?,
        @Suppress("UNUSED_PARAMETER") fileId: String,
        @Suppress("UNUSED_PARAMETER") bones: FloatArray,
        @Suppress("UNUSED_PARAMETER") vp: FloatArray,
        @Suppress("UNUSED_PARAMETER") model: FloatArray,
        @Suppress("UNUSED_PARAMETER") ex: Float,
        @Suppress("UNUSED_PARAMETER") ey: Float,
        @Suppress("UNUSED_PARAMETER") ez: Float,
        @Suppress("UNUSED_PARAMETER") fog: Float
    ) {}
}
