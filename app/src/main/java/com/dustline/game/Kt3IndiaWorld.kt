@file:Suppress("unused", "MemberVisibilityCanBePrivate")
package com.dustline.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

// ---- IndiaGeography ----


data class StateDef(
    val name: String,
    val lon: Float,
    val lat: Float,
    val radiusDeg: Float,
    val labelScale: Float
)

data class GeoLabel(
    val text: String,
    val worldX: Float,
    val worldY: Float,
    val worldZ: Float,
    val isLandmark: Boolean = false,
    val landmarkId: String? = null
)

data class LandmarkMeta(
    val id: String,
    val hindiName: String,
    val englishName: String,
    val stateName: String,
    val lon: Float,
    val lat: Float,
    val scale: Float,
    val hx: Float,
    val hz: Float,
    val dx: Float = 0f,
    val dz: Float = 0f,
    val rotSteps: Int = 0,
    val minSd: Float = 0f
)

data class AabbBlocker(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
    val minZ: Float,
    val maxZ: Float
)

object IndiaGeography {
    const val SC = 50f
    const val LON_C = 82f
    const val LAT_C = 22f

    fun lonLatToXZ(lon: Float, lat: Float): FloatArray =
        floatArrayOf((lon - LON_C) * SC, (LAT_C - lat) * SC)

    fun hash(i: Int, j: Int, s: Int): Float {
        var h = i * 374761393 + j * 668265263 + s * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h.toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
    }

    fun vnoise(x: Float, z: Float, s: Int): Float {
        val i = kotlin.math.floor(x).toInt()
        val j = kotlin.math.floor(z).toInt()
        val fx = x - i
        val fz = z - j
        val u = fx * fx * (3f - 2f * fx)
        val v = fz * fz * (3f - 2f * fz)
        return (hash(i, j, s) * (1f - u) + hash(i + 1, j, s) * u) * (1f - v) +
            (hash(i, j + 1, s) * (1f - u) + hash(i + 1, j + 1, s) * u) * v
    }

    fun fbm(x: Float, z: Float, s: Int): Float =
        vnoise(x, z, s) * 0.55f + vnoise(x * 2.1f, z * 2.1f, s + 1) * 0.28f + vnoise(x * 4.3f, z * 4.3f, s + 2) * 0.17f

    fun sst(a: Float, b: Float, x: Float): Float {
        var t = (x - a) / (b - a)
        if (t < 0f) t = 0f
        if (t > 1f) t = 1f
        return t * t * (3f - 2f * t)
    }

    val COAST = listOf(
        68.2f to 23.7f, 68.7f to 23.2f, 69.4f to 22.85f, 70.2f to 22.95f, 70.6f to 22.95f, 70.1f to 22.4f,
        69.4f to 22.4f, 69.05f to 22.35f, 69.1f to 22.2f, 69.6f to 21.6f, 70.4f to 20.9f, 71.0f to 20.7f,
        71.8f to 20.9f, 72.2f to 21.4f, 72.3f to 21.8f, 72.6f to 22.2f, 72.7f to 21.5f, 72.65f to 21.1f,
        72.75f to 20.2f, 72.8f to 19.0f, 73.0f to 18.0f, 73.4f to 16.6f, 73.8f to 15.4f, 74.2f to 14.5f,
        74.6f to 13.4f, 74.85f to 12.9f, 75.4f to 11.9f, 75.9f to 11.2f, 76.3f to 9.95f, 76.5f to 9.2f,
        76.9f to 8.4f, 77.55f to 8.08f, 78.2f to 8.8f, 79.0f to 9.2f, 79.3f to 9.3f, 79.1f to 9.9f,
        79.9f to 10.3f, 79.85f to 10.75f, 79.85f to 11.4f, 80.2f to 12.5f, 80.3f to 13.1f, 80.1f to 14.3f,
        80.1f to 15.5f, 81.0f to 16.0f, 82.3f to 16.7f, 83.3f to 17.7f, 84.8f to 19.1f, 85.8f to 19.8f,
        86.7f to 20.3f, 87.0f to 20.8f, 87.5f to 21.5f, 88.2f to 21.6f, 88.9f to 21.7f
    )

    val BORDER = listOf(
        88.95f to 21.8f, 89.05f to 22.3f, 88.85f to 23.0f, 88.45f to 23.6f, 88.15f to 24.3f, 88.05f to 25.0f,
        88.4f to 25.6f, 88.3f to 26.2f, 88.9f to 26.3f, 89.5f to 26.1f, 89.85f to 25.9f, 90.2f to 25.3f,
        91.0f to 25.15f, 91.9f to 25.2f, 92.15f to 24.9f, 92.4f to 24.4f, 91.9f to 24.25f, 91.5f to 24.1f,
        91.25f to 23.6f, 91.2f to 23.0f, 91.5f to 23.0f, 91.9f to 23.3f, 92.2f to 23.7f, 92.3f to 23.0f,
        92.4f to 22.4f, 92.5f to 22.0f, 93.1f to 21.95f, 93.2f to 22.7f, 93.4f to 23.3f, 93.4f to 24.0f,
        94.1f to 24.3f, 94.4f to 24.9f, 94.6f to 25.2f, 95.1f to 25.5f, 95.3f to 26.0f, 95.55f to 26.6f,
        96.0f to 27.2f, 96.5f to 27.3f, 97.1f to 27.8f, 97.4f to 28.2f, 96.9f to 28.4f, 96.4f to 28.4f,
        96.0f to 29.0f, 95.6f to 29.3f, 95.0f to 29.3f, 94.1f to 29.2f, 93.3f to 28.65f, 92.6f to 28.2f,
        91.9f to 27.95f, 91.65f to 27.8f, 92.05f to 27.5f, 92.05f to 26.9f, 91.0f to 26.8f, 90.0f to 26.75f,
        89.1f to 26.8f, 88.9f to 27.3f, 88.95f to 28.1f, 88.5f to 28.1f, 88.05f to 27.9f, 88.1f to 27.1f,
        88.2f to 26.45f, 87.5f to 26.4f, 86.6f to 26.45f, 85.6f to 26.75f, 84.7f to 27.0f, 83.9f to 27.35f,
        83.0f to 27.4f, 82.1f to 27.75f, 81.4f to 28.2f, 80.6f to 28.7f, 80.1f to 28.85f, 80.2f to 29.5f,
        80.6f to 29.95f, 81.0f to 30.2f, 80.2f to 30.75f, 79.6f to 31.0f, 79.0f to 31.3f, 78.7f to 31.5f,
        78.7f to 32.1f, 78.85f to 32.16f, 79.01f to 32.25f, 79.27f to 32.23f, 79.65f to 32.40f, 79.72f to 32.49f,
        79.65f to 32.76f, 79.70f to 33.06f, 79.34f to 33.33f, 79.30f to 33.41f, 79.32f to 33.72f, 79.44f to 33.85f,
        79.65f to 33.94f, 79.82f to 34.38f, 80.03f to 34.53f, 80.18f to 34.75f, 80.37f to 35.32f, 80.29f to 35.56f,
        79.61f to 35.89f, 79.27f to 35.94f, 78.82f to 35.78f, 78.28f to 35.50f, 77.90f to 35.48f, 77.42f to 35.76f,
        77.14f to 36.13f, 76.90f to 36.33f, 76.33f to 36.59f, 76.12f to 36.81f, 76.02f to 37.08f, 75.17f to 37.08f,
        75.07f to 36.92f, 74.79f to 36.75f, 73.98f to 36.68f, 73.89f to 36.51f, 73.55f to 36.29f, 73.46f to 36.16f,
        73.44f to 36.00f, 73.51f to 35.87f, 73.91f to 35.80f, 74.08f to 35.56f, 74.41f to 35.45f, 74.55f to 35.21f,
        74.74f to 35.04f, 74.72f to 34.86f, 74.34f to 34.53f, 74.24f to 34.51f, 74.19f to 34.40f, 74.27f to 33.83f,
        74.27f to 33.24f, 74.36f to 33.04f, 74.57f to 32.89f, 74.3f to 32.6f, 74.6f to 32.5f, 74.7f to 32.0f,
        74.55f to 31.6f, 74.3f to 31.2f, 74.0f to 30.5f, 73.9f to 29.95f, 73.4f to 29.9f, 72.8f to 29.0f,
        72.2f to 28.5f, 71.9f to 27.9f, 70.9f to 27.6f, 70.3f to 26.6f, 70.1f to 25.8f, 70.0f to 25.0f,
        69.5f to 24.4f, 68.9f to 24.3f, 68.4f to 23.9f
    )

    val INDIA_POLY = COAST + BORDER

    private fun isl(x: Float, y: Float, rx0: Float, ry0: Float, sd: Int, rot: Float = 0f): List<Pair<Float, Float>> {
        val rx = max(rx0, 0.1f)
        val ry = max(ry0, 0.1f)
        val c = cos(rot)
        val s = sin(rot)
        return (0 until 12).map { i ->
            val t = i / 12f * (2f * PI.toFloat())
            val k = 0.78f + 0.42f * hash(i, sd, 77)
            val px = cos(t) * rx * k
            val py = sin(t) * ry * k
            (x + px * c - py * s) to (y + px * s + py * c)
        }
    }

    val ISL_IND: List<List<Pair<Float, Float>>> = listOf(
        isl(92.95f, 13.25f, .13f, .32f, 1, .15f), isl(92.85f, 12.62f, .12f, .34f, 2, .1f),
        isl(92.72f, 11.85f, .1f, .3f, 3, .1f), isl(92.77f, 12.12f, .1f, .1f, 4),
        isl(92.72f, 12.95f, .1f, .14f, 5), isl(92.78f, 13.65f, .1f, .12f, 6),
        isl(92.98f, 11.97f, .1f, .1f, 7), isl(93.03f, 11.83f, .1f, .1f, 8),
        isl(93.05f, 12.2f, .1f, .1f, 9), isl(93.0f, 12.05f, .1f, .1f, 10),
        isl(92.55f, 10.7f, .12f, .22f, 11), isl(92.55f, 11.45f, .1f, .1f, 12),
        isl(92.65f, 11.5f, .1f, .1f, 13), isl(94.27f, 13.43f, .1f, .1f, 14),
        isl(93.86f, 12.28f, .1f, .1f, 15), isl(93.4f, 12.05f, .1f, .1f, 16),
        isl(92.78f, 9.17f, .1f, .12f, 20), isl(92.72f, 8.45f, .1f, .1f, 21),
        isl(93.08f, 8.3f, .1f, .1f, 22), isl(93.35f, 8.05f, .11f, .14f, 23),
        isl(93.53f, 8.03f, .1f, .1f, 24), isl(93.5f, 7.95f, .1f, .1f, 25),
        isl(93.5f, 8.1f, .1f, .1f, 26), isl(93.7f, 7.35f, .1f, .15f, 27),
        isl(93.85f, 7.0f, .17f, .32f, 28, .2f), isl(93.72f, 7.2f, .1f, .1f, 29),
        isl(93.95f, 6.85f, .1f, .1f, 30),
        isl(73.03f, 8.28f, .1f, .14f, 40), isl(72.63f, 10.57f, .1f, .12f, 41),
        isl(72.19f, 10.86f, .1f, .12f, 42), isl(72.29f, 10.95f, .1f, .1f, 43),
        isl(72.78f, 11.22f, .1f, .15f, 44), isl(72.73f, 11.12f, .1f, .1f, 45),
        isl(73.68f, 10.82f, .1f, .12f, 46), isl(73.65f, 10.08f, .1f, .12f, 47),
        isl(73.0f, 11.48f, .1f, .1f, 48), isl(72.7f, 11.7f, .1f, .1f, 49),
        isl(72.18f, 11.6f, .1f, .1f, 50), isl(72.3f, 10.0f, .1f, .12f, 51),
        isl(72.15f, 10.0f, .1f, .1f, 52),
        isl(71.0f, 20.67f, .1f, .1f, 60), isl(69.1f, 22.45f, .1f, .1f, 61),
        isl(72.93f, 18.96f, .1f, .1f, 62), isl(74.33f, 14.02f, .1f, .1f, 63),
        isl(74.67f, 13.38f, .1f, .1f, 64), isl(80.2f, 13.78f, .1f, .18f, 65),
        isl(88.1f, 21.68f, .12f, .12f, 66), isl(87.0f, 20.76f, .1f, .1f, 67),
        isl(79.2f, 9.28f, .17f, .1f, 68, .1f), isl(79.4f, 9.23f, .1f, .1f, 69),
        isl(79.5f, 9.2f, .1f, .1f, 70)
    )

    val ISL_NEI: List<List<Pair<Float, Float>>> = buildList {
        add(
            listOf(
                79.85f to 9.0f, 79.95f to 9.5f, 80.25f to 9.83f, 80.55f to 9.7f, 80.9f to 9.5f,
                81.25f to 9.0f, 81.2f to 8.55f, 81.55f to 8.2f, 81.85f to 7.7f, 81.75f to 7.0f,
                81.65f to 6.5f, 81.3f to 6.15f, 80.8f to 5.95f, 80.55f to 5.95f, 80.2f to 6.05f,
                79.9f to 6.9f, 79.85f to 7.5f, 79.75f to 8.2f, 79.85f to 8.7f
            )
        )
        val atolls = listOf(
            floatArrayOf(79.62f, 9.17f, .1f, .1f), floatArrayOf(79.72f, 9.14f, .1f, .1f),
            floatArrayOf(79.8f, 9.1f, .1f, .1f), floatArrayOf(79.9f, 9.0f, .14f, .1f),
            floatArrayOf(79.52f, 9.39f, .1f, .1f), floatArrayOf(79.68f, 9.52f, .11f, .1f),
            floatArrayOf(79.77f, 9.6f, .1f, .1f), floatArrayOf(79.82f, 9.65f, .1f, .1f),
            floatArrayOf(79.7f, 9.78f, .1f, .1f), floatArrayOf(79.58f, 9.88f, .1f, .1f),
            floatArrayOf(79.95f, 9.9f, .1f, .1f), floatArrayOf(80.1f, 9.95f, .1f, .1f),
            floatArrayOf(81.2f, 8.72f, .1f, .1f), floatArrayOf(81.7f, 7.7f, .1f, .1f),
            floatArrayOf(79.78f, 8.5f, .1f, .1f), floatArrayOf(79.7f, 8.0f, .1f, .1f),
            floatArrayOf(81.9f, 6.2f, .1f, .1f),
            floatArrayOf(73.0f, 6.9f, .12f, .25f), floatArrayOf(72.95f, 5.9f, .12f, .2f),
            floatArrayOf(73.45f, 5.1f, .1f, .15f), floatArrayOf(73.5f, 4.2f, .1f, .14f),
            floatArrayOf(72.85f, 3.85f, .12f, .18f), floatArrayOf(72.95f, 3.2f, .1f, .15f),
            floatArrayOf(73.1f, 2.2f, .1f, .2f), floatArrayOf(73.4f, 1.7f, .1f, .14f),
            floatArrayOf(73.35f, 3.7f, .1f, .1f), floatArrayOf(73.1f, 4.7f, .1f, .1f),
            floatArrayOf(72.9f, 4.6f, .1f, .1f), floatArrayOf(73.5f, 3.0f, .1f, .1f),
            floatArrayOf(73.0f, 1.2f, .1f, .1f)
        )
        atolls.forEachIndexed { idx, c -> add(isl(c[0], c[1], c[2], c[3], 100 + idx, .1f)) }
    }

    val STATES = listOf(
        StateDef("Jammu & Kashmir", 75.0f, 33.6f, 1.6f, 14f),
        StateDef("Ladakh", 77.8f, 34.2f, 2.2f, 14f),
        StateDef("Himachal Pradesh", 77.3f, 31.9f, 1.0f, 10f),
        StateDef("Punjab", 75.4f, 31.0f, .8f, 9f),
        StateDef("Haryana", 76.2f, 29.2f, .7f, 9f),
        StateDef("Delhi", 77.15f, 28.62f, .12f, 5f),
        StateDef("Chandigarh", 76.78f, 30.73f, .08f, 4f),
        StateDef("Uttarakhand", 79.2f, 30.1f, .9f, 9f),
        StateDef("Rajasthan", 74.0f, 26.6f, 3.0f, 16f),
        StateDef("Uttar Pradesh", 80.8f, 26.9f, 2.4f, 14f),
        StateDef("Bihar", 85.7f, 25.8f, 1.2f, 10f),
        StateDef("Sikkim", 88.5f, 27.55f, .35f, 6f),
        StateDef("Arunachal Pradesh", 94.5f, 28.0f, 1.6f, 11f),
        StateDef("Nagaland", 94.4f, 26.0f, .35f, 6f),
        StateDef("Manipur", 93.9f, 24.8f, .45f, 7f),
        StateDef("Mizoram", 92.8f, 23.3f, .45f, 7f),
        StateDef("Tripura", 91.7f, 23.8f, .4f, 6f),
        StateDef("Meghalaya", 91.3f, 25.5f, .55f, 7f),
        StateDef("Assam", 92.8f, 26.2f, 1.2f, 10f),
        StateDef("West Bengal", 87.9f, 23.8f, 1.2f, 11f),
        StateDef("Jharkhand", 85.5f, 23.5f, 1.1f, 10f),
        StateDef("Odisha", 84.4f, 20.5f, 1.8f, 11f),
        StateDef("Chhattisgarh", 82.0f, 21.6f, 1.6f, 11f),
        StateDef("Madhya Pradesh", 78.3f, 23.6f, 3.0f, 15f),
        StateDef("Gujarat", 71.6f, 22.6f, 2.2f, 13f),
        StateDef("Maharashtra", 76.0f, 19.4f, 2.8f, 14f),
        StateDef("Goa", 74.05f, 15.4f, .18f, 5f),
        StateDef("Karnataka", 76.1f, 14.8f, 2.1f, 12f),
        StateDef("Telangana", 79.1f, 17.9f, 1.2f, 10f),
        StateDef("Andhra Pradesh", 79.6f, 15.6f, 1.9f, 11f),
        StateDef("Tamil Nadu", 78.4f, 11.0f, 1.7f, 11f),
        StateDef("Kerala", 76.5f, 10.3f, .9f, 9f),
        StateDef("Puducherry", 79.83f, 11.93f, .1f, 4f),
        StateDef("Dadra Nagar Haveli & Daman Diu", 73.0f, 20.2f, .15f, 4f),
        StateDef("Andaman & Nicobar", 92.8f, 11.8f, .3f, 6f),
        StateDef("Lakshadweep", 72.2f, 10.5f, .2f, 4f)
    )

    val SEEDCAP = mapOf(
        "Delhi" to 0.2f,
        "Chandigarh" to 0.07f,
        "Goa" to 0.28f,
        "Sikkim" to 0.55f,
        "Puducherry" to 0.2f,
        "Dadra Nagar Haveli & Daman Diu" to 0.18f
    )

    val SEEDS: Map<String, List<Pair<Float, Float>>> = mapOf(
        "Jammu & Kashmir" to listOf(73.4f to 34.4f, 73.6f to 33.2f, 74.8f to 34.2f, 74.5f to 34.6f, 74.5f to 33.0f, 73.8f to 33.8f, 75.8f to 33.3f, 75.5f to 32.75f, 75.0f to 33.5f),
        "Ladakh" to listOf(76.8f to 36.2f, 79.7f to 34.2f, 77.0f to 34.4f, 77.6f to 33.3f, 78.6f to 33.6f, 75.6f to 35.4f, 74.2f to 35.8f, 74.9f to 35.3f, 79.4f to 35.1f, 78.0f to 35.4f, 76.2f to 34.6f, 76.9f to 33.5f, 78.4f to 32.9f),
        "Himachal Pradesh" to listOf(76.9f to 31.7f, 77.15f to 31.1f, 77.1f to 31.95f, 78.4f to 31.6f, 78.1f to 32.2f, 76.9f to 32.7f, 76.1f to 32.6f, 76.4f to 32.1f, 76.25f to 31.5f, 76.8f to 31.3f, 77.4f to 30.8f),
        "Punjab" to listOf(75.4f to 31.9f, 75.7f to 32.2f, 74.9f to 31.2f, 75.7f to 30.6f, 74.5f to 30.1f, 76.2f to 30.5f, 75.3f to 30.9f, 75.9f to 31.4f, 74.9f to 30.5f, 74.1f to 30.4f),
        "Haryana" to listOf(76.8f to 30.2f, 77.2f to 30.0f, 75.4f to 29.6f, 76.2f to 29.2f, 76.9f to 29.4f, 76.8f to 28.7f, 76.6f to 28.2f, 77.2f to 28.0f, 76.4f to 29.8f, 76.1f to 28.7f, 75.7f to 29.1f),
        "Delhi" to listOf(77.15f to 28.62f),
        "Chandigarh" to listOf(76.78f to 30.73f),
        "Uttarakhand" to listOf(78.0f to 30.5f, 79.0f to 30.4f, 79.8f to 30.0f, 79.4f to 29.2f, 78.4f to 29.9f, 78.5f to 30.9f, 80.2f to 29.95f, 79.4f to 30.0f),
        "Rajasthan" to listOf(70.9f to 26.9f, 71.4f to 25.6f, 72.6f to 25.0f, 73.0f to 26.3f, 73.3f to 27.9f, 73.9f to 29.4f, 74.6f to 26.5f, 74.6f to 25.3f, 73.7f to 24.6f, 74.4f to 23.7f, 75.8f to 25.2f, 75.8f to 26.9f, 76.6f to 27.6f, 77.2f to 27.1f, 76.4f to 26.0f, 75.4f to 28.0f, 76.2f to 24.6f, 74.5f to 28.3f, 72.0f to 27.9f, 73.5f to 25.8f, 76.7f to 25.1f, 77.9f to 26.7f, 74.0f to 29.0f),
        "Uttar Pradesh" to listOf(77.7f to 29.0f, 77.6f to 29.9f, 77.7f to 29.5f, 78.1f to 29.3f, 78.8f to 28.8f, 79.4f to 28.4f, 79.9f to 28.7f, 77.5f to 28.5f, 77.9f to 28.4f, 78.1f to 27.9f, 77.7f to 27.5f, 78.0f to 27.2f, 79.0f to 26.8f, 79.6f to 27.4f, 79.9f to 27.9f, 80.8f to 27.9f, 81.6f to 27.6f, 81.95f to 27.1f, 80.9f to 26.8f, 80.1f to 27.3f, 80.35f to 26.45f, 80.8f to 25.9f, 81.25f to 26.2f, 82.1f to 26.3f, 82.2f to 26.8f, 82.7f to 27.0f, 83.1f to 27.3f, 83.4f to 26.8f, 83.8f to 26.5f, 83.2f to 26.1f, 84.1f to 25.85f, 83.6f to 25.6f, 82.95f to 25.35f, 82.7f to 25.75f, 81.85f to 25.45f, 81.95f to 25.9f, 80.35f to 25.5f, 80.9f to 25.2f, 82.55f to 25.15f, 83.1f to 24.5f, 78.7f to 25.3f, 79.6f to 26.0f, 78.4f to 24.6f, 79.85f to 25.3f, 80.7f to 27.55f, 83.9f to 26.75f, 83.5f to 27.2f, 83.5f to 25.95f, 79.0f to 27.2f),
        "Bihar" to listOf(85.15f to 25.6f, 85.0f to 24.8f, 85.4f to 26.1f, 87.0f to 25.25f, 87.5f to 25.8f, 85.9f to 26.15f, 84.75f to 25.8f, 84.5f to 26.8f, 85.0f to 26.7f, 85.5f to 26.6f, 86.1f to 26.35f, 86.8f to 26.1f, 87.5f to 26.15f, 87.7f to 26.2f, 86.6f to 25.9f, 86.1f to 25.4f, 85.55f to 24.9f, 84.4f to 24.75f, 84.0f to 24.95f, 83.7f to 25.05f, 84.0f to 25.55f, 86.2f to 24.9f, 86.9f to 24.9f),
        "Sikkim" to listOf(88.5f to 27.6f, 88.5f to 27.3f),
        "Arunachal Pradesh" to listOf(93.6f to 27.3f, 91.9f to 27.6f, 92.4f to 27.6f, 93.0f to 27.5f, 93.8f to 27.8f, 94.7f to 28.15f, 96.1f to 27.9f, 95.8f to 28.8f, 96.0f to 27.5f, 95.3f to 28.1f, 94.9f to 29.2f, 95.5f to 27.0f, 94.2f to 27.9f, 93.6f to 28.2f),
        "Nagaland" to listOf(94.0f to 25.8f, 94.6f to 26.2f, 94.8f to 26.5f, 94.7f to 25.7f, 94.3f to 26.1f),
        "Manipur" to listOf(93.9f to 24.8f, 93.7f to 24.2f, 94.4f to 25.0f, 93.9f to 25.4f, 93.4f to 24.9f, 93.3f to 24.75f),
        "Mizoram" to listOf(92.7f to 23.7f, 92.8f to 22.8f, 93.1f to 23.4f, 92.7f to 24.2f, 92.9f to 22.2f),
        "Tripura" to listOf(91.4f to 23.8f, 91.9f to 24.2f, 91.6f to 23.2f, 92.0f to 23.6f),
        "Meghalaya" to listOf(91.9f to 25.57f, 90.2f to 25.5f, 92.2f to 25.45f, 91.3f to 25.5f, 90.6f to 25.5f, 92.35f to 25.3f, 90.65f to 25.2f, 91.9f to 25.9f),
        "Assam" to listOf(91.75f to 26.15f, 94.9f to 27.4f, 92.8f to 24.8f, 94.2f to 26.8f, 92.8f to 26.7f, 90.0f to 26.0f, 92.7f to 26.3f, 93.4f to 25.9f, 93.0f to 25.4f, 90.6f to 26.15f, 90.3f to 26.4f, 91.0f to 26.4f, 94.0f to 27.1f, 95.45f to 27.4f, 94.6f to 27.0f, 92.4f to 24.85f, 93.95f to 26.5f, 94.5f to 27.4f),
        "West Bengal" to listOf(88.35f to 22.55f, 88.4f to 26.75f, 88.3f to 26.9f, 88.1f to 25.0f, 88.2f to 24.2f, 87.6f to 23.9f, 87.8f to 23.25f, 86.4f to 23.3f, 87.1f to 23.2f, 87.3f to 22.4f, 88.7f to 26.5f, 89.4f to 26.3f, 88.4f to 25.8f, 88.8f to 21.9f, 88.0f to 22.8f, 88.6f to 23.5f, 88.7f to 22.9f, 86.9f to 22.4f, 87.1f to 23.7f, 87.6f to 22.0f),
        "Jharkhand" to listOf(85.3f to 23.35f, 86.45f to 23.8f, 86.2f to 22.8f, 87.25f to 24.25f, 86.7f to 24.5f, 85.35f to 24.0f, 84.1f to 24.0f, 83.8f to 24.2f, 84.6f to 23.1f, 84.5f to 22.6f, 85.8f to 22.55f, 86.1f to 23.65f, 87.8f to 24.6f, 87.65f to 25.2f, 87.2f to 24.8f, 84.5f to 23.75f, 85.3f to 23.05f, 86.3f to 24.2f, 84.8f to 24.0f, 85.6f to 24.45f),
        "Odisha" to listOf(85.8f to 20.3f, 85.8f to 19.8f, 84.8f to 19.3f, 83.97f to 21.5f, 84.4f to 22.1f, 86.9f to 21.5f, 82.7f to 18.9f, 83.2f to 19.9f, 83.4f to 20.7f, 85.6f to 21.6f, 86.6f to 22.0f, 81.95f to 18.2f, 83.4f to 19.2f, 84.2f to 20.4f, 84.9f to 20.8f, 82.5f to 19.2f, 86.3f to 20.85f, 86.4f to 20.4f, 85.1f to 20.1f, 84.1f to 19.0f, 82.55f to 20.8f),
        "Chhattisgarh" to listOf(81.6f to 21.25f, 82.15f to 22.1f, 82.0f to 19.1f, 82.7f to 22.4f, 83.4f to 21.9f, 81.0f to 21.1f, 81.5f to 20.3f, 83.1f to 23.0f, 81.25f to 22.1f, 80.9f to 18.8f, 81.2f to 19.7f, 82.1f to 21.1f, 82.0f to 20.5f, 81.55f to 20.8f, 84.0f to 22.9f, 82.4f to 23.3f, 81.65f to 18.4f, 83.6f to 23.6f),
        "Madhya Pradesh" to listOf(77.4f to 23.25f, 75.9f to 22.7f, 78.2f to 26.3f, 78.8f to 26.55f, 79.95f to 23.2f, 81.3f to 24.5f, 78.75f to 23.8f, 75.8f to 23.2f, 74.9f to 24.5f, 78.9f to 22.1f, 80.2f to 21.9f, 77.9f to 21.95f, 76.35f to 21.8f, 75.6f to 21.85f, 74.6f to 22.8f, 77.5f to 25.45f, 78.4f to 25.85f, 81.9f to 24.35f, 80.8f to 24.6f, 77.7f to 22.75f, 79.6f to 24.9f, 75.3f to 22.6f, 75.1f to 24.1f, 81.35f to 23.3f, 82.4f to 24.2f, 81.1f to 22.9f, 80.4f to 22.6f, 79.5f to 22.1f, 79.2f to 22.95f, 79.45f to 23.85f, 77.8f to 23.5f, 77.3f to 24.65f, 76.2f to 21.35f, 78.9f to 24.6f, 74.35f to 22.3f, 80.15f to 24.65f, 76.9f to 23.0f, 76.7f to 23.9f),
        "Gujarat" to listOf(69.2f to 23.6f, 70.3f to 23.7f, 70.9f to 23.9f, 68.6f to 23.8f, 72.6f to 23.0f, 70.8f to 22.3f, 72.8f to 21.2f, 73.2f to 22.3f, 70.5f to 21.5f, 70.1f to 22.5f, 71.5f to 24.5f, 72.4f to 24.3f, 74.2f to 22.85f, 72.2f to 21.8f, 73.0f to 20.7f, 69.7f to 21.9f, 72.4f to 23.6f, 73.0f to 21.7f, 71.6f to 22.7f, 71.2f to 21.6f, 73.7f to 20.9f, 73.9f to 22.4f, 72.0f to 23.8f, 70.8f to 22.9f, 73.2f to 23.6f),
        "Maharashtra" to listOf(72.9f to 19.1f, 73.85f to 18.5f, 79.1f to 21.15f, 73.7f to 20.3f, 75.3f to 19.9f, 74.2f to 16.7f, 75.9f to 17.7f, 77.75f to 21.1f, 77.3f to 19.15f, 80.0f to 20.2f, 79.3f to 19.95f, 74.3f to 21.4f, 75.9f to 20.9f, 77.0f to 20.6f, 78.1f to 20.3f, 73.7f to 16.2f, 73.3f to 17.0f, 75.75f to 18.99f, 74.7f to 19.1f, 74.0f to 17.7f, 80.2f to 21.45f, 77.1f to 19.7f, 76.0f to 18.2f, 74.6f to 16.9f, 76.6f to 18.4f, 72.95f to 19.9f, 79.2f to 20.3f),
        "Goa" to listOf(74.0f to 15.4f),
        "Karnataka" to listOf(77.6f to 13.0f, 76.6f to 12.3f, 74.85f to 12.9f, 74.5f to 15.85f, 77.5f to 17.9f, 76.8f to 17.3f, 76.9f to 15.1f, 75.1f to 15.35f, 75.6f to 13.9f, 75.8f to 13.3f, 74.4f to 14.8f, 77.35f to 16.2f, 75.7f to 16.8f, 77.1f to 13.35f, 78.1f to 13.1f, 77.0f to 11.95f, 77.5f to 12.0f, 75.8f to 12.4f, 76.1f to 13.0f, 76.4f to 14.2f, 75.4f to 14.8f, 76.15f to 15.35f, 74.5f to 15.3f, 77.2f to 13.9f),
        "Telangana" to listOf(78.5f to 17.4f, 79.6f to 18.0f, 78.5f to 19.7f, 78.1f to 18.7f, 80.15f to 17.25f, 77.95f to 16.7f, 79.3f to 17.05f, 79.1f to 18.4f, 78.3f to 18.0f, 80.8f to 17.6f, 79.4f to 19.4f, 77.8f to 16.2f, 78.9f to 17.9f),
        "Andhra Pradesh" to listOf(80.65f to 16.5f, 83.3f to 17.7f, 79.4f to 13.6f, 78.0f to 15.8f, 77.6f to 14.7f, 80.0f to 14.15f, 80.4f to 16.3f, 78.8f to 14.45f, 84.0f to 18.4f, 83.4f to 18.1f, 81.8f to 17.0f, 80.05f to 15.5f, 81.1f to 16.7f, 79.1f to 13.2f, 78.5f to 15.5f, 79.7f to 16.3f),
        "Tamil Nadu" to listOf(80.25f to 13.1f, 79.95f to 13.4f, 76.95f to 11.0f, 78.1f to 9.9f, 78.7f to 10.8f, 78.15f to 11.65f, 77.7f to 8.7f, 77.4f to 8.2f, 79.1f to 12.9f, 79.1f to 10.8f, 78.8f to 9.35f, 79.5f to 11.95f, 78.15f to 12.1f, 76.7f to 11.4f, 77.7f to 11.35f, 77.5f to 10.0f, 77.95f to 9.6f, 79.75f to 11.75f, 79.8f to 10.8f, 77.95f to 10.35f, 78.2f to 12.5f, 78.1f to 8.8f, 78.8f to 10.4f, 77.3f to 9.0f, 78.6f to 11.3f),
        "Kerala" to listOf(76.95f to 8.5f, 76.3f to 10.0f, 75.8f to 11.25f, 75.4f to 11.9f, 75.0f to 12.5f, 76.65f to 10.8f, 77.0f to 9.85f, 76.35f to 9.5f, 76.6f to 8.9f, 76.0f to 11.7f, 76.1f to 11.0f, 76.2f to 10.5f, 76.8f to 9.3f, 76.55f to 9.6f),
        "Puducherry" to listOf(79.83f to 11.93f),
        "Dadra Nagar Haveli & Daman Diu" to listOf(73.0f to 20.27f),
        "Andaman & Nicobar" to listOf(92.8f to 12.7f, 92.55f to 10.75f, 93.85f to 7.05f, 92.8f to 9.2f, 93.5f to 8.15f, 92.9f to 11.5f, 92.8f to 13.3f),
        "Lakshadweep" to listOf(73.6f to 10.5f, 72.2f to 10.5f, 73.1f to 8.3f, 72.7f to 11.2f)
    )

    val LANDMARKS = listOf(
        LandmarkMeta("jk", "जम्मू कश्मीर महल", "Jammu Kashmir Palace", "Jammu & Kashmir", 74.95f, 32.88f, 1.2f, 24f, 16f, minSd = 10f),
        LandmarkMeta("gold", "स्वर्ण मंदिर (अमृतसर)", "Golden Temple (Amritsar)", "Punjab", 74.88f, 31.62f, 0.7f, 31f, 31f, dx = -8f, minSd = 12f),
        LandmarkMeta("delhi", "दिल्ली (इंडिया गेट)", "Delhi (India Gate)", "Delhi", 77.23f, 28.61f, 1.0f, 24f, 18f, dx = 53f, dz = 38f),
        LandmarkMeta("taj", "आगरा (ताजमहल)", "Agra (Taj Mahal)", "Uttar Pradesh", 78.04f, 27.17f, 0.92f, 28f, 98f, dx = 85f, dz = 75f, rotSteps = 1),
        LandmarkMeta("jaipur", "जयपुर (हवा महल)", "Jaipur (Hawa Mahal)", "Rajasthan", 75.8f, 26.9f, 0.9f, 24f, 16f, dx = 48f),
        LandmarkMeta("raj", "राजस्थान महल", "Rajasthan Palace", "Rajasthan", 73.1f, 26.55f, 1.1f, 24f, 16f, dz = -26f),
        LandmarkMeta("bada", "बड़ो मंदिर (माता)", "Bada Mandir (Mata)", "Rajasthan", 72.85f, 24.6f, 0.62f, 24f, 32f, dz = -36f),
        LandmarkMeta("guj", "गुजरात मंदिर", "Gujarat Temple", "Gujarat", 70.55f, 21.4f, 0.62f, 24f, 32f, minSd = 14f),
        LandmarkMeta("mum", "मुंबई (गेटवे ऑफ इंडिया)", "Mumbai (Gateway of India)", "Maharashtra", 72.93f, 19.0f, 0.9f, 19f, 10f, minSd = 6f),
        LandmarkMeta("ram", "राम जी मंदिर", "Ram Ji Temple", "Maharashtra / Telangana", 79.3f, 19.4f, 0.95f, 24f, 32f, dx = 58f),
        LandmarkMeta("hyd", "हैदराबाद (चारमीनार)", "Hyderabad (Charminar)", "Telangana", 78.47f, 17.36f, 0.9f, 17f, 17f, dx = -45f, dz = -40f),
        LandmarkMeta("kanya", "कन्याकुमारी", "Kanyakumari Gopuram", "Tamil Nadu", 77.5f, 8.52f, 0.7f, 22f, 22f, dz = 6f, rotSteps = 2, minSd = 2f)
    )

    val EXTRA_FEATURES: List<Triple<String, Float, Float>> = listOf(
        Triple("Sri Lanka", 80.7f, 7.7f),
        Triple("Maldives", 73.2f, 4.6f),
        Triple("Aksai Chin (Ladakh)", 79.6f, 34.3f),
        Triple("PoK (J&K)", 73.7f, 33.9f),
        Triple("Gilgit-Baltistan", 74.6f, 36.0f),
        Triple("Siachen", 77.1f, 35.4f),
        Triple("Great Nicobar", 93.9f, 6.6f),
        Triple("Himalaya", 84.0f, 29.6f),
        Triple("Western Ghats", 74.0f, 16.6f),
        Triple("Aravalli", 74.6f, 26.2f)
    )
}


// ---- TerrainData ----


class TerrainData(rawBytes: ByteArray) {
    companion object {
        const val GRID = 400
        const val CELL = 5.333333f
        const val X0 = -1066.6667f
        const val SEA_NONE = -32768
        const val HALF_EXTENT = 1066.6667f
        const val SLOPE_MAX = 1.1f

        fun load(context: Context): TerrainData {
            val bytes = context.assets.open("terrain.bin").use { it.readBytes() }
            return TerrainData(bytes)
        }

        private fun linRgb(hex: Int): FloatArray {
            fun c(v: Int): Float {
                val n = v / 255f
                return if (n <= 0.04045f) n / 12.92f else Math.pow(((n + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
            }
            return floatArrayOf(c((hex shr 16) and 255), c((hex shr 8) and 255), c(hex and 255))
        }

        private val CL_PLAIN = linRgb(0x58AD3F)
        private val CL_RICH = linRgb(0x3B9638)
        private val CL_FOREST = linRgb(0x1F6F2E)
        private val CL_ALPINE = linRgb(0x5C9A4F)
        private val CL_PEAK = linRgb(0x86B56F)
        private val CL_THAR = linRgb(0x98B84C)
        private val CL_NEIGH = linRgb(0x8CBD78)
        private val CL_NEIGH_F = linRgb(0x5F9A5B)
        private val CL_BORDER = linRgb(0x1A552A)
        private val CL_SAND = linRgb(0xC4B27C)
        private val CL_DEEP = linRgb(0x587F70)
        private val CL_SNOW = linRgb(0xE9F1F3)
        private val CL_ROCK = linRgb(0x8D8A78)

        private val DL_BARF = setOf("Jammu & Kashmir", "Ladakh")
        private val DL_PAHAD = setOf("Himachal Pradesh", "Uttarakhand", "Sikkim", "Arunachal Pradesh")
        private val DL_EENT = setOf("Bihar", "Jharkhand")

        private val DL_MEAN = arrayOf(
            intArrayOf(76, 119, 17),
            intArrayOf(220, 128, 37),
            intArrayOf(205, 220, 240),
            intArrayOf(149, 122, 75)
        )
    }

    val heights = ShortArray(GRID * GRID)
    val land = ByteArray(GRID * GRID)
    val ind = ByteArray(GRID * GRID)
    val stateMask = ByteArray(GRID * GRID)
    val sd = FloatArray(GRID * GRID)
    val stateLabels = ArrayList<GeoLabel>()

    init {
        val bb = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until GRID * GRID) {
            val h = bb.getShort(i * 2)
            heights[i] = h
            if (h.toInt() != SEA_NONE) land[i] = 1
        }
        buildGeographyMasks()
    }

    private fun buildGeographyMasks() {
        val nn = GRID * GRID
        fillPoly(IndiaGeography.INDIA_POLY.map { IndiaGeography.lonLatToXZ(it.first, it.second) }, ind, 1)
        for (poly in IndiaGeography.ISL_IND) {
            fillPoly(poly.map { IndiaGeography.lonLatToXZ(it.first, it.second) }, ind, 1)
        }
        for (i in 0 until nn) {
            if (land[i].toInt() == 0) ind[i] = 0
        }

        // Voronoi 36 states/UTs
        val sx = FloatArray(1024)
        val sy = FloatArray(1024)
        val si = IntArray(1024)
        val sk = FloatArray(1024)
        var sCount = 0
        IndiaGeography.STATES.forEachIndexed { q, s ->
            val pts = IndiaGeography.SEEDS[s.name] ?: listOf(s.lon to s.lat)
            val cap = IndiaGeography.SEEDCAP[s.name] ?: 0f
            for (p in pts) {
                sx[sCount] = p.first
                sy[sCount] = p.second
                si[sCount] = q + 1
                sk[sCount] = cap
                sCount++
            }
        }

        val stateSumX = DoubleArray(IndiaGeography.STATES.size + 1)
        val stateSumZ = DoubleArray(IndiaGeography.STATES.size + 1)
        val stateCount = IntArray(IndiaGeography.STATES.size + 1)

        for (k in 0 until GRID) {
            val z = X0 + k * CELL
            val lat = IndiaGeography.LAT_C - z / IndiaGeography.SC
            val cl = cos(lat * 0.01745f)
            for (i in 0 until GRID) {
                val a = k * GRID + i
                if (ind[a].toInt() == 0) continue
                val x = X0 + i * CELL
                val lon = IndiaGeography.LON_C + x / IndiaGeography.SC
                var b1 = -1
                var d1 = 1e9f
                var b2 = -1
                var d2 = 1e9f
                for (q in 0 until sCount) {
                    val dx = (lon - sx[q]) * cl
                    val dy = lat - sy[q]
                    val d = dx * dx + dy * dy
                    if (d < d1) {
                        d1 = d
                        b1 = q
                    }
                    if (sk[q] == 0f && d < d2) {
                        d2 = d
                        b2 = q
                    }
                }
                if (b1 >= 0 && sk[b1] > 0f && sqrt(d1) > sk[b1] && b2 >= 0) {
                    b1 = b2
                }
                val sid = if (b1 >= 0) si[b1] else 0
                stateMask[a] = sid.toByte()
                if (sid > 0) {
                    stateSumX[sid] += i.toDouble()
                    stateSumZ[sid] += k.toDouble()
                    stateCount[sid]++
                }
            }
        }

        // Compute nearest cell to centroid for clean state labels
        val nS = IndiaGeography.STATES.size
        val bestD = DoubleArray(nS + 1) { 1e18 }
        val bestI = IntArray(nS + 1) { -1 }
        val bestK = IntArray(nS + 1) { -1 }
        for (k in 0 until GRID) {
            for (i in 0 until GRID) {
                val q = stateMask[k * GRID + i].toInt() and 0xFF
                if (q == 0 || stateCount[q] == 0) continue
                val dx = i - stateSumX[q] / stateCount[q]
                val dz = k - stateSumZ[q] / stateCount[q]
                val d = dx * dx + dz * dz
                if (d < bestD[q]) {
                    bestD[q] = d
                    bestI[q] = i
                    bestK[q] = k
                }
            }
        }
        for (idx in IndiaGeography.STATES.indices) {
            val s = IndiaGeography.STATES[idx]
            val q1 = idx + 1
            val x = if (bestI[q1] >= 0) X0 + bestI[q1] * CELL else (s.lon - IndiaGeography.LON_C) * IndiaGeography.SC
            val z = if (bestK[q1] >= 0) X0 + bestK[q1] * CELL else (IndiaGeography.LAT_C - s.lat) * IndiaGeography.SC
            stateLabels.add(GeoLabel(s.name, x, 48f, z, isLandmark = false))
        }
        for (e in IndiaGeography.EXTRA_FEATURES) {
            val xz = IndiaGeography.lonLatToXZ(e.second, e.third)
            stateLabels.add(GeoLabel(e.first, xz[0], 46f, xz[1], isLandmark = false))
        }

        // Signed distance to coast in metres
        val dL = FloatArray(nn)
        val dS = FloatArray(nn)
        distTo(land, 0, dL)
        distTo(land, 1, dS)
        for (a in 0 until nn) {
            sd[a] = (if (land[a].toInt() != 0) dL[a] - 0.5f else -(dS[a] - 0.5f)) * CELL
        }
    }

    private fun fillPoly(poly: List<FloatArray>, out: ByteArray, value: Byte) {
        val n = poly.size
        val xs = FloatArray(n)
        for (k in 0 until GRID) {
            val z = X0 + k * CELL
            var xc = 0
            for (a in 0 until n) {
                val p = poly[a]
                val q = poly[(a + 1) % n]
                if ((p[1] <= z && q[1] > z) || (q[1] <= z && p[1] > z)) {
                    xs[xc++] = p[0] + (z - p[1]) / (q[1] - p[1]) * (q[0] - p[0])
                }
            }
            if (xc < 2) continue
            xs.sort(0, xc)
            var j = 0
            while (j + 1 < xc) {
                val i0 = max(0, ceil(((xs[j] - X0) / CELL).toDouble()).toInt())
                val i1 = min(GRID - 1, floor(((xs[j + 1] - X0) / CELL).toDouble()).toInt())
                for (i in i0..i1) out[k * GRID + i] = value
                j += 2
            }
        }
    }

    private fun distTo(mask: ByteArray, target: Int, out: FloatArray) {
        val inf = 1e9f
        val r2 = 1.4142f
        for (i in out.indices) out[i] = if ((mask[i].toInt() and 0xFF) == target) 0f else inf
        for (k in 0 until GRID) {
            for (i in 0 until GRID) {
                val a = k * GRID + i
                var v = out[a]
                if (i > 0 && out[a - 1] + 1f < v) v = out[a - 1] + 1f
                if (k > 0) {
                    if (out[a - GRID] + 1f < v) v = out[a - GRID] + 1f
                    if (i > 0 && out[a - GRID - 1] + r2 < v) v = out[a - GRID - 1] + r2
                    if (i < GRID - 1 && out[a - GRID + 1] + r2 < v) v = out[a - GRID + 1] + r2
                }
                out[a] = v
            }
        }
        for (k in GRID - 1 downTo 0) {
            for (i in GRID - 1 downTo 0) {
                val a = k * GRID + i
                var v = out[a]
                if (i < GRID - 1 && out[a + 1] + 1f < v) v = out[a + 1] + 1f
                if (k < GRID - 1) {
                    if (out[a + GRID] + 1f < v) v = out[a + GRID] + 1f
                    if (i < GRID - 1 && out[a + GRID + 1] + r2 < v) v = out[a + GRID + 1] + r2
                    if (i > 0 && out[a + GRID - 1] + r2 < v) v = out[a + GRID - 1] + r2
                }
                out[a] = v
            }
        }
    }

    fun cellAt(i: Int, k: Int): Float {
        if (i < 0 || i >= GRID || k < 0 || k >= GRID) return -1.8f
        val v = heights[k * GRID + i].toInt()
        return if (v == SEA_NONE) -1.8f else v * 0.1f
    }

    fun rawCellMeters(i: Int, k: Int): Float {
        if (i < 0 || i >= GRID || k < 0 || k >= GRID) return -20f
        val v = heights[k * GRID + i].toInt()
        if (v != SEA_NONE) return v * 0.1f
        val s = sd[k * GRID + i]
        return if (s <= 0f) -(0.2f * min(-s, 45f) + 0.03f * max(0f, -s - 45f)) else 0f
    }

    fun heightAt(x: Float, z: Float): Float {
        val fi = ((x - X0) / CELL).coerceIn(0f, (GRID - 2).toFloat())
        val fk = ((z - X0) / CELL).coerceIn(0f, (GRID - 2).toFloat())
        val i = fi.toInt()
        val k = fk.toInt()
        val u = fi - i
        val v = fk - k
        val a = cellAt(i, k)
        val b = cellAt(i + 1, k)
        val c = cellAt(i, k + 1)
        val d = cellAt(i + 1, k + 1)
        return a * (1f - u) * (1f - v) + b * u * (1f - v) + c * (1f - u) * v + d * u * v
    }

    fun waterDepth(x: Float, z: Float): Float = max(0f, -heightAt(x, z))

    fun walkAt(x: Float, z: Float): Boolean {
        val h0 = heightAt(x, z)
        if (h0 < -0.5f) return false
        val hx = (heightAt(x + CELL, z) - heightAt(x - CELL, z)) / (2f * CELL)
        val hz = (heightAt(x, z + CELL) - heightAt(x, z - CELL)) / (2f * CELL)
        return hypot(hx, hz) <= SLOPE_MAX
    }

    fun stateAtWorld(x: Float, z: Float): String {
        val i = ((x - X0) / CELL).toInt().coerceIn(0, GRID - 1)
        val k = ((z - X0) / CELL).toInt().coerceIn(0, GRID - 1)
        val idx = k * GRID + i
        if (land[idx].toInt() == 0) return "Indian Ocean"
        if (ind[idx].toInt() == 0) return "Sri Lanka / Neighbour"
        val sid = stateMask[idx].toInt() and 0xFF
        return if (sid in 1..IndiaGeography.STATES.size) IndiaGeography.STATES[sid - 1].name else "India"
    }

    fun zoneAt(i: Int, k: Int): Pair<FloatArray, Float> {
        val a = k * GRID + i
        val x = X0 + i * CELL
        val z = X0 + k * CELL
        val lon = IndiaGeography.LON_C + x / IndiaGeography.SC
        val lat = IndiaGeography.LAT_C - z / IndiaGeography.SC
        val h = cellAt(i, k)
        val isI = ind[a].toInt() == 1
        if (h <= 0.05f) return floatArrayOf(0f, 0f, 0f, 0f, 0f) to 1f

        val sid = if (isI) (stateMask[a].toInt() and 0xFF) else 0
        val nm = if (sid in 1..IndiaGeography.STATES.size) IndiaGeography.STATES[sid - 1].name else ""
        var soil = 0f
        var snow = 0f
        var brick = 0f
        val patch = IndiaGeography.sst(0.35f, 0.65f, IndiaGeography.fbm(x * 0.02f, z * 0.02f, 31))
        when {
            nm in DL_BARF -> snow = if (nm == "Ladakh") 1f else IndiaGeography.sst(32.7f, 33.5f, lat)
            nm in DL_PAHAD -> {
                val lo = when (nm) {
                    "Sikkim" -> 27.4f
                    "Arunachal Pradesh" -> 27.7f
                    else -> 30.6f
                }
                val latFactor = when (nm) {
                    "Himachal Pradesh" -> IndiaGeography.sst(31.7f, 32.4f, lat)
                    "Uttarakhand" -> IndiaGeography.sst(30.35f, 30.8f, lat)
                    "Sikkim" -> IndiaGeography.sst(27.55f, 27.85f, lat)
                    else -> 0f
                }
                snow = max(IndiaGeography.sst(26f, 44f, h), latFactor) * IndiaGeography.sst(lo - 0.3f, lo + 0.3f, lat)
            }
            nm in DL_EENT -> brick = 1f
            nm == "Rajasthan" -> soil = 1f - 0.15f * IndiaGeography.sst(76.2f, 77.5f, lon) * patch
            nm == "Gujarat" -> soil = 1f - IndiaGeography.sst(72.2f, 73.2f, lon) * (1f - IndiaGeography.sst(23.2f, 24f, lat))
            nm == "Haryana" -> soil = 0.55f * (1f - IndiaGeography.sst(75.5f, 76.8f, lon)) * (1f - IndiaGeography.sst(29.2f, 30f, lat))
            nm == "Maharashtra" -> soil = 0.5f * patch * IndiaGeography.sst(74f, 75f, lon) * (1f - IndiaGeography.sst(77.5f, 79f, lon))
            nm == "Karnataka" -> soil = 0.5f * patch * IndiaGeography.sst(75.2f, 76.2f, lon) * IndiaGeography.sst(14f, 15f, lat)
            nm == "Andhra Pradesh" -> soil = 0.55f * patch * (1f - IndiaGeography.sst(78.5f, 79.5f, lon))
        }
        val grass = max(0f, 1f - soil - snow - brick)
        var sh = 1f
        if (isI) {
            var edge = false
            for (d in -1..1) {
                if (edge) break
                for (q in -1..1) {
                    val ii = i + q
                    val kk = k + d
                    if (ii in 0 until GRID && kk in 0 until GRID) {
                        val b = kk * GRID + ii
                        val o = stateMask[b].toInt() and 0xFF
                        if ((o != 0 && o != sid) || (ind[b].toInt() == 0 && land[b].toInt() == 1)) {
                            edge = true
                            break
                        }
                    }
                }
            }
            if (edge) sh = 0.35f
        }
        val sw = if (land[a].toInt() != 1) 0f else (1f - IndiaGeography.sst(4f, 34f, sd[a])) * (1f - IndiaGeography.sst(3f, 12f, h)) * 0.96f
        return floatArrayOf(grass * (1f - sw), soil * (1f - sw), snow * (1f - sw), brick * (1f - sw), sw) to sh
    }

    private fun mixRgb(a: FloatArray, b: FloatArray, t: Float) =
        floatArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t)

    fun colorAt(i: Int, k: Int): FloatArray {
        val a = k * GRID + i
        val x = X0 + i * CELL
        val z = X0 + k * CELL
        val lon = IndiaGeography.LON_C + x / IndiaGeography.SC
        val lat = IndiaGeography.LAT_C - z / IndiaGeography.SC
        val h = cellAt(i, k)
        val isI = ind[a].toInt() == 1
        if (h <= 0.05f) {
            val d = rawCellMeters(i, k)
            return mixRgb(CL_SAND, CL_DEEP, IndiaGeography.sst(0f, 10f, -d))
        }
        val n = IndiaGeography.fbm(x * 0.02f, z * 0.02f, 11)
        val n2 = IndiaGeography.fbm(x * 0.09f, z * 0.09f, 12)
        var c = mixRgb(CL_PLAIN, CL_RICH, IndiaGeography.sst(0.25f, 0.75f, n))
        val thar = IndiaGeography.sst(24f, 25.5f, lat) * (1f - IndiaGeography.sst(29.5f, 31f, lat)) *
            IndiaGeography.sst(69f, 70.5f, lon) * (1f - IndiaGeography.sst(74.5f, 76f, lon))
        c = mixRgb(c, CL_THAR, thar * 0.8f)
        c = mixRgb(c, CL_FOREST, IndiaGeography.sst(7f, 34f, h) * 0.8f)
        c = mixRgb(c, CL_ALPINE, IndiaGeography.sst(55f, 95f, h) * 0.85f)
        c = mixRgb(c, CL_PEAK, IndiaGeography.sst(100f, 145f, h) * 0.8f)
        c = mixRgb(c, CL_ROCK, IndiaGeography.sst(46f, 66f, h) * 0.5f)
        c = mixRgb(c, CL_SNOW, IndiaGeography.sst(66f, 84f, h) * 0.85f)
        if (!isI) c = mixRgb(c, if (h > 12f) CL_NEIGH_F else CL_NEIGH, 0.62f)
        if (isI) {
            var borderEdge = false
            for (d in -1..1) {
                if (borderEdge) break
                for (q in -1..1) {
                    val ii = i + q; val kk = k + d
                    if (ii in 0 until GRID && kk in 0 until GRID) {
                        val b = kk * GRID + ii
                        if (ind[b].toInt() == 0 && land[b].toInt() == 1) {
                            borderEdge = true; break
                        }
                    }
                }
            }
            if (borderEdge) c = mixRgb(c, CL_BORDER, 0.75f)
            val sid = stateMask[a].toInt() and 0xFF
            val tt = ((sid * 0.6180339887f) % 1f) - 0.5f
            val uu = ((sid * 0.7548776662f) % 1f) - 0.5f
            c = floatArrayOf(
                (c[0] * (1f + tt * 0.34f + uu * 0.16f)).coerceIn(0f, 1f),
                (c[1] * (1f + uu * 0.18f - tt * 0.06f)).coerceIn(0f, 1f),
                (c[2] * (1f + tt * 0.4f - uu * 0.2f)).coerceIn(0f, 1f)
            )
            var stateEdge = false
            for (d in -1..1) {
                if (stateEdge) break
                for (q in -1..1) {
                    val ii = i + q; val kk = k + d
                    if (ii in 0 until GRID && kk in 0 until GRID) {
                        val o = stateMask[kk * GRID + ii].toInt() and 0xFF
                        if (o != 0 && o != sid) {
                            stateEdge = true; break
                        }
                    }
                }
            }
            if (stateEdge) c = mixRgb(c, floatArrayOf(0.03f, 0.09f, 0.03f), 0.7f)
        }
        val sw = if (land[a].toInt() != 1) 0f else (1f - IndiaGeography.sst(4f, 34f, sd[a])) * (1f - IndiaGeography.sst(3f, 12f, h)) * 0.96f
        if (sw > 0f) c = mixRgb(c, CL_SAND, sw)
        val m = 0.9f + 0.2f * n2
        return floatArrayOf((c[0] * m).coerceIn(0f, 1f), (c[1] * m).coerceIn(0f, 1f), (c[2] * m).coerceIn(0f, 1f))
    }

    /** Generates terrain GPU arrays: 15 floats per vertex (pos3, nor3, col3, zone4, borderShade1, beachSand1) */
    fun buildTerrainMesh(): Pair<FloatArray, IntArray> {
        val vCount = GRID * GRID
        val verts = FloatArray(vCount * 15)
        for (k in 0 until GRID) {
            for (i in 0 until GRID) {
                val a = k * GRID + i
                val x = X0 + i * CELL
                val z = X0 + k * CELL
                val h = cellAt(i, k)
                val i0 = max(0, i - 1); val i1 = min(GRID - 1, i + 1)
                val k0 = max(0, k - 1); val k1 = min(GRID - 1, k + 1)
                val dx = (cellAt(i1, k) - cellAt(i0, k)) / max((i1 - i0) * CELL, 1f)
                val dz = (cellAt(i, k1) - cellAt(i, k0)) / max((k1 - k0) * CELL, 1f)
                val l = sqrt(dx * dx + 1f + dz * dz)
                val c = colorAt(i, k)
                val (zW, sh) = zoneAt(i, k)

                val o = a * 15
                verts[o] = x; verts[o + 1] = h; verts[o + 2] = z
                verts[o + 3] = -dx / l; verts[o + 4] = 1f / l; verts[o + 5] = -dz / l
                verts[o + 6] = c[0]; verts[o + 7] = c[1]; verts[o + 8] = c[2]
                verts[o + 9] = zW[0]; verts[o + 10] = zW[1]; verts[o + 11] = zW[2]; verts[o + 12] = zW[3]
                verts[o + 13] = sh
                verts[o + 14] = if (zW.size > 4) zW[4] else 0f
            }
        }
        val idx = IntArray((GRID - 1) * (GRID - 1) * 6)
        var q = 0
        for (k in 0 until GRID - 1) {
            for (i in 0 until GRID - 1) {
                val a = k * GRID + i
                val b = a + 1
                val c = a + GRID
                val d = c + 1
                idx[q++] = a; idx[q++] = c; idx[q++] = b
                idx[q++] = b; idx[q++] = c; idx[q++] = d
            }
        }
        return verts to idx
    }

    /** Generates minimap Bitmap matching DLINDIA.paintMini */
    fun buildMinimapBitmap(sizePx: Int = 256): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(sizePx * sizePx)
        for (py in 0 until sizePx) {
            for (px in 0 until sizePx) {
                val x = -HALF_EXTENT + (px + 0.5f) / sizePx * 2f * HALF_EXTENT
                val z = -HALF_EXTENT + (py + 0.5f) / sizePx * 2f * HALF_EXTENT
                val i = ((x - X0) / CELL).toInt()
                val k = ((z - X0) / CELL).toInt()
                var r = 13f; var g = 56f; var b = 79f
                if (i in 0 until GRID && k in 0 until GRID) {
                    val a = k * GRID + i
                    val h = cellAt(i, k)
                    if (h <= 0f) {
                        if (land[a].toInt() == 1) {
                            r = 120f; g = 200f; b = 235f
                        } else {
                            val d = max(0f, -rawCellMeters(i, k))
                            val t = min(1f, d / 9f)
                            r = 30f - 18f * t; g = 110f - 54f * t; b = 150f - 70f * t
                        }
                    } else {
                        val isI = ind[a].toInt() == 1
                        val sh = 1f - min(0.35f, h / 260f)
                        if (isI) {
                            val (zW, _) = zoneAt(i, k)
                            val sum = max(0.001f, zW[0] + zW[1] + zW[2] + zW[3])
                            r = 0f; g = 0f; b = 0f
                            for (n in 0..3) {
                                val f = zW[n] / sum
                                r += DL_MEAN[n][0] * f
                                g += DL_MEAN[n][1] * f
                                b += DL_MEAN[n][2] * f
                            }
                            val sid = stateMask[a].toInt() and 0xFF
                            var border = false
                            for (o in arrayOf(-2 to 0, 2 to 0, 0 to -2, 0 to 2)) {
                                val ii = i + o.first; val kk = k + o.second
                                if (ii in 0 until GRID && kk in 0 until GRID) {
                                    val t = stateMask[kk * GRID + ii].toInt() and 0xFF
                                    if (t != 0 && t != sid) border = true
                                }
                            }
                            if (border) { r = 12f; g = 40f; b = 14f }
                            var natBorder = false
                            for (o in arrayOf(-3 to 0, 3 to 0, 0 to -3, 0 to 3)) {
                                val ii = i + o.first; val kk = k + o.second
                                if (ii in 0 until GRID && kk in 0 until GRID) {
                                    val idx2 = kk * GRID + ii
                                    if (ind[idx2].toInt() == 0 && land[idx2].toInt() == 1) natBorder = true
                                }
                            }
                            if (natBorder) { r = 22f; g = 84f; b = 40f }
                        } else {
                            r = 150f; g = 196f; b = 130f
                        }
                        r *= sh; g *= sh; b *= sh
                    }
                }
                pixels[py * sizePx + px] = Color.rgb(
                    r.toInt().coerceIn(0, 255),
                    g.toInt().coerceIn(0, 255),
                    b.toInt().coerceIn(0, 255)
                )
            }
        }
        bmp.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        return bmp
    }
}

private fun hypot(a: Float, b: Float): Float = sqrt(a * a + b * b)


// ---- IndiaShaders ----


object IndiaShaders {
    const val STRIDE_WORLD = 44   // 11 floats: pos3, nor3, col3, uv2
    const val STRIDE_TERRAIN = 60 // 15 floats: pos3, nor3, col3, zone4, borderShade1, beachSand1

    private const val FOG_GLSL = """
        uniform vec3 uFogColor;
        uniform float uFogNear;
        uniform float uFogFar;
        uniform float uFogEnabled;
        vec3 applyAtmosphereFog(vec3 color, vec3 worldPos, vec3 camPos) {
            if (uFogEnabled < 0.5) return color;
            float fgD = length(worldPos - camPos);
            float fgT = clamp((fgD - uFogNear) / max(uFogFar - uFogNear, 1.0), 0.0, 1.0);
            vec3 fgV = normalize(worldPos - camPos);
            float fgH = mix(1.0, 0.55, smoothstep(25.0, 170.0, worldPos.y));
            float fogFactor = (1.0 - exp(-pow(max(fgT * 1.65, 1e-4), 1.45))) * fgH;
            fogFactor = max(fogFactor, smoothstep(0.85, 1.0, fgT));
            float fgS = pow(max(dot(fgV, vec3(-0.5652, 0.6935, 0.3596)), 1e-4), 7.0);
            vec3 fgCol = uFogColor * mix(vec3(1.0), vec3(0.92, 0.97, 1.04), fgT)
                       + vec3(0.18, 0.13, 0.05) * fgS * fogFactor;
            return mix(color, fgCol, clamp(fogFactor, 0.0, 1.0));
        }
        vec3 toSrgb(vec3 lin) {
            return pow(max(lin, vec3(1e-4)), vec3(1.0 / 2.2));
        }
        vec3 srgbSample(sampler2D t, vec2 uv) {
            return pow(max(texture(t, uv).rgb, vec3(1e-4)), vec3(2.2));
        }
    """

    const val TERRAIN_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNor;
        layout(location = 2) in vec3 aCol;
        layout(location = 3) in vec4 aZone;
        layout(location = 4) in float aShade;
        layout(location = 5) in float aBeach;
        uniform mat4 uMVP;
        out vec3 vPos;
        out vec3 vNor;
        out vec3 vCol;
        out vec4 vZone;
        out float vShade;
        out float vBeach;
        void main() {
            vPos = aPos;
            vNor = aNor;
            vCol = aCol;
            vZone = aZone;
            vShade = aShade;
            vBeach = aBeach;
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """

    const val TERRAIN_FRAG = """#version 300 es
        precision highp float;
        in vec3 vPos;
        in vec3 vNor;
        in vec3 vCol;
        in vec4 vZone;
        in float vShade;
        in float vBeach;
        uniform sampler2D uTexGrass;
        uniform sampler2D uTexSoil;
        uniform sampler2D uTexSnow;
        uniform sampler2D uTexBrick;
        uniform sampler2D uTexBeach;
        uniform sampler2D uTexRocky;
        uniform sampler2D uTexCliff;
        uniform sampler2D uTexDirt;
        uniform sampler2D uTexMask;
        uniform sampler2D uTexRoad;
        uniform sampler2D uTexShadow;
        uniform vec3 uCamPos;
        uniform vec3 uLightDir;
        $FOG_GLSL
        out vec4 outColor;
        vec3 sampleDual(sampler2D t, vec2 a, vec2 b, float farBlend) {
            return mix(srgbSample(t, a), srgbSample(t, b), farBlend);
        }
        void main() {
            float sZone = vZone.x + vZone.y + vZone.z + vZone.w;
            float sTotal = sZone + vBeach;
            float dist = length(vPos - uCamPos);
            float farBlend = smoothstep(80.0, 620.0, dist);
            vec2 a = vPos.xz / 16.0;
            vec2 b = vPos.xz / 130.0;
            vec2 rUvA = vPos.xz / 22.0;
            vec2 rUvB = vPos.xz / 145.0;
            vec2 maskUv = clamp((vPos.xz - vec2(-1066.6667)) / 2133.3333, 0.001, 0.999);

            vec3 n = normalize(vNor);
            vec3 biomeTex =
                sampleDual(uTexGrass, a, b, farBlend) * vZone.x +
                sampleDual(uTexSoil, a, b, farBlend)  * vZone.y +
                sampleDual(uTexSnow, a, b, farBlend)  * vZone.z +
                sampleDual(uTexBrick, a, b, farBlend) * vZone.w +
                sampleDual(uTexBeach, rUvA, rUvB, farBlend) * vBeach;

            vec3 base = vCol;
            if (sTotal > 0.001) {
                vec3 normTex = biomeTex / sTotal;
                // Blend moss-rock texture on elevated rolling hills & plateaus
                float hillMask = smoothstep(10.0, 36.0, vPos.y) * (1.0 - clamp(vZone.z + vZone.y * 0.6 + vBeach, 0.0, 1.0));
                vec3 rockyCol = sampleDual(uTexRocky, rUvA, rUvB, farBlend);
                normTex = mix(normTex, rockyCol, hillMask * 0.58);

                // Blend steep cliff stone texture on high-gradient mountain/ridge slopes
                float slope = 1.0 - clamp(n.y, 0.0, 1.0);
                float cliffMask = smoothstep(0.13, 0.36, slope) * (1.0 - vZone.z * 0.45) * (1.0 - vBeach * 0.7);
                vec3 cliffCol = sampleDual(uTexCliff, vPos.xz / 18.0, vPos.xz / 110.0, farBlend);
                normTex = mix(normTex, cliffCol, cliffMask * 0.78);

                // Baked world mask: R = footpaths (A), G = rocky riverbanks (W), B = ground asphalt roads (S/L)
                vec4 worldMask = texture(uTexMask, maskUv);
                float bankMask = worldMask.g * (1.0 - clamp(vBeach * 0.75 + vZone.z * 0.55, 0.0, 1.0));
                vec3 bankCol = mix(rockyCol, cliffCol, 0.55);
                normTex = mix(normTex, bankCol, bankMask * 0.80);

                float pathMask = worldMask.r * (1.0 - clamp(vBeach * 0.90, 0.0, 1.0));
                vec3 dirtCol = sampleDual(uTexDirt, vPos.xz / 10.5, vPos.xz / 72.0, farBlend) * vec3(0.95, 0.89, 0.80);
                normTex = mix(normTex, dirtCol, pathMask * 0.88);

                float roadRaw = worldMask.b * (1.0 - clamp(vBeach * 0.72, 0.0, 1.0));
                if (roadRaw > 0.01) {
                    vec3 roadTex = sampleDual(uTexRoad, vPos.xz / 6.5, vPos.xz / 22.0, farBlend) * vec3(0.56, 0.57, 0.59);
                    float shoulder = smoothstep(0.14, 0.45, worldMask.b) * (1.0 - smoothstep(0.55, 0.84, worldMask.b));
                    roadTex = mix(roadTex, vec3(0.46, 0.44, 0.39), shoulder * 0.48);
                    normTex = mix(normTex, roadTex, smoothstep(0.08, 0.76, roadRaw) * 0.95);
                }

                // Subtle state tint while letting natural photographic grass/dirt/stone lead
                vec3 tintedTex = mix(normTex, normTex * mix(vec3(1.0), vCol * 2.1, 0.20), 0.26) * vShade;
                base = mix(base, tintedTex, clamp(sTotal, 0.0, 1.0));
            }
            float sunVis = texture(uTexShadow, maskUv).r;
            float ndl = max(dot(n, uLightDir), 0.0);
            float hemi = 0.5 + 0.5 * n.y;
            vec3 skyAmb = mix(vec3(0.42, 0.47, 0.41), vec3(0.68, 0.79, 0.94), hemi) * 0.70;
            vec3 sunKey = vec3(1.20, 1.14, 0.98) * ndl * sunVis;
            vec3 lit = base * (skyAmb + sunKey);
            outColor = vec4(applyAtmosphereFog(toSrgb(lit), vPos, uCamPos), 1.0);
        }
    """

    const val LIT_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNor;
        layout(location = 2) in vec3 aCol;
        layout(location = 3) in vec2 aUv;
        uniform mat4 uMVP;
        uniform mat4 uModel;
        out vec3 vWorld;
        out vec3 vNor;
        out vec3 vCol;
        out vec2 vUv;
        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorld = wp.xyz;
            vNor = mat3(uModel) * aNor;
            vCol = aCol;
            vUv = aUv;
            gl_Position = uMVP * wp;
        }
    """

    const val LIT_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNor;
        in vec3 vCol;
        in vec2 vUv;
        uniform vec3 uCamPos;
        uniform vec3 uLightDir;
        $FOG_GLSL
        out vec4 outColor;
        void main() {
            vec3 n = normalize(vNor);
            float ndl = abs(dot(n, uLightDir));
            float hemi = 0.5 + 0.5 * abs(n.y);
            vec3 lit = vCol * (0.34 + 0.20 * hemi + 0.62 * ndl);
            outColor = vec4(applyAtmosphereFog(toSrgb(lit), vWorld, uCamPos), 1.0);
        }
    """

    /** World-space triplanar textured lighting for bridges, village houses, dirt paths, and rocks */
    const val TEX_LIT_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNor;
        in vec3 vCol;
        in vec2 vUv;
        uniform sampler2D uTex0;
        uniform float uTexScale;
        uniform float uTexMix;
        uniform vec3 uCamPos;
        uniform vec3 uLightDir;
        $FOG_GLSL
        out vec4 outColor;
        void main() {
            vec3 n = normalize(vNor);
            vec3 w = pow(max(abs(n) + vec3(0.001), vec3(1e-4)), vec3(3.0));
            w /= (w.x + w.y + w.z);
            vec3 tx = srgbSample(uTex0, vWorld.zy / uTexScale);
            vec3 ty = srgbSample(uTex0, vWorld.xz / uTexScale);
            vec3 tz = srgbSample(uTex0, vWorld.xy / uTexScale);
            vec3 tri = tx * w.x + ty * w.y + tz * w.z;

            // Preserve surface hue from vertex color while adding crisp photographic surface grain
            vec3 detailMod = vCol * mix(vec3(1.0), tri * 1.95, 0.78);
            vec3 base = mix(vCol, mix(detailMod, tri, 0.42), uTexMix);
            float ndl = max(dot(n, uLightDir), 0.12) * 0.72 + abs(dot(n, uLightDir)) * 0.28;
            float hemi = 0.5 + 0.5 * n.y;
            vec3 lit = base * (0.34 + 0.22 * hemi + 0.62 * ndl);
            outColor = vec4(applyAtmosphereFog(toSrgb(lit), vWorld, uCamPos), 1.0);
        }
    """

    const val ROAD_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNor;
        in vec3 vCol;
        in vec2 vUv;
        uniform sampler2D uTexRoad;
        uniform vec3 uCamPos;
        uniform vec3 uLightDir;
        $FOG_GLSL
        out vec4 outColor;
        void main() {
            vec3 texNear = srgbSample(uTexRoad, vWorld.xz / 6.5);
            vec3 texAligned = srgbSample(uTexRoad, vec2(vUv.x * 1.6, (vWorld.x + vWorld.z) * 0.075));
            vec3 asp = mix(texNear, texAligned, 0.45) * vec3(0.55, 0.56, 0.58);

            float edgeL = 1.0 - smoothstep(0.04, 0.08, vUv.x);
            float edgeR = smoothstep(0.92, 0.96, vUv.x);
            float centerX = 1.0 - smoothstep(0.015, 0.04, abs(vUv.x - 0.5));
            float dash = step(0.42, fract(vUv.y * 0.5));
            float laneLine = clamp(edgeL + edgeR + centerX * dash, 0.0, 1.0);

            vec3 base = mix(asp, vec3(0.78, 0.76, 0.69), laneLine * 0.92);
            vec3 n = normalize(vNor);
            float ndl = max(dot(n, uLightDir), 0.35);
            vec3 lit = base * (0.48 + 0.62 * ndl);
            outColor = vec4(applyAtmosphereFog(toSrgb(lit), vWorld, uCamPos), 1.0);
        }
    """

    const val WATER_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNor;
        in vec3 vCol;
        in vec2 vUv;
        uniform vec3 uCamPos;
        uniform vec3 uLightDir;
        uniform float uTime;
        uniform float uIsSea;
        $FOG_GLSL
        out vec4 outColor;
        float dwH(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }
        float dwN(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            return mix(mix(dwH(i), dwH(i + vec2(1.0, 0.0)), f.x),
                       mix(dwH(i + vec2(0.0, 1.0)), dwH(i + vec2(1.0, 1.0)), f.x), f.y);
        }
        void main() {
            vec2 q = vWorld.xz;
            float t = uTime;
            float wn = dwN(q * 0.38 + vec2(t * 0.42, t * 0.27)) * 0.58
                     + dwN(q * 1.45 - vec2(t * 0.63, t * 0.41)) * 0.42;
            vec3 shallow = uIsSea > 0.5 ? vec3(0.18, 0.62, 0.68) : vec3(0.22, 0.66, 0.72);
            vec3 deep = uIsSea > 0.5 ? vec3(0.025, 0.18, 0.36) : vec3(0.05, 0.40, 0.64);
            vec3 wc = mix(deep, shallow, clamp(wn * 0.72, 0.0, 1.0));

            float rippleX = cos(q.x * 0.34 + t * 0.95) * 0.09 + cos(q.y * 1.05 + t * 1.35) * 0.06;
            float rippleZ = cos(q.y * 0.29 - t * 0.85) * 0.09 + cos(q.x * 1.15 - t * 1.15) * 0.06;
            vec3 n = normalize(vec3(rippleX, 1.0, rippleZ));
            vec3 viewDir = normalize(uCamPos - vWorld);
            vec3 halfVec = normalize(uLightDir + viewDir);
            float fresnel = pow(max(1.0 - max(dot(n, viewDir), 0.0), 1e-4), 3.2);
            float spec = pow(max(dot(n, halfVec), 1e-4), 64.0) * 0.68;
            float foam = pow(max(dwN(q * 4.5 + vec2(t * 1.05, -t * 0.85)), 1e-4), 7.0) * 0.26;

            vec3 skyRefl = uFogColor * vec3(0.85, 0.95, 1.04);
            vec3 col = mix(wc * (0.64 + 0.42 * max(dot(n, uLightDir), 0.0)), skyRefl, fresnel * 0.46)
                     + vec3(spec + foam);
            vec3 srgb = applyAtmosphereFog(toSrgb(col), vWorld, uCamPos);
            outColor = vec4(srgb, uIsSea > 0.5 ? 0.90 : 0.86);
        }
    """

    const val INST_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNor;
        layout(location = 2) in vec3 aCol;
        layout(location = 3) in vec2 aUv;
        layout(location = 4) in vec4 aInst;
        uniform mat4 uMVP;
        out vec3 vWorld;
        out vec3 vNor;
        out vec3 vCol;
        out vec2 vUv;
        vec3 turn(vec3 v, float a) {
            float c = cos(a);
            float s = sin(a);
            return vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c);
        }
        void main() {
            vec3 wp = turn(aPos, aInst.w) + aInst.xyz;
            vWorld = wp;
            vNor = turn(aNor, aInst.w);
            vCol = aCol;
            vUv = aUv;
            gl_Position = uMVP * vec4(wp, 1.0);
        }
    """

    fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("IndiaShaders", "Program link failed: ${GLES30.glGetProgramInfoLog(prog)}")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val status = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("IndiaShaders", "Shader compile failed: ${GLES30.glGetShaderInfoLog(s)}")
        }
        return s
    }
}


// ---- Ktv3Geo ----


const val KTV3_STRIDE = 48 // 12 floats: pos3, nor3, col3, mat1, uv2

class V3FloatList(cap: Int = 1 shl 15) {
    var a = FloatArray(cap)
    var n = 0
    fun add(v: Float) {
        if (n == a.size) a = a.copyOf(a.size * 2)
        a[n++] = v
    }
}

class V3IntList(cap: Int = 1 shl 15) {
    var a = IntArray(cap)
    var n = 0
    fun add(v: Int) {
        if (n == a.size) a = a.copyOf(a.size * 2)
        a[n++] = v
    }
}

class V3Batch {
    val verts = V3FloatList()
    val idx = V3IntList()
    private var count = 0
    var mat = -1f

    fun vertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, c: FloatArray): Int {
        verts.add(x); verts.add(y); verts.add(z)
        verts.add(nx); verts.add(ny); verts.add(nz)
        verts.add(c[0]); verts.add(c[1]); verts.add(c[2])
        verts.add(mat)
        val ax = abs(nx); val ay = abs(ny); val az = abs(nz)
        if (ay >= ax && ay >= az) { verts.add(x); verts.add(z) }
        else if (ax >= az) { verts.add(z); verts.add(y) }
        else { verts.add(x); verts.add(y) }
        return count++
    }

    fun tri(a: Int, b: Int, c: Int) {
        idx.add(a); idx.add(b); idx.add(c)
    }

    fun triangle(p: FloatArray, q: FloatArray, r: FloatArray, c: FloatArray, normal: FloatArray? = null) {
        var nx: Float; var ny: Float; var nz: Float
        if (normal != null) {
            nx = normal[0]; ny = normal[1]; nz = normal[2]
        } else {
            val ux = q[0] - p[0]; val uy = q[1] - p[1]; val uz = q[2] - p[2]
            val vx = r[0] - p[0]; val vy = r[1] - p[1]; val vz = r[2] - p[2]
            nx = uy * vz - uz * vy
            ny = uz * vx - ux * vz
            nz = ux * vy - uy * vx
            val l = sqrt(nx * nx + ny * ny + nz * nz)
            if (l > 1e-9f) { nx /= l; ny /= l; nz /= l }
        }
        val a = vertex(p[0], p[1], p[2], nx, ny, nz, c)
        val b = vertex(q[0], q[1], q[2], nx, ny, nz, c)
        val d = vertex(r[0], r[1], r[2], nx, ny, nz, c)
        tri(a, b, d)
    }

    fun quad(p: FloatArray, q: FloatArray, r: FloatArray, s: FloatArray, c: FloatArray, normal: FloatArray? = null) {
        triangle(p, q, r, c, normal)
        triangle(p, r, s, c, normal)
    }
}

fun v3Colour(r: Int, g: Int, b: Int): FloatArray = floatArrayOf(r / 255f, g / 255f, b / 255f)
fun v3HexCol(hex: Int): FloatArray = v3Colour((hex shr 16) and 255, (hex shr 8) and 255, hex and 255)

object V3Geo {
    private val UP = floatArrayOf(0f, 1f, 0f)
    private val DOWN = floatArrayOf(0f, -1f, 0f)

    fun ribbon(out: V3Batch, xs: FloatArray, ys: FloatArray, zs: FloatArray, n: Int, w: Float, c: FloatArray, continuousUv: Boolean = false) {
        if (n < 2) return
        val hw = w * 0.5f
        val lx = FloatArray(n); val lz = FloatArray(n)
        val rx = FloatArray(n); val rz = FloatArray(n)
        var accDist = 0f
        for (j in 0 until n) {
            val j0 = if (j > 0) j - 1 else 0
            val j1 = if (j < n - 1) j + 1 else n - 1
            var tx = xs[j1] - xs[j0]
            var tz = zs[j1] - zs[j0]
            val l = max(sqrt(tx * tx + tz * tz), 1e-5f)
            tx /= l; tz /= l
            val nx = -tz * hw; val nz = tx * hw
            lx[j] = xs[j] + nx; lz[j] = zs[j] + nz
            rx[j] = xs[j] - nx; rz[j] = zs[j] - nz
        }
        if (!continuousUv) {
            for (j in 0 until n - 1) {
                out.quad(
                    floatArrayOf(lx[j], ys[j], lz[j]),
                    floatArrayOf(rx[j], ys[j], rz[j]),
                    floatArrayOf(rx[j + 1], ys[j + 1], rz[j + 1]),
                    floatArrayOf(lx[j + 1], ys[j + 1], lz[j + 1]),
                    c, UP
                )
            }
            return
        }
        var prevL = -1; var prevR = -1
        for (j in 0 until n) {
            if (j > 0) accDist += hypot(xs[j] - xs[j - 1], zs[j] - zs[j - 1])
            val vCoord = accDist / max(w, 2f)
            val il = addRibbonVert(out, lx[j], ys[j], lz[j], c, 0f, vCoord)
            val ir = addRibbonVert(out, rx[j], ys[j], rz[j], c, 1f, vCoord)
            if (j > 0) {
                out.tri(prevL, prevR, ir)
                out.tri(prevL, ir, il)
            }
            prevL = il; prevR = ir
        }
    }

    private fun addRibbonVert(out: V3Batch, x: Float, y: Float, z: Float, c: FloatArray, u: Float, v: Float): Int {
        val idx = out.verts.n / 12
        out.verts.add(x); out.verts.add(y); out.verts.add(z)
        out.verts.add(0f); out.verts.add(1f); out.verts.add(0f)
        out.verts.add(c[0]); out.verts.add(c[1]); out.verts.add(c[2])
        out.verts.add(out.mat)
        out.verts.add(u); out.verts.add(v)
        return idx
    }

    fun box(out: V3Batch, cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float, yaw: Float, c: FloatArray) {
        val cs = cos(yaw); val sn = sin(yaw)
        val ax = floatArrayOf(cs, 0f, -sn)
        val az = floatArrayOf(sn, 0f, cs)
        fun p(sx: Float, sy: Float, sz: Float) = floatArrayOf(
            cx + sx * hx * cs + sz * hz * sn,
            cy + sy * hy,
            cz - sx * hx * sn + sz * hz * cs
        )
        val nax = floatArrayOf(-ax[0], 0f, -ax[2])
        val naz = floatArrayOf(-az[0], 0f, -az[2])
        out.quad(p(1f, -1f, -1f), p(1f, 1f, -1f), p(1f, 1f, 1f), p(1f, -1f, 1f), c, ax)
        out.quad(p(-1f, -1f, 1f), p(-1f, 1f, 1f), p(-1f, 1f, -1f), p(-1f, -1f, -1f), c, nax)
        out.quad(p(-1f, 1f, -1f), p(-1f, 1f, 1f), p(1f, 1f, 1f), p(1f, 1f, -1f), c, UP)
        out.quad(p(-1f, -1f, 1f), p(-1f, -1f, -1f), p(1f, -1f, -1f), p(1f, -1f, 1f), c, DOWN)
        out.quad(p(-1f, -1f, 1f), p(1f, -1f, 1f), p(1f, 1f, 1f), p(-1f, 1f, 1f), c, az)
        out.quad(p(1f, -1f, -1f), p(-1f, -1f, -1f), p(-1f, 1f, -1f), p(1f, 1f, -1f), c, naz)
    }

    fun cylinder(out: V3Batch, cx: Float, by: Float, cz: Float, rb: Float, rt: Float, h: Float, seg: Int, c: FloatArray) {
        val y0 = by; val y1 = by + h
        val bot = floatArrayOf(cx, y0, cz)
        val top = floatArrayOf(cx, y1, cz)
        for (j in 0 until seg) {
            val a0 = 2f * PI.toFloat() * j / seg
            val a1 = 2f * PI.toFloat() * (j + 1) / seg
            val p0 = floatArrayOf(cx + rb * cos(a0), y0, cz + rb * sin(a0))
            val p1 = floatArrayOf(cx + rb * cos(a1), y0, cz + rb * sin(a1))
            val q0 = floatArrayOf(cx + rt * cos(a0), y1, cz + rt * sin(a0))
            val q1 = floatArrayOf(cx + rt * cos(a1), y1, cz + rt * sin(a1))
            out.quad(p0, p1, q1, q0, c)
            out.triangle(top, q0, q1, c, UP)
            out.triangle(bot, p1, p0, c, DOWN)
        }
    }
}

enum class V3FoliageSeason(val sunRed: Float, val sunGreen: Float, val sunBlue: Float) {
    SUMMER(1.00f, 0.99f, 0.97f)
}

data class V3Vec3f(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3Vec3f) = V3Vec3f(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3Vec3f) = V3Vec3f(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = V3Vec3f(x * s, y * s, z * s)
}

data class V3BranchDef(
    val points: List<V3Vec3f>,
    val startRadius: Float,
    val endRadius: Float,
    val radialSegments: Int = 8,
    val tubularSegments: Int = 14,
    val rootFlareAmount: Float = 0.0f
)

data class V3LobeDef(val x: Float, val y: Float, val z: Float, val radius: Float, val countA: Int, val countB: Int = 0)
data class V3SprigInst(val pos: V3Vec3f, val rot: V3Vec3f, val scale: Float, val tint: V3Vec3f)
data class V3TubeMesh(val positions: FloatArray, val normals: FloatArray, val indices: IntArray)
data class V3FrondTier(val count: Int, val pitch: Float, val length: Float, val archDrop: Float, val widthScale: Float, val yOffset: Float)
data class V3FrondPlace(val tierIndex: Int, val pos: V3Vec3f, val yawY: Float, val pitchX: Float, val rollZ: Float)
data class V3NutPlace(val pos: V3Vec3f, val rot: V3Vec3f, val isBrown: Boolean)
data class V3BladePlace(val pos: V3Vec3f, val yawY: Float, val pitchX: Float, val scale: Float)

fun evalCatmullRom(points: List<V3Vec3f>, t: Float): V3Vec3f {
    val clampedT = t.coerceIn(0f, 1f)
    val n = points.size - 1
    val scaled = clampedT * n
    val idx = min(n - 1, scaled.toInt())
    val u = scaled - idx
    val p0 = points[max(0, idx - 1)]; val p1 = points[idx]
    val p2 = points[min(n, idx + 1)]; val p3 = points[min(n, idx + 2)]
    val u2 = u * u; val u3 = u2 * u
    val x = 0.5f * ((2f * p1.x) + (-p0.x + p2.x) * u + (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * u2 + (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * u3)
    val y = 0.5f * ((2f * p1.y) + (-p0.y + p2.y) * u + (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * u2 + (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * u3)
    val z = 0.5f * ((2f * p1.z) + (-p0.z + p2.z) * u + (2f * p0.z - 5f * p1.z + 4f * p2.z - p3.z) * u2 + (-p0.z + 3f * p1.z - 3f * p2.z + p3.z) * u3)
    return V3Vec3f(x, y, z)
}

fun buildV3TubeMesh(def: V3BranchDef): V3TubeMesh {
    val tub = max(1, def.tubularSegments)
    val rad = max(3, def.radialSegments)
    val rings = tub + 1; val per = rad + 1
    val pos = FloatArray(rings * per * 3)
    val nor = FloatArray(rings * per * 3)
    var vp = 0
    for (i in 0 until rings) {
        val t = i.toFloat() / tub
        val c = evalCatmullRom(def.points, t)
        val nC = evalCatmullRom(def.points, min(1f, t + 0.01f))
        val pC = evalCatmullRom(def.points, max(0f, t - 0.01f))
        var tx = nC.x - pC.x; var ty = nC.y - pC.y; var tz = nC.z - pC.z
        val tL = max(1e-6f, sqrt(tx * tx + ty * ty + tz * tz))
        tx /= tL; ty /= tL; tz /= tL
        val up = if (abs(ty) < 0.92f) V3Vec3f(0f, 1f, 0f) else V3Vec3f(1f, 0f, 0f)
        var bx = ty * up.z - tz * up.y; var by = tz * up.x - tx * up.z; var bz = tx * up.y - ty * up.x
        val bL = max(1e-6f, sqrt(bx * bx + by * by + bz * bz))
        bx /= bL; by /= bL; bz /= bL
        val nx = by * tz - bz * ty; val ny = bz * tx - bx * tz; val nz = bx * ty - by * tx
        val flare = if (def.rootFlareAmount > 0f && t < 0.16f) ((0.16f - t) / 0.16f).pow(2) * def.rootFlareAmount else 0f
        val r = def.startRadius * (1f - t) + def.endRadius * t + flare
        for (j in 0 until per) {
            val ang = (j.toFloat() / rad) * PI.toFloat() * 2f
            val ca = cos(ang); val sa = sin(ang)
            val dx = bx * ca + nx * sa; val dy = by * ca + ny * sa; val dz = bz * ca + nz * sa
            pos[vp] = c.x + dx * r; pos[vp + 1] = c.y + dy * r; pos[vp + 2] = c.z + dz * r
            nor[vp] = dx; nor[vp + 1] = dy; nor[vp + 2] = dz
            vp += 3
        }
    }
    val idx = IntArray(tub * rad * 6)
    var ip = 0
    for (i in 0 until tub) for (j in 0 until rad) {
        val a = i * per + j; val b = (i + 1) * per + j
        val c = (i + 1) * per + j + 1; val d = i * per + j + 1
        idx[ip++] = a; idx[ip++] = b; idx[ip++] = d
        idx[ip++] = b; idx[ip++] = c; idx[ip++] = d
    }
    return V3TubeMesh(pos, nor, idx)
}


// ---- Ktv3TreeModels ----


class V3BroadleafModel(private val initialSeed: Long = 4219L) {
    private var rngState = initialSeed

    val trunkDefinition = V3BranchDef(
        points = listOf(
            V3Vec3f(0.00f, 0.00f, 0.00f), V3Vec3f(-0.03f, 0.90f, 0.02f),
            V3Vec3f(0.02f, 1.85f, -0.02f), V3Vec3f(-0.02f, 2.75f, 0.01f),
            V3Vec3f(0.04f, 3.65f, -0.02f), V3Vec3f(-0.03f, 4.55f, 0.02f)
        ),
        startRadius = 0.24f, endRadius = 0.075f, radialSegments = 12, tubularSegments = 26, rootFlareAmount = 0.14f
    )

    val rootButtresses: List<V3BranchDef> = (0 until 6).map { r ->
        val ang = (r.toFloat() / 6f) * PI.toFloat() * 2f + 0.25f
        val ca = cos(ang); val sa = sin(ang)
        V3BranchDef(
            points = listOf(V3Vec3f(ca * 0.12f, 0.42f, sa * 0.12f), V3Vec3f(ca * 0.28f, 0.12f, sa * 0.28f), V3Vec3f(ca * 0.46f, 0.01f, sa * 0.46f)),
            startRadius = 0.09f, endRadius = 0.02f, radialSegments = 7, tubularSegments = 10
        )
    }

    val structuralBranches: List<V3BranchDef> = listOf(
        V3BranchDef(listOf(V3Vec3f(-0.02f, 2.32f, 0.01f), V3Vec3f(-0.72f, 2.28f, 0.12f), V3Vec3f(-1.45f, 2.55f, 0.20f), V3Vec3f(-2.10f, 2.95f, 0.24f)), 0.095f, 0.022f),
        V3BranchDef(listOf(V3Vec3f(-1.15f, 2.42f, 0.16f), V3Vec3f(-1.65f, 2.95f, -0.25f), V3Vec3f(-2.05f, 3.45f, -0.45f)), 0.055f, 0.016f),
        V3BranchDef(listOf(V3Vec3f(-0.01f, 2.75f, -0.01f), V3Vec3f(-0.65f, 3.35f, -0.15f), V3Vec3f(-1.35f, 4.05f, -0.22f), V3Vec3f(-1.95f, 4.65f, -0.18f)), 0.11f, 0.024f),
        V3BranchDef(listOf(V3Vec3f(-0.85f, 3.55f, -0.18f), V3Vec3f(-1.42f, 3.72f, 0.45f), V3Vec3f(-1.92f, 4.05f, 0.85f)), 0.06f, 0.018f),
        V3BranchDef(listOf(V3Vec3f(0.02f, 3.45f, 0.00f), V3Vec3f(-0.48f, 4.25f, 0.18f), V3Vec3f(-0.95f, 5.05f, 0.28f), V3Vec3f(-1.25f, 5.65f, 0.22f)), 0.09f, 0.020f),
        V3BranchDef(listOf(V3Vec3f(0.01f, 2.52f, -0.02f), V3Vec3f(0.68f, 2.75f, 0.14f), V3Vec3f(1.38f, 3.02f, 0.22f), V3Vec3f(2.05f, 3.25f, 0.18f)), 0.095f, 0.022f),
        V3BranchDef(listOf(V3Vec3f(1.05f, 2.88f, 0.18f), V3Vec3f(1.52f, 2.78f, -0.42f), V3Vec3f(1.95f, 3.05f, -0.78f)), 0.055f, 0.016f),
        V3BranchDef(listOf(V3Vec3f(0.02f, 3.15f, 0.02f), V3Vec3f(0.62f, 3.85f, -0.12f), V3Vec3f(1.18f, 4.65f, -0.18f), V3Vec3f(1.55f, 5.45f, -0.12f)), 0.105f, 0.022f),
        V3BranchDef(listOf(V3Vec3f(0.82f, 4.15f, -0.14f), V3Vec3f(1.38f, 4.45f, 0.42f), V3Vec3f(1.78f, 4.82f, 0.78f)), 0.058f, 0.016f),
        V3BranchDef(listOf(V3Vec3f(0.00f, 2.95f, 0.02f), V3Vec3f(0.15f, 3.45f, 0.72f), V3Vec3f(0.28f, 3.92f, 1.38f), V3Vec3f(0.35f, 4.35f, 1.85f)), 0.09f, 0.020f),
        V3BranchDef(listOf(V3Vec3f(0.00f, 3.05f, -0.02f), V3Vec3f(-0.18f, 3.55f, -0.75f), V3Vec3f(-0.32f, 4.05f, -1.42f), V3Vec3f(-0.38f, 4.48f, -1.88f)), 0.09f, 0.020f),
        V3BranchDef(listOf(V3Vec3f(0.02f, 3.85f, 0.00f), V3Vec3f(0.12f, 4.65f, 0.45f), V3Vec3f(0.18f, 5.45f, 0.72f), V3Vec3f(0.14f, 6.08f, 0.55f)), 0.085f, 0.018f),
        V3BranchDef(listOf(V3Vec3f(-0.02f, 4.15f, 0.00f), V3Vec3f(-0.15f, 4.95f, -0.35f), V3Vec3f(-0.22f, 5.72f, -0.52f), V3Vec3f(-0.15f, 6.28f, -0.35f)), 0.08f, 0.018f)
    )

    val foliageLobes: List<V3LobeDef> = listOf(
        V3LobeDef(-2.05f, 3.15f, 0.25f, 0.85f, 22), V3LobeDef(-1.65f, 3.55f, -0.35f, 0.90f, 22),
        V3LobeDef(-1.45f, 4.35f, 0.15f, 1.15f, 32), V3LobeDef(-1.15f, 5.15f, 0.10f, 1.05f, 28),
        V3LobeDef(-1.45f, 4.15f, 0.78f, 0.95f, 24), V3LobeDef(-1.35f, 4.25f, -0.75f, 0.95f, 24),
        V3LobeDef(-0.15f, 5.85f, 0.12f, 1.10f, 32), V3LobeDef(0.05f, 4.95f, 0.25f, 1.25f, 34),
        V3LobeDef(-0.08f, 4.65f, -0.65f, 1.15f, 28), V3LobeDef(0.12f, 4.35f, 1.15f, 1.05f, 26),
        V3LobeDef(-0.18f, 4.25f, -1.25f, 1.05f, 26), V3LobeDef(1.28f, 5.25f, -0.08f, 1.02f, 28),
        V3LobeDef(1.35f, 4.45f, 0.25f, 1.12f, 30), V3LobeDef(1.25f, 4.35f, -0.65f, 0.98f, 24),
        V3LobeDef(1.95f, 3.45f, 0.18f, 0.92f, 24), V3LobeDef(1.65f, 3.65f, -0.55f, 0.88f, 20),
        V3LobeDef(-0.45f, 3.75f, 0.45f, 0.95f, 22), V3LobeDef(0.55f, 3.75f, -0.35f, 0.95f, 22)
    )

    private fun nextFloat(): Float {
        rngState = (rngState * 16807L) % 2147483647L
        return ((rngState - 1L).toDouble() / 2147483646.0).toFloat()
    }

    fun generateLeafSprigs(): List<V3SprigInst> {
        rngState = initialSeed
        val result = ArrayList<V3SprigInst>()
        for (lobe in foliageLobes) {
            repeat(lobe.countA) {
                val theta = nextFloat() * 2f * PI.toFloat()
                val phi = acos((2f * nextFloat() - 1f).coerceIn(-1f, 1f))
                val rad = lobe.radius * (0.35f + 0.65f * cbrt(nextFloat()))
                val px = lobe.x + rad * sin(phi) * cos(theta)
                val py = lobe.y + rad * cos(phi) * 0.88f
                val pz = lobe.z + rad * sin(phi) * sin(theta)
                val rx = (nextFloat() - 0.5f) * PI.toFloat() * 1.4f
                val ry = nextFloat() * PI.toFloat() * 2f
                val rz = (nextFloat() - 0.5f) * PI.toFloat() * 1.4f
                val scale = 0.72f + nextFloat() * 0.52f
                val h = ((py - 2.6f) / 3.8f).coerceIn(0f, 1f)
                val jitter = 0.82f + nextFloat() * 0.34f
                nextFloat() // preserve windPhase draw
                result.add(
                    V3SprigInst(
                        V3Vec3f(px, py, pz), V3Vec3f(rx, ry, rz), scale,
                        V3Vec3f((0.86f + h * 0.22f) * jitter, (0.92f + h * 0.16f) * jitter, (0.80f + h * 0.12f) * jitter)
                    )
                )
            }
        }
        return result
    }
}

class V3CrapeMyrtleModel(private val initialSeed: Long = 7351L) {
    private var rngState = initialSeed

    val trunkDefinition = V3BranchDef(
        points = listOf(
            V3Vec3f(0.00f, 0.00f, 0.00f), V3Vec3f(0.03f, 0.75f, 0.01f),
            V3Vec3f(0.05f, 1.55f, -0.01f), V3Vec3f(0.02f, 2.25f, 0.01f),
            V3Vec3f(0.06f, 3.15f, -0.02f), V3Vec3f(0.02f, 4.25f, 0.01f), V3Vec3f(-0.04f, 5.45f, 0.00f)
        ),
        startRadius = 0.145f, endRadius = 0.035f, radialSegments = 12, tubularSegments = 28, rootFlareAmount = 0.085f
    )

    val structuralBranches: List<V3BranchDef> = listOf(
        V3BranchDef(listOf(V3Vec3f(0.03f, 2.08f, 0.00f), V3Vec3f(-0.45f, 2.22f, 0.08f), V3Vec3f(-0.95f, 2.52f, 0.14f), V3Vec3f(-1.25f, 2.95f, 0.12f)), 0.045f, 0.012f),
        V3BranchDef(listOf(V3Vec3f(0.04f, 2.05f, 0.00f), V3Vec3f(0.42f, 2.02f, 0.06f), V3Vec3f(0.78f, 2.22f, 0.10f), V3Vec3f(0.95f, 2.65f, 0.08f)), 0.040f, 0.010f),
        V3BranchDef(listOf(V3Vec3f(0.02f, 2.22f, 0.00f), V3Vec3f(-0.32f, 2.85f, -0.06f), V3Vec3f(-0.62f, 3.65f, -0.10f), V3Vec3f(-1.05f, 4.55f, -0.08f), V3Vec3f(-1.45f, 5.55f, -0.05f)), 0.075f, 0.016f),
        V3BranchDef(listOf(V3Vec3f(-0.55f, 3.45f, -0.08f), V3Vec3f(-1.12f, 3.85f, 0.25f), V3Vec3f(-1.62f, 4.35f, 0.38f)), 0.045f, 0.012f),
        V3BranchDef(listOf(V3Vec3f(-0.75f, 3.95f, -0.09f), V3Vec3f(-1.28f, 4.65f, -0.35f), V3Vec3f(-1.68f, 5.35f, -0.45f)), 0.045f, 0.012f),
        V3BranchDef(listOf(V3Vec3f(0.04f, 2.42f, 0.01f), V3Vec3f(0.38f, 3.15f, 0.08f), V3Vec3f(0.75f, 4.05f, 0.12f), V3Vec3f(1.12f, 4.95f, 0.08f), V3Vec3f(1.38f, 5.75f, 0.04f)), 0.078f, 0.016f),
        V3BranchDef(listOf(V3Vec3f(0.58f, 3.65f, 0.10f), V3Vec3f(1.15f, 4.05f, -0.25f), V3Vec3f(1.65f, 4.48f, -0.38f)), 0.046f, 0.012f),
        V3BranchDef(listOf(V3Vec3f(0.82f, 4.25f, 0.10f), V3Vec3f(1.32f, 4.78f, 0.35f), V3Vec3f(1.68f, 5.32f, 0.48f)), 0.044f, 0.012f),
        V3BranchDef(listOf(V3Vec3f(0.04f, 3.35f, -0.01f), V3Vec3f(-0.22f, 4.35f, 0.15f), V3Vec3f(-0.38f, 5.45f, 0.22f), V3Vec3f(-0.45f, 6.45f, 0.15f)), 0.062f, 0.014f),
        V3BranchDef(listOf(V3Vec3f(0.04f, 3.55f, 0.01f), V3Vec3f(0.25f, 4.55f, -0.14f), V3Vec3f(0.38f, 5.65f, -0.18f), V3Vec3f(0.32f, 6.65f, -0.12f)), 0.062f, 0.014f),
        V3BranchDef(listOf(V3Vec3f(0.02f, 2.65f, 0.02f), V3Vec3f(0.08f, 3.45f, 0.55f), V3Vec3f(0.14f, 4.35f, 0.98f), V3Vec3f(0.18f, 5.25f, 1.25f)), 0.065f, 0.014f),
        V3BranchDef(listOf(V3Vec3f(0.02f, 2.75f, -0.02f), V3Vec3f(-0.10f, 3.55f, -0.58f), V3Vec3f(-0.16f, 4.45f, -1.02f), V3Vec3f(-0.20f, 5.35f, -1.28f)), 0.065f, 0.014f)
    )

    val crownLobes: List<V3LobeDef> = listOf(
        V3LobeDef(-1.05f, 2.85f, 0.12f, 0.65f, 16, 5), V3LobeDef(0.88f, 2.75f, 0.10f, 0.60f, 14, 6),
        V3LobeDef(-1.15f, 3.85f, 0.15f, 0.88f, 24, 11), V3LobeDef(1.15f, 3.95f, 0.12f, 0.88f, 24, 11),
        V3LobeDef(-0.12f, 3.95f, 0.75f, 0.85f, 22, 10), V3LobeDef(0.08f, 3.95f, -0.75f, 0.85f, 22, 10),
        V3LobeDef(-1.38f, 4.85f, 0.08f, 0.96f, 26, 14), V3LobeDef(1.35f, 4.95f, 0.08f, 0.96f, 26, 15),
        V3LobeDef(-0.55f, 4.85f, 0.65f, 0.95f, 24, 13), V3LobeDef(0.55f, 4.85f, -0.65f, 0.95f, 24, 13),
        V3LobeDef(0.02f, 4.65f, 0.05f, 1.05f, 26, 12), V3LobeDef(-1.35f, 5.75f, -0.05f, 0.78f, 18, 12),
        V3LobeDef(1.22f, 5.75f, 0.05f, 0.82f, 18, 14), V3LobeDef(-0.25f, 6.15f, 0.12f, 0.88f, 22, 16),
        V3LobeDef(0.22f, 6.35f, -0.10f, 0.82f, 20, 15)
    )

    private fun nextFloat(): Float {
        rngState = (rngState * 16807L) % 2147483647L
        return ((rngState - 1L).toDouble() / 2147483646.0).toFloat()
    }

    fun generateCanopy(): Pair<List<V3SprigInst>, List<V3SprigInst>> {
        rngState = initialSeed
        val leaves = ArrayList<V3SprigInst>()
        val blossoms = ArrayList<V3SprigInst>()
        for (lobe in crownLobes) {
            repeat(lobe.countA) {
                val theta = nextFloat() * 2f * PI.toFloat()
                val phi = acos((2f * nextFloat() - 1f).coerceIn(-1f, 1f))
                val rad = lobe.radius * (0.25f + 0.72f * cbrt(nextFloat()))
                val px = lobe.x + rad * sin(phi) * cos(theta)
                val py = lobe.y + rad * cos(phi) * 0.95f
                val pz = lobe.z + rad * sin(phi) * sin(theta)
                val rx = (nextFloat() - 0.5f) * PI.toFloat() * 1.3f
                val ry = nextFloat() * PI.toFloat() * 2f
                val rz = (nextFloat() - 0.5f) * PI.toFloat() * 1.3f
                val scale = 0.72f + nextFloat() * 0.48f
                val h = ((py - 2.4f) / 4.2f).coerceIn(0f, 1f)
                val j = 0.85f + nextFloat() * 0.30f
                nextFloat()
                leaves.add(V3SprigInst(V3Vec3f(px, py, pz), V3Vec3f(rx, ry, rz), scale, V3Vec3f((0.85f + h * 0.18f) * j, (0.92f + h * 0.15f) * j, (0.85f + h * 0.14f) * j)))
            }
            repeat(lobe.countB) {
                val theta = nextFloat() * 2f * PI.toFloat()
                val phi = acos((2f * nextFloat() - 1f).coerceIn(-1f, 1f))
                val rad = lobe.radius * (0.58f + 0.48f * nextFloat())
                val px = lobe.x + rad * sin(phi) * cos(theta)
                val py = lobe.y + kotlin.math.abs(rad * cos(phi)) * 0.85f + 0.12f
                val pz = lobe.z + rad * sin(phi) * sin(theta)
                val rx = (nextFloat() - 0.5f) * 0.55f
                val ry = nextFloat() * PI.toFloat() * 2f
                val rz = (nextFloat() - 0.5f) * 0.55f
                val scale = 0.78f + nextFloat() * 0.52f
                val tone = 0.88f + nextFloat() * 0.24f
                nextFloat()
                blossoms.add(V3SprigInst(V3Vec3f(px, py, pz), V3Vec3f(rx, ry, rz), scale, V3Vec3f(tone, tone * 0.96f, tone)))
            }
        }
        return leaves to blossoms
    }
}

class V3CoconutPalmModel(private val initialSeed: Long = 13579L) {
    private var rngState = initialSeed

    val trunkPoints: List<V3Vec3f> = listOf(
        V3Vec3f(0.32f, 0.15f, 0.00f), V3Vec3f(0.12f, 1.55f, 0.04f),
        V3Vec3f(0.02f, 3.15f, 0.06f), V3Vec3f(0.04f, 4.75f, 0.03f), V3Vec3f(0.14f, 6.25f, -0.02f)
    )

    val frondTiers = listOf(
        V3FrondTier(5, -0.92f, 2.35f, 0.65f, 0.82f, 0.42f),
        V3FrondTier(7, -0.45f, 3.05f, 1.15f, 0.98f, 0.30f),
        V3FrondTier(8, 0.02f, 3.35f, 1.55f, 1.05f, 0.16f),
        V3FrondTier(6, 0.46f, 3.10f, 1.85f, 0.96f, 0.02f)
    )

    private fun nextFloat(): Float {
        rngState = (rngState * 16807L) % 2147483647L
        return ((rngState - 1L).toDouble() / 2147483646.0).toFloat()
    }

    fun evaluateTrunkPoint(t: Float): V3Vec3f = evalCatmullRom(trunkPoints, t)

    fun evaluateTrunkRadius(u: Float, v: Float, ringCount: Int = 34): Float {
        val cU = u.coerceIn(0f, 1f)
        val flare = max(0f, 1f - cU * 4.5f).pow(2.2f) * 0.14f
        val taper = 0.25f * (1f - cU * 0.44f) + flare
        val ringPhase = (cU * ringCount) % 1f
        val step = sin(ringPhase * PI.toFloat()) * 0.014f * (1f - cU * 0.3f)
        val wobble = sin(v * PI.toFloat() * 6f + cU * 25f) * 0.004f
        return taper + step + wobble
    }

    fun generateCoconuts(n: Int = 11): List<V3NutPlace> = (0 until n).map { i ->
        val ang = (i.toFloat() / n) * PI.toFloat() * 2f + (i % 2) * 0.25f
        val rad = 0.21f + (i % 2) * 0.04f
        V3NutPlace(V3Vec3f(cos(ang) * rad, -0.06f - (i % 3) * 0.08f, sin(ang) * rad), V3Vec3f(sin(ang) * 0.3f, ang, cos(ang) * 0.3f), i % 3 == 0)
    }

    fun generateBasalGrass(n: Int = 34): List<V3BladePlace> {
        rngState = initialSeed + 101L
        return (0 until n).map { i ->
            val ang = (i.toFloat() / n) * PI.toFloat() * 2f + nextFloat() * 0.2f
            val r = 0.26f + nextFloat() * 0.28f
            val p = V3Vec3f(cos(ang) * r, 0f, sin(ang) * r)
            val pitch = 0.25f + nextFloat() * 0.45f
            val sc = 0.65f + nextFloat() * 0.65f
            nextFloat()
            V3BladePlace(p, -ang + PI.toFloat() * 0.5f, pitch, sc)
        }
    }

    fun generateFrondPlacements(): List<V3FrondPlace> {
        rngState = initialSeed
        val list = ArrayList<V3FrondPlace>()
        frondTiers.forEachIndexed { tierIdx, tier ->
            repeat(tier.count) { i ->
                val az = (i.toFloat() / tier.count) * PI.toFloat() * 2f + tierIdx * 0.48f + (nextFloat() - 0.5f) * 0.18f
                val yOff = tier.yOffset + (nextFloat() - 0.5f) * 0.05f
                val pitch = tier.pitch + (nextFloat() - 0.5f) * 0.12f
                val roll = (nextFloat() - 0.5f) * 0.16f
                nextFloat()
                list.add(V3FrondPlace(tierIdx, V3Vec3f(sin(az) * 0.11f, yOff, cos(az) * 0.11f), az, pitch, roll))
            }
        }
        return list
    }

    fun buildFrondMesh(length: Float, archDrop: Float, widthScale: Float): V3TubeMesh {
        val pos = ArrayList<Float>(); val nor = ArrayList<Float>(); val idx = ArrayList<Int>()
        var vertOffset = 0
        fun spine(t: Float) = V3Vec3f(0f, sin(t * PI.toFloat() * 0.68f) * (length * 0.24f) - t.pow(2.15f) * archDrop, t * length)
        fun norm(v: V3Vec3f): V3Vec3f {
            val l = max(1e-6f, sqrt(v.x * v.x + v.y * v.y + v.z * v.z))
            return V3Vec3f(v.x / l, v.y / l, v.z / l)
        }
        fun cross(a: V3Vec3f, b: V3Vec3f) = V3Vec3f(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)

        val stemSegs = 20; val stemSides = 5; val up = V3Vec3f(0f, 1f, 0f)
        for (i in 0..stemSegs) {
            val t = i.toFloat() / stemSegs
            val pt = spine(t); val nPt = spine(min(1f, t + 0.01f))
            val tan = norm(nPt - pt); val right = norm(cross(tan, up)); val rUp = norm(cross(right, tan))
            val r = 0.032f * (1f - t * 0.85f) + 0.004f
            for (s in 0..stemSides) {
                val ang = (s.toFloat() / stemSides) * PI.toFloat() * 2f
                val ca = cos(ang); val sa = sin(ang)
                val vP = pt + right * (ca * r) + rUp * (sa * r * 0.75f)
                val n = norm(right * ca + rUp * sa)
                pos.add(vP.x); pos.add(vP.y); pos.add(vP.z)
                nor.add(n.x); nor.add(n.y); nor.add(n.z)
            }
        }
        for (i in 0 until stemSegs) for (s in 0 until stemSides) {
            val a = vertOffset + i * (stemSides + 1) + s; val b = a + stemSides + 1
            idx.add(a); idx.add(b); idx.add(a + 1); idx.add(a + 1); idx.add(b); idx.add(b + 1)
        }
        vertOffset += (stemSegs + 1) * (stemSides + 1)

        val pairs = 36; val lSegs = 5
        for (p in 0 until pairs) {
            val t = 0.09f + (p.toFloat() / (pairs - 1)) * 0.89f
            val sPt = spine(t); val nPt = spine(min(1f, t + 0.01f))
            val tan = norm(nPt - sPt); val right = norm(cross(tan, up)); val lUp = norm(cross(right, tan))
            val env = sin(((t - 0.05f) / 0.95f).coerceIn(0f, 1f).pow(0.72f) * PI.toFloat())
            val lLen = (0.28f + env * 0.78f) * widthScale
            val lWid = 0.025f + env * 0.016f
            for (side in floatArrayOf(-1f, 1f)) {
                val sweep = 0.42f + t * 0.38f
                val lDir = norm(right * (side * cos(sweep)) + tan * sin(sweep))
                var lPerp = norm(cross(tan, lDir))
                if (lPerp.y < 0f) lPerp = lPerp * -1f
                val sv = vertOffset
                for (j in 0..lSegs) {
                    val u = j.toFloat() / lSegs
                    val w = lWid * sin((1f - u).pow(0.65f) * PI.toFloat() * 0.5f) * (if (j == 0) 0.65f else 1f)
                    val reach = u * lLen
                    val arcY = sin(u * PI.toFloat() * 0.6f) * (lLen * 0.28f * (1f - t * 0.5f)) - u.pow(2f) * (lLen * (0.48f + t * 0.35f))
                    val cPos = sPt + lDir * reach + lUp * arcY
                    val drop = -w * 0.25f
                    val le = cPos + tan * (-w) + lUp * drop
                    val mr = cPos + lUp * (w * 0.12f)
                    val re = cPos + tan * w + lUp * drop
                    pos.add(le.x); pos.add(le.y); pos.add(le.z)
                    pos.add(mr.x); pos.add(mr.y); pos.add(mr.z)
                    pos.add(re.x); pos.add(re.y); pos.add(re.z)
                    val nL = norm(lPerp + tan * -0.35f); val nR = norm(lPerp + tan * 0.35f)
                    nor.add(nL.x); nor.add(nL.y); nor.add(nL.z)
                    nor.add(lPerp.x); nor.add(lPerp.y); nor.add(lPerp.z)
                    nor.add(nR.x); nor.add(nR.y); nor.add(nR.z)
                }
                for (j in 0 until lSegs) {
                    val r0 = sv + j * 3; val r1 = sv + (j + 1) * 3
                    idx.add(r0); idx.add(r1); idx.add(r0 + 1); idx.add(r0 + 1); idx.add(r1); idx.add(r1 + 1)
                    idx.add(r0 + 1); idx.add(r1 + 1); idx.add(r0 + 2); idx.add(r0 + 2); idx.add(r1 + 1); idx.add(r1 + 2)
                }
                vertOffset += (lSegs + 1) * 3
            }
        }
        return V3TubeMesh(pos.toFloatArray(), nor.toFloatArray(), idx.toIntArray())
    }
}


// ---- Ktv3TreeBuilders ----


class V3TreeBatchSet(
    val kind: Int,
    val full: V3Batch,
    val far: V3Batch,
    val inst: FloatArray,
    val count: Int,
    val nativeHeight: Float
)

class V3TreeKit(private val pal: List<FloatArray>, private val upgradedRealistic: Boolean) {
    val full = Array(3) { V3Batch() }
    val far = Array(3) { V3Batch() }
    val nativeHeight = FloatArray(3)

    private val ident3 = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    private val origin = floatArrayOf(0f, 0f, 0f)
    private val upVec = floatArrayOf(0f, 1f, 0f)
    private val downVec = floatArrayOf(0f, -1f, 0f)

    private val sprigM2 = mul3(rotX(0.28f), rotY(0.48f * PI.toFloat()))
    private val sprigM3 = mul3(rotZ(0.35f), rotX(0.42f * PI.toFloat()))
    private val leafM2 = mul3(rotX(0.24f), rotY(0.48f * PI.toFloat()))
    private val leafM3 = mul3(rotZ(0.32f), rotX(0.40f * PI.toFloat()))

    private val panicleRaw = arrayOf(
        floatArrayOf(-0.34f, -0.43f, 0f), floatArrayOf(0.34f, -0.43f, 0f), floatArrayOf(0.30f, 0f, 0f),
        floatArrayOf(0.16f, 0.30f, 0f), floatArrayOf(0f, 0.43f, 0f), floatArrayOf(-0.16f, 0.30f, 0f), floatArrayOf(-0.30f, 0f, 0f)
    )

    init {
        buildBroadleaf()
        buildCrape()
        buildPalm()
        for (k in 0 until 3) nativeHeight[k] = topOf(full[k])
    }

    private fun topOf(b: V3Batch): Float {
        var top = 0f; var v = 0
        while (v < b.verts.n) {
            top = max(top, b.verts.a[v + 1])
            v += 12
        }
        return max(1f, top)
    }

    private fun buildBroadleaf() {
        val tree = V3BroadleafModel()
        val bark = pal[20]; val leaf = pal[21]
        val out = full[0]
        out.mat = 20f
        addTube(out, buildV3TubeMesh(tree.trunkDefinition), bark)
        for (r in tree.rootButtresses) addTube(out, buildV3TubeMesh(r), bark)
        for (b in tree.structuralBranches) addTube(out, buildV3TubeMesh(b), bark)

        out.mat = 21f
        val sprigs = tree.generateLeafSprigs()
        val pieces = crossedCard(0.92f, sprigM2, sprigM3)
        var sr = 0f; var sg = 0f; var sb = 0f
        for (s in sprigs) {
            emitCardPieces(out, pieces, s.rot, s.scale, s.pos, tinted(leaf, s.tint))
            sr += s.tint.x; sg += s.tint.y; sb += s.tint.z
        }
        val n = max(1, sprigs.size).toFloat()
        val leafAvg = floatArrayOf(leaf[0] * sr / n, leaf[1] * sg / n, leaf[2] * sb / n)

        val fo = far[0]
        fo.mat = 20f
        addTube(fo, buildV3TubeMesh(tree.trunkDefinition.copy(radialSegments = if (upgradedRealistic) 8 else 6, tubularSegments = 8)), bark)
        if (upgradedRealistic) {
            // Upgrade from 1 coarse 8x6 lump ellipsoid to lush multi-lobe sculpted canopy clusters
            for (r in tree.rootButtresses) addTube(fo, buildV3TubeMesh(r.copy(radialSegments = 5, tubularSegments = 4)), bark)
            fo.mat = 21f
            tree.foliageLobes.forEachIndexed { idx, l ->
                if (idx % 2 == 0 || l.radius >= 1.0f) {
                    val shade = 0.88f + (l.y - 3.0f) * 0.06f
                    val lc = floatArrayOf(leafAvg[0] * shade, leafAvg[1] * shade, leafAvg[2] * shade)
                    emitEllipsoid(fo, l.radius * 0.96f, l.radius * 0.86f, l.radius * 0.96f, 10, 7, lc, ident3, floatArrayOf(l.x, l.y, l.z), 0.14f)
                }
            }
        } else {
            var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE
            var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            var z0 = Float.MAX_VALUE; var z1 = -Float.MAX_VALUE
            for (l in tree.foliageLobes) {
                x0 = min(x0, l.x - l.radius); x1 = max(x1, l.x + l.radius)
                y0 = min(y0, l.y - l.radius); y1 = max(y1, l.y + l.radius)
                z0 = min(z0, l.z - l.radius); z1 = max(z1, l.z + l.radius)
            }
            fo.mat = 21f
            emitEllipsoid(fo, (x1 - x0) / 2f * 0.9f, (y1 - y0) / 2f * 0.9f, (z1 - z0) / 2f * 0.9f, 8, 6, leafAvg, ident3,
                floatArrayOf((x0 + x1) / 2f, (y0 + y1) / 2f, (z0 + z1) / 2f), 0.07f)
        }
    }

    private fun buildCrape() {
        val tree = V3CrapeMyrtleModel()
        val bark = pal[20]; val leafCol = pal[21]; val blossomCol = pal[24]
        val out = full[1]
        out.mat = 20f
        addTube(out, buildV3TubeMesh(tree.trunkDefinition), bark)
        for (b in tree.structuralBranches) addTube(out, buildV3TubeMesh(b), bark)

        val (leaves, blossoms) = tree.generateCanopy()
        out.mat = 21f
        val leafPieces = crossedCard(0.84f, leafM2, leafM3)
        var lr = 0f; var lg = 0f; var lb = 0f
        for (l in leaves) {
            emitCardPieces(out, leafPieces, l.rot, l.scale, l.pos, tinted(leafCol, l.tint))
            lr += l.tint.x; lg += l.tint.y; lb += l.tint.z
        }
        out.mat = 24f
        val panicle = listOf(piece(panicleRaw, ident3), piece(panicleRaw, leafM2), piece(panicleRaw, leafM3))
        for (b in blossoms) emitCardPieces(out, panicle, b.rot, b.scale, b.pos, tinted(blossomCol, b.tint))

        val nl = max(1, leaves.size).toFloat()
        val leafAvg = floatArrayOf(leafCol[0] * lr / nl, leafCol[1] * lg / nl, leafCol[2] * lb / nl)

        val fo = far[1]
        fo.mat = 20f
        addTube(fo, buildV3TubeMesh(tree.trunkDefinition.copy(radialSegments = if (upgradedRealistic) 8 else 6, tubularSegments = 8)), bark)
        if (upgradedRealistic) {
            // Upgrade far crape myrtle to multi-cluster vase crown + delicate blossom clusters visible from afar!
            tree.crownLobes.forEachIndexed { idx, l ->
                if (idx % 2 == 0 || l.countB >= 13) {
                    fo.mat = 21f
                    emitEllipsoid(fo, l.radius * 0.90f, l.radius * 0.85f, l.radius * 0.90f, 9, 6, leafAvg, ident3, floatArrayOf(l.x, l.y, l.z), 0.12f)
                    if (l.countB >= 12) {
                        fo.mat = 24f
                        emitEllipsoid(fo, l.radius * 0.42f, l.radius * 0.36f, l.radius * 0.42f, 7, 5, blossomCol, ident3,
                            floatArrayOf(l.x * 1.08f, l.y + l.radius * 0.45f, l.z * 1.08f), 0.15f)
                    }
                }
            }
        } else {
            var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE
            var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            var z0 = Float.MAX_VALUE; var z1 = -Float.MAX_VALUE
            for (l in tree.crownLobes) {
                x0 = min(x0, l.x - l.radius); x1 = max(x1, l.x + l.radius)
                y0 = min(y0, l.y - l.radius); y1 = max(y1, l.y + l.radius)
                z0 = min(z0, l.z - l.radius); z1 = max(z1, l.z + l.radius)
            }
            fo.mat = 21f
            emitEllipsoid(fo, (x1 - x0) / 2f * 0.85f, (y1 - y0) / 2f * 0.9f, (z1 - z0) / 2f * 0.85f, 8, 6, leafAvg, ident3,
                floatArrayOf((x0 + x1) / 2f, (y0 + y1) / 2f, (z0 + z1) / 2f), 0.07f)
        }
    }

    private fun buildPalm() {
        val palm = V3CoconutPalmModel()
        val bark = pal[20]; val frond = pal[23]
        val top = palm.evaluateTrunkPoint(1f)
        val out = full[2]

        out.mat = 20f
        addMesh(out, palmTrunk(palm, 90, 28), bark, ident3, origin)
        out.mat = -1f
        emitCylinder(out, 0.17f, 0.22f, 0.65f, 18, v3HexCol(0x4b5e26), floatArrayOf(top.x, top.y + 0.15f, top.z), true)
        for (nut in palm.generateCoconuts(11)) {
            val col = if (nut.isBrown) v3HexCol(0x6b5128) else v3HexCol(0x4d7324)
            emitEllipsoid(out, 0.14f * 0.92f, 0.14f * 1.15f, 0.14f * 0.92f, 12, 10, col,
                eulerXyz(nut.rot.x, nut.rot.y, nut.rot.z), floatArrayOf(top.x + nut.pos.x, top.y + nut.pos.y, top.z + nut.pos.z))
        }
        out.mat = 23f
        val tiers = palm.frondTiers.map { palm.buildFrondMesh(it.length, it.archDrop, it.widthScale) }
        for (p in palm.generateFrondPlacements()) {
            addMesh(out, tiers[p.tierIndex], frond, eulerYxz(p.pitchX, p.yawY, p.rollZ), floatArrayOf(top.x + p.pos.x, top.y + p.pos.y, top.z + p.pos.z))
        }
        out.mat = 27f
        for (b in palm.generateBasalGrass(34)) emitBlade(out, b, pal[27])
        out.mat = 28f
        emitCone(out, 0.32f, -0.02f, 0f, 1.35f, 0.46f, 24, pal[28])

        val fo = far[2]
        fo.mat = 20f
        addMesh(fo, palmTrunk(palm, if (upgradedRealistic) 22 else 14, 8), bark, ident3, origin)
        fo.mat = -1f
        emitCylinder(fo, 0.17f, 0.22f, 0.65f, 12, v3HexCol(0x4b5e26), floatArrayOf(top.x, top.y + 0.15f, top.z), false)
        fo.mat = 28f
        emitCone(fo, 0.32f, -0.02f, 0f, 1.35f, 0.46f, if (upgradedRealistic) 16 else 12, pal[28])
        fo.mat = 23f
        val segs = if (upgradedRealistic) 10 else 6
        val edges = palm.frondTiers.map { ribbonEdges(it.length, it.archDrop, it.widthScale, segs) }
        for (p in palm.generateFrondPlacements()) {
            val e = edges[p.tierIndex]
            val m = eulerYxz(p.pitchX, p.yawY, p.rollZ)
            val t = floatArrayOf(top.x + p.pos.x, top.y + p.pos.y, top.z + p.pos.z)
            for (k in 0 until segs) {
                val l0 = place(m, 1f, t, e[0][k][0], e[0][k][1], e[0][k][2])
                val l1 = place(m, 1f, t, e[0][k + 1][0], e[0][k + 1][1], e[0][k + 1][2])
                val m0 = place(m, 1f, t, 0f, (e[0][k][1] + e[1][k][1]) * 0.5f + 0.08f, e[0][k][2])
                val m1 = place(m, 1f, t, 0f, (e[0][k + 1][1] + e[1][k + 1][1]) * 0.5f + 0.08f, e[0][k + 1][2])
                val r0 = place(m, 1f, t, e[1][k][0], e[1][k][1], e[1][k][2])
                val r1 = place(m, 1f, t, e[1][k + 1][0], e[1][k + 1][1], e[1][k + 1][2])
                if (upgradedRealistic) {
                    // V-ridged sculptural far frond instead of flat card strip
                    fo.triangle(l0, m0, l1, frond); fo.triangle(m0, m1, l1, frond)
                    fo.triangle(m0, r0, m1, frond); fo.triangle(r0, r1, m1, frond)
                } else {
                    fo.triangle(l0, r0, l1, frond); fo.triangle(r0, r1, l1, frond)
                }
            }
        }
    }

    private class Piece(val pts: Array<FloatArray>, val normal: FloatArray)

    private fun piece(raw: Array<FloatArray>, m: FloatArray) =
        Piece(Array(raw.size) { i -> apply3(m, raw[i][0], raw[i][1], raw[i][2]) }, unit3(apply3(m, 0f, 0f, 1f)))

    private fun rect(w: Float, h: Float) = arrayOf(
        floatArrayOf(-w / 2f, h / 2f, 0f), floatArrayOf(w / 2f, h / 2f, 0f),
        floatArrayOf(w / 2f, -h / 2f, 0f), floatArrayOf(-w / 2f, -h / 2f, 0f)
    )

    private fun crossedCard(size: Float, m2: FloatArray, m3: FloatArray) = listOf(
        piece(rect(size, size), ident3), piece(rect(size, size), m2), piece(rect(size * 0.92f, size * 0.92f), m3)
    )

    private fun emitCardPieces(out: V3Batch, pieces: List<Piece>, rot: V3Vec3f, s: Float, pos: V3Vec3f, col: FloatArray) {
        val m = eulerXyz(rot.x, rot.y, rot.z); val t = floatArrayOf(pos.x, pos.y, pos.z)
        for (pc in pieces) {
            val w = Array(pc.pts.size) { i -> place(m, s, t, pc.pts[i][0], pc.pts[i][1], pc.pts[i][2]) }
            val n = unit3(apply3(m, pc.normal[0], pc.normal[1], pc.normal[2]))
            if (w.size == 4) out.quad(w[0], w[1], w[2], w[3], col, n)
            else for (k in 1 until w.size - 1) out.triangle(w[0], w[k], w[k + 1], col, n)
        }
    }

    private fun addTube(out: V3Batch, mesh: V3TubeMesh, col: FloatArray) = addMesh(out, mesh, col, ident3, origin)

    private fun addMesh(out: V3Batch, mesh: V3TubeMesh, col: FloatArray, m: FloatArray, t: FloatArray) {
        val n = mesh.positions.size / 3; val map = IntArray(n)
        for (v in 0 until n) {
            val p = place(m, 1f, t, mesh.positions[3 * v], mesh.positions[3 * v + 1], mesh.positions[3 * v + 2])
            val q = unit3(apply3(m, mesh.normals[3 * v], mesh.normals[3 * v + 1], mesh.normals[3 * v + 2]))
            map[v] = out.vertex(p[0], p[1], p[2], q[0], q[1], q[2], col)
        }
        var k = 0
        while (k < mesh.indices.size) {
            out.tri(map[mesh.indices[k]], map[mesh.indices[k + 1]], map[mesh.indices[k + 2]]); k += 3
        }
    }

    private fun emitEllipsoid(out: V3Batch, rx: Float, ry: Float, rz: Float, seg: Int, ring: Int, col: FloatArray, m: FloatArray, t: FloatArray, lump: Float = 0f) {
        val grid = IntArray((ring + 1) * (seg + 1))
        for (i in 0..ring) {
            val th = PI.toFloat() * i / ring; val st = sin(th); val ct = cos(th)
            for (j in 0..seg) {
                val ph = 2f * PI.toFloat() * j / seg; val cp = cos(ph); val sp = sin(ph)
                val bump = 1f + lump * (0.6f * sin(5f * th + 2f * ph) + 0.4f * cos(7f * ph - 3f * th))
                val p = place(m, 1f, t, rx * bump * st * cp, ry * bump * ct, rz * bump * st * sp)
                val n = unit3(apply3(m, st * cp / rx, ct / ry, st * sp / rz))
                grid[i * (seg + 1) + j] = out.vertex(p[0], p[1], p[2], n[0], n[1], n[2], col)
            }
        }
        for (i in 0 until ring) for (j in 0 until seg) {
            val a = grid[i * (seg + 1) + j]; val b = grid[(i + 1) * (seg + 1) + j]
            val c = grid[(i + 1) * (seg + 1) + j + 1]; val d = grid[i * (seg + 1) + j + 1]
            out.tri(a, b, d); out.tri(b, c, d)
        }
    }

    private fun emitCylinder(out: V3Batch, rb: Float, rt: Float, h: Float, seg: Int, col: FloatArray, c: FloatArray, caps: Boolean) {
        val y0 = c[1] - h / 2f; val y1 = c[1] + h / 2f
        val bot = floatArrayOf(c[0], y0, c[2]); val top = floatArrayOf(c[0], y1, c[2])
        for (j in 0 until seg) {
            val a0 = 2f * PI.toFloat() * j / seg; val a1 = 2f * PI.toFloat() * (j + 1) / seg
            val p0 = floatArrayOf(c[0] + rb * cos(a0), y0, c[2] + rb * sin(a0))
            val p1 = floatArrayOf(c[0] + rb * cos(a1), y0, c[2] + rb * sin(a1))
            val q0 = floatArrayOf(c[0] + rt * cos(a0), y1, c[2] + rt * sin(a0))
            val q1 = floatArrayOf(c[0] + rt * cos(a1), y1, c[2] + rt * sin(a1))
            out.quad(p0, p1, q1, q0, col)
            if (caps) { out.triangle(top, q0, q1, col, upVec); out.triangle(bot, p1, p0, col, downVec) }
        }
    }

    private fun emitCone(out: V3Batch, cx: Float, by: Float, cz: Float, r: Float, h: Float, seg: Int, col: FloatArray) {
        val apex = floatArrayOf(cx, by + h, cz); val centre = floatArrayOf(cx, by, cz)
        for (j in 0 until seg) {
            val a0 = 2f * PI.toFloat() * j / seg; val a1 = 2f * PI.toFloat() * (j + 1) / seg
            val p = floatArrayOf(cx + r * cos(a0), by, cz + r * sin(a0))
            val q = floatArrayOf(cx + r * cos(a1), by, cz + r * sin(a1))
            out.triangle(p, q, apex, col); out.triangle(centre, q, p, col, downVec)
        }
    }

    private fun palmTrunk(palm: V3CoconutPalmModel, tub: Int, rad: Int): V3TubeMesh {
        val rings = tub + 1; val per = rad + 1
        val pos = FloatArray(rings * per * 3); val nor = FloatArray(rings * per * 3)
        var w = 0
        for (i in 0 until rings) {
            val u = i.toFloat() / tub; val c = palm.evaluateTrunkPoint(u)
            val a = palm.evaluateTrunkPoint(max(0f, u - 0.004f)); val b = palm.evaluateTrunkPoint(min(1f, u + 0.004f))
            val tan = unit3(floatArrayOf(b.x - a.x, b.y - a.y, b.z - a.z))
            val ref = if (abs(tan[1]) < 0.92f) upVec else floatArrayOf(1f, 0f, 0f)
            val bin = unit3(floatArrayOf(tan[1] * ref[2] - tan[2] * ref[1], tan[2] * ref[0] - tan[0] * ref[2], tan[0] * ref[1] - tan[1] * ref[0]))
            val nrm = floatArrayOf(bin[1] * tan[2] - bin[2] * tan[1], bin[2] * tan[0] - bin[0] * tan[2], bin[0] * tan[1] - bin[1] * tan[0])
            for (j in 0..rad) {
                val v = j.toFloat() / rad; val ang = 2f * PI.toFloat() * v
                val cs = cos(ang); val sn = sin(ang)
                val dx = cs * nrm[0] + sn * bin[0]; val dy = cs * nrm[1] + sn * bin[1]; val dz = cs * nrm[2] + sn * bin[2]
                val r = palm.evaluateTrunkRadius(u, v, 34)
                pos[w] = c.x + dx * r; pos[w + 1] = c.y + dy * r; pos[w + 2] = c.z + dz * r
                nor[w] = dx; nor[w + 1] = dy; nor[w + 2] = dz; w += 3
            }
        }
        val idx = IntArray(tub * rad * 6); var k = 0
        for (i in 0 until tub) for (j in 0 until rad) {
            val a = i * per + j; val b = (i + 1) * per + j; val c = (i + 1) * per + j + 1; val d = i * per + j + 1
            idx[k++] = a; idx[k++] = b; idx[k++] = d; idx[k++] = b; idx[k++] = c; idx[k++] = d
        }
        return V3TubeMesh(pos, nor, idx)
    }

    private fun emitBlade(out: V3Batch, b: V3BladePlace, col: FloatArray) {
        val m = eulerXyz(b.pitchX, b.yawY, 0f)
        val t = floatArrayOf(0.32f + b.pos.x, 0.28f + b.pos.y, b.pos.z)
        val segs = 8; val left = Array(segs + 1) { FloatArray(3) }; val right = Array(segs + 1) { FloatArray(3) }
        for (k in 0..segs) {
            val s = k.toFloat() / segs
            val y = 2f * (1f - s) * s * 0.35f + s * s * 0.85f
            val x = 0.07f * s * (1f - s); val z = (y / 0.85f).pow(1.8f) * 0.38f
            left[k] = place(m, b.scale, t, -x, y, z); right[k] = place(m, b.scale, t, x, y, z)
        }
        for (k in 0 until segs) {
            out.triangle(left[k], right[k], left[k + 1], col); out.triangle(right[k], right[k + 1], left[k + 1], col)
        }
    }

    private fun ribbonEdges(length: Float, archDrop: Float, widthScale: Float, segs: Int): Array<Array<FloatArray>> {
        val l = Array(segs + 1) { FloatArray(3) }; val r = Array(segs + 1) { FloatArray(3) }
        for (k in 0..segs) {
            val t = k.toFloat() / segs
            val y = sin(t * PI.toFloat() * 0.68f) * (length * 0.24f) - t.pow(2.15f) * archDrop
            val w = 0.42f * widthScale * sin(PI.toFloat() * (0.08f + 0.9f * t))
            l[k] = floatArrayOf(-w, y, t * length); r[k] = floatArrayOf(w, y, t * length)
        }
        return arrayOf(l, r)
    }

    private fun rotX(a: Float) = floatArrayOf(1f, 0f, 0f, 0f, cos(a), -sin(a), 0f, sin(a), cos(a))
    private fun rotY(a: Float) = floatArrayOf(cos(a), 0f, sin(a), 0f, 1f, 0f, -sin(a), 0f, cos(a))
    private fun rotZ(a: Float) = floatArrayOf(cos(a), -sin(a), 0f, sin(a), cos(a), 0f, 0f, 0f, 1f)
    private fun mul3(a: FloatArray, b: FloatArray) = FloatArray(9).also { r ->
        for (row in 0 until 3) for (col in 0 until 3)
            r[row * 3 + col] = a[row * 3] * b[col] + a[row * 3 + 1] * b[3 + col] + a[row * 3 + 2] * b[6 + col]
    }
    private fun eulerXyz(x: Float, y: Float, z: Float) = mul3(mul3(rotX(x), rotY(y)), rotZ(z))
    private fun eulerYxz(x: Float, y: Float, z: Float) = mul3(mul3(rotY(y), rotX(x)), rotZ(z))
    private fun apply3(m: FloatArray, x: Float, y: Float, z: Float) =
        floatArrayOf(m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z)
    private fun unit3(v: FloatArray): FloatArray {
        val l = max(sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), 1e-9f)
        return floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
    }
    private fun place(m: FloatArray, s: Float, t: FloatArray, x: Float, y: Float, z: Float): FloatArray {
        val p = apply3(m, x, y, z)
        return floatArrayOf(s * p[0] + t[0], s * p[1] + t[1], s * p[2] + t[2])
    }
    private fun tinted(base: FloatArray, t: V3Vec3f) = floatArrayOf(base[0] * t.x, base[1] * t.y, base[2] * t.z)
}


// ---- Ktv3Upgrades ----


class V3River(
    val hw: Float,
    val xs: FloatArray,
    val ys: FloatArray,
    val zs: FloatArray
)

class V3Road(
    val hw: Float,
    val xs: FloatArray,
    val ys: FloatArray,
    val zs: FloatArray,
    val isLifted: Boolean
)

class V3PathSeg(val isLane: Boolean, val width: Float, val xs: FloatArray, val zs: FloatArray)

class V3EmbankRecord(val pts: FloatArray, val n: Int)

internal data class V3SanitizedScene(
    val carvedTerrainBytes: ByteArray,
    val carvedTerrainData: TerrainData,
    val rivers: List<V3River>,
    val roads: List<V3Road>,
    val embanks: List<V3EmbankRecord>,
    val pathList: List<V3PathSeg>,
    val adjustedHouses: List<V3HouseInst>,
    val transformedWps: List<List<String>>,
    val landmarkShifts: Map<String, FloatArray>,
    val monumentBoxes: List<FloatArray>
)

internal object Ktv3Upgrades {
    private const val VILLAGE_HOUSE_SCALE = 2.0f

    fun distPtSegSq(px: Float, pz: Float, ax: Float, az: Float, bx: Float, bz: Float): Pair<Float, Float> {
        val dx = bx - ax
        val dz = bz - az
        val l2 = dx * dx + dz * dz
        val t = if (l2 < 1e-8f) 0f else (((px - ax) * dx + (pz - az) * dz) / l2).coerceIn(0f, 1f)
        val qx = ax + t * dx
        val qz = az + t * dz
        val ex = px - qx
        val ez = pz - qz
        return (ex * ex + ez * ez) to t
    }

    private data class RiverHit(val dist: Float, val wy: Float, val hw: Float, val behindStart: Boolean)

    private fun closestRiverDetail(px: Float, pz: Float, rivers: List<V3River>): RiverHit {
        var bestD2 = 1e18f
        var bestY = 0f
        var bestHw = 5f
        var bestBehind = false
        for (r in rivers) {
            val n = r.xs.size
            for (k in 0 until n - 1) {
                val (d2, t) = distPtSegSq(px, pz, r.xs[k], r.zs[k], r.xs[k + 1], r.zs[k + 1])
                if (d2 < bestD2) {
                    bestD2 = d2
                    bestY = r.ys[k] * (1f - t) + r.ys[k + 1] * t
                    bestHw = r.hw
                    bestBehind = (k == 0 && t <= 0f) &&
                        ((px - r.xs[0]) * (r.xs[1] - r.xs[0]) + (pz - r.zs[0]) * (r.zs[1] - r.zs[0]) < 0f)
                }
            }
        }
        return RiverHit(sqrt(bestD2), bestY, bestHw, bestBehind)
    }

    internal fun closestRiver(px: Float, pz: Float, rivers: List<V3River>): Triple<Float, Float, Float> {
        val hit = closestRiverDetail(px, pz, rivers)
        return Triple(hit.dist, hit.wy, hit.hw)
    }

    private fun sanitizeRivers(rivers: List<V3River>, rawHeightAt: (Float, Float) -> Float) {
        fun sampleOtherSafe(x: Float, z: Float, selfIdx: Int): Float? {
            for (rj in rivers.indices) {
                if (rj == selfIdx) continue
                val o = rivers[rj]
                val on = o.xs.size
                val lim2 = (o.hw * 2.2f) * (o.hw * 2.2f)
                for (k in 0 until on - 1) {
                    val (d2, _) = distPtSegSq(x, z, o.xs[k], o.zs[k], o.xs[k + 1], o.zs[k + 1])
                    if (d2 < lim2) return null
                }
            }
            return rawHeightAt(x, z)
        }

        for (ri in rivers.indices) {
            val r = rivers[ri]
            val n = r.xs.size
            if (n < 2) continue
            val orig = r.ys.copyOf()

            // Detect confluence (e.g. W[1] flowing into W[0] at y ~ 2.8m) vs ocean mouth
            var confIdx = -1
            var confY = 0f
            val ex = r.xs[n - 1]; val ez = r.zs[n - 1]
            for (rj in rivers.indices) {
                if (rj == ri) continue
                val o = rivers[rj]
                val lim2 = (o.hw * 2.5f) * (o.hw * 2.5f)
                for (k in 0 until o.xs.size - 1) {
                    val (d2, u) = distPtSegSq(ex, ez, o.xs[k], o.zs[k], o.xs[k + 1], o.zs[k + 1])
                    if (d2 < lim2) {
                        confIdx = rj
                        confY = o.ys[k] * (1f - u) + o.ys[k + 1] * u
                        break
                    }
                }
                if (confIdx >= 0) break
            }
            val isSeaMouth = (confIdx < 0) || orig[n - 1] <= 0.12f

            val bankFloor = FloatArray(n)
            val minRawBank = FloatArray(n)
            var tx0 = 1f; var tz0 = 0f
            for (j in 0 until n) {
                val j0 = if (j > 0) j - 1 else 0
                val j1 = if (j < n - 1) j + 1 else n - 1
                var tx = r.xs[j1] - r.xs[j0]; var tz = r.zs[j1] - r.zs[j0]
                val sl = max(sqrt(tx * tx + tz * tz), 1e-4f)
                tx /= sl; tz /= sl
                if (j == 0) { tx0 = tx; tz0 = tz }
                val nx = -tz; val nz = tx

                val sL1 = rawHeightAt(r.xs[j] + nx * r.hw * 1.48f, r.zs[j] + nz * r.hw * 1.48f)
                val sR1 = rawHeightAt(r.xs[j] - nx * r.hw * 1.48f, r.zs[j] - nz * r.hw * 1.48f)
                minRawBank[j] = min(sL1, sR1)

                val samples = ArrayList<Float>(4)
                sampleOtherSafe(r.xs[j] + nx * r.hw * 1.48f, r.zs[j] + nz * r.hw * 1.48f, ri)?.let { samples.add(it) }
                sampleOtherSafe(r.xs[j] - nx * r.hw * 1.48f, r.zs[j] - nz * r.hw * 1.48f, ri)?.let { samples.add(it) }
                sampleOtherSafe(r.xs[j] + nx * r.hw * 2.15f, r.zs[j] + nz * r.hw * 2.15f, ri)?.let { samples.add(it) }
                sampleOtherSafe(r.xs[j] - nx * r.hw * 2.15f, r.zs[j] - nz * r.hw * 2.15f, ri)?.let { samples.add(it) }
                bankFloor[j] = if (samples.isEmpty()) minRawBank[j] else samples.minOrNull()!!
            }

            // Keep river start tucked comfortably below the surrounding start banks & back headwall
            val backH = rawHeightAt(r.xs[0] - tx0 * r.hw * 1.4f, r.zs[0] - tz0 * r.hw * 1.4f)
            val startCap = min(bankFloor[0], backH) - 0.30f
            r.ys[0] = min(orig[0], max(0.30f, startCap))

            if (isSeaMouth) {
                var shoreJ = n - 1
                while (shoreJ > 1) {
                    val fFwd = rawHeightAt(r.xs[shoreJ] + tx0 * 0f, r.zs[shoreJ]) // check center too
                    if (orig[shoreJ - 1] > 0.25f && minRawBank[shoreJ - 1] > 0.45f && fFwd > -3.5f) {
                        // Also check if next step is ocean; keep tapering into coast
                        if (shoreJ <= n - 5) break
                    }
                    if (orig[shoreJ - 1] > 0.85f && minRawBank[shoreJ - 1] > 0.65f) break
                    shoreJ--
                }
                val coastEnd = shoreJ.coerceIn(1, n - 1)
                val rampStart = max(0, coastEnd - 12)

                for (j in 1 until coastEnd) {
                    val safeCap = max(0.22f, bankFloor[j] - 0.20f)
                    r.ys[j] = min(orig[j], safeCap)
                    if (r.ys[j] > r.ys[j - 1]) r.ys[j] = r.ys[j - 1]
                }
                val rampTop = r.ys[rampStart]
                for (j in rampStart..coastEnd) {
                    val u = ((j - rampStart).toFloat() / max(1, coastEnd - rampStart)).coerceIn(0f, 1f)
                    val sm = u * u * (3f - 2f * u)
                    r.ys[j] = min(r.ys[j - 1], rampTop * (1f - sm))
                }
                for (j in coastEnd + 1 until n) r.ys[j] = 0f
            } else {
                val blendStart = max(1, n - 10)
                for (j in 1 until n) {
                    val safeCap = max(confY, bankFloor[j] - 0.20f)
                    r.ys[j] = min(orig[j], safeCap)
                    if (r.ys[j] > r.ys[j - 1]) r.ys[j] = r.ys[j - 1]
                }
                val bTop = r.ys[blendStart]
                for (j in blendStart until n) {
                    val u = ((j - blendStart).toFloat() / max(1, n - 1 - blendStart)).coerceIn(0f, 1f)
                    val sm = u * u * (3f - 2f * u)
                    val blended = bTop * (1f - sm) + confY * sm
                    r.ys[j] = min(r.ys[j - 1], blended)
                }
                r.ys[n - 1] = confY
            }

            // Gentle smoothing pass keeping flow strictly non-increasing downstream
            for (pass in 0 until 2) {
                for (j in 1 until n - 1) {
                    val avg = 0.25f * r.ys[j - 1] + 0.5f * r.ys[j] + 0.25f * r.ys[j + 1]
                    r.ys[j] = avg.coerceIn(r.ys[j + 1], r.ys[j - 1])
                }
            }
        }
    }

    internal fun closestRoadInfo(px: Float, pz: Float, roads: List<V3Road>, skip: V3Road? = null): Triple<Float, Float, Float> {
        var bestD2 = 1e18f
        var bestY = 0f
        var bestHw = 4f
        for (r in roads) {
            if (r === skip) continue
            val n = r.xs.size
            for (k in 0 until n - 1) {
                val (d2, t) = distPtSegSq(px, pz, r.xs[k], r.zs[k], r.xs[k + 1], r.zs[k + 1])
                if (d2 < bestD2) {
                    bestD2 = d2
                    bestY = r.ys[k] * (1f - t) + r.ys[k + 1] * t
                    bestHw = r.hw
                }
            }
        }
        return Triple(sqrt(bestD2), bestY, bestHw)
    }

    private fun closestRoadPush(px: Float, pz: Float, roads: List<V3Road>): FloatArray {
        var bestD2 = 1e18f
        var bestQx = px; var bestQz = pz; var bestHw = 4f
        for (r in roads) {
            val n = r.xs.size
            for (k in 0 until n - 1) {
                val ax = r.xs[k]; val az = r.zs[k]
                val bx = r.xs[k + 1]; val bz = r.zs[k + 1]
                val dx = bx - ax; val dz = bz - az
                val l2 = dx * dx + dz * dz
                val t = if (l2 < 1e-8f) 0f else (((px - ax) * dx + (pz - az) * dz) / l2).coerceIn(0f, 1f)
                val qx = ax + t * dx; val qz = az + t * dz
                val d2 = (px - qx) * (px - qx) + (pz - qz) * (pz - qz)
                if (d2 < bestD2) {
                    bestD2 = d2; bestQx = qx; bestQz = qz; bestHw = r.hw
                }
            }
        }
        return floatArrayOf(sqrt(bestD2), bestQx, bestQz, bestHw)
    }

    private fun wpBounds(t: List<String>): FloatArray? {
        fun v(i: Int): Float = t[3 + i].toFloat()
        return when (t[1]) {
            "X" -> {
                val cx = v(0); val cy = v(1); val cz = v(2)
                val hx = v(3); val hy = v(4); val hz = v(5)
                floatArrayOf(cx - hx, cx + hx, cy - hy, cy + hy, cz - hz, cz + hz, cx, cz)
            }
            "Q" -> {
                val x0 = min(min(v(0), v(3)), min(v(6), v(9)))
                val x1 = max(max(v(0), v(3)), max(v(6), v(9)))
                val y0 = min(min(v(1), v(4)), min(v(7), v(10)))
                val y1 = max(max(v(1), v(4)), max(v(7), v(10)))
                val z0 = min(min(v(2), v(5)), min(v(8), v(11)))
                val z1 = max(max(v(2), v(5)), max(v(8), v(11)))
                floatArrayOf(x0, x1, y0, y1, z0, z1, 0.5f * (x0 + x1), 0.5f * (z0 + z1))
            }
            "T" -> {
                val x0 = min(v(0), min(v(3), v(6))); val x1 = max(v(0), max(v(3), v(6)))
                val y0 = min(v(1), min(v(4), v(7))); val y1 = max(v(1), max(v(4), v(7)))
                val z0 = min(v(2), min(v(5), v(8))); val z1 = max(v(2), max(v(5), v(8)))
                floatArrayOf(x0, x1, y0, y1, z0, z1, 0.5f * (x0 + x1), 0.5f * (z0 + z1))
            }
            "B" -> {
                val x0 = min(v(0), v(3)); val x1 = max(v(0), v(3))
                val y0 = min(v(1), v(4)); val y1 = max(v(1), v(4))
                val z0 = min(v(2), v(5)); val z1 = max(v(2), v(5))
                floatArrayOf(x0, x1, y0, y1, z0, z1, 0.5f * (x0 + x1), 0.5f * (z0 + z1))
            }
            else -> null
        }
    }

    private fun shiftWpTokens(t: List<String>, dx: Float, dy: Float, dz: Float): List<String> {
        val m = t.toMutableList()
        fun addAt(idx: Int, d: Float) {
            m[idx] = String.format(java.util.Locale.US, "%.4f", m[idx].toFloat() + d)
        }
        when (m[1]) {
            "X" -> { addAt(3, dx); addAt(4, dy); addAt(5, dz) }
            "Q" -> for (v in 0 until 4) { addAt(3 + v * 3, dx); addAt(4 + v * 3, dy); addAt(5 + v * 3, dz) }
            "T" -> for (v in 0 until 3) { addAt(3 + v * 3, dx); addAt(4 + v * 3, dy); addAt(5 + v * 3, dz) }
            "B" -> for (v in 0 until 2) { addAt(3 + v * 3, dx); addAt(4 + v * 3, dy); addAt(5 + v * 3, dz) }
        }
        return m
    }

    fun prepare(
        rawTerrainBytes: ByteArray,
        rawLines: List<String>,
        onProgress: ((Float) -> Unit)? = null,
        rawHeightAt: (Float, Float) -> Float
    ): V3SanitizedScene {
        val rivers = ArrayList<V3River>()
        val roads = ArrayList<V3Road>()
        val embanks = ArrayList<V3EmbankRecord>()
        val pathList = ArrayList<V3PathSeg>()
        val houseHalfExt = FloatArray(8) { 4.2f }
        val rawHouses = ArrayList<V3HouseInst>()
        val rawWps = ArrayList<List<String>>()

        for (line in rawLines) {
            if (line.isEmpty()) continue
            val t = line.split(' ')
            when (t[0]) {
                "W" -> {
                    val hw = t[1].toFloat(); val n = t[2].toInt()
                    val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
                    for (j in 0 until n) {
                        xs[j] = t[3 + 3 * j].toFloat()
                        zs[j] = t[4 + 3 * j].toFloat()
                        ys[j] = t[5 + 3 * j].toFloat()
                    }
                    rivers.add(V3River(hw, xs, ys, zs))
                }
                "S" -> {
                    val hw = t[1].toFloat() * 0.5f; val n = t[2].toInt()
                    val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
                    for (j in 0 until n) {
                        xs[j] = t[3 + 2 * j].toFloat()
                        zs[j] = t[4 + 2 * j].toFloat()
                        ys[j] = rawHeightAt(xs[j], zs[j])
                    }
                    roads.add(V3Road(hw, xs, ys, zs, isLifted = false))
                }
                "L" -> {
                    val hw = t[1].toFloat() * 0.5f; val n = t[2].toInt()
                    val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
                    for (j in 0 until n) {
                        xs[j] = t[3 + 3 * j].toFloat()
                        ys[j] = t[4 + 3 * j].toFloat()
                        zs[j] = t[5 + 3 * j].toFloat()
                    }
                    roads.add(V3Road(hw, xs, ys, zs, isLifted = true))
                }
                "A" -> {
                    val isLane = t[1] == "0"
                    val w = t[2].toFloat()
                    val n = t[3].toInt()
                    val xs = FloatArray(n); val zs = FloatArray(n)
                    for (j in 0 until n) {
                        xs[j] = t[4 + 2 * j].toFloat()
                        zs[j] = t[5 + 2 * j].toFloat()
                    }
                    pathList.add(V3PathSeg(isLane, w, xs, zs))
                }
                "K" -> {
                    val n = t[1].toInt()
                    val pts = FloatArray(n * 6)
                    for (j in 0 until n * 6) pts[j] = t[2 + j].toFloat()
                    embanks.add(V3EmbankRecord(pts, n))
                }
                "TP" -> {
                    val hk = t[1].toInt()
                    if (hk in 0 until 8 && t[2] == "X") {
                        val rad = hypot(abs(t[4].toFloat()) + t[7].toFloat(), abs(t[6].toFloat()) + t[9].toFloat())
                        if (rad > houseHalfExt[hk]) houseHalfExt[hk] = rad
                    }
                }
                "I" -> {
                    rawHouses.add(V3HouseInst(t[1].toInt(), t[2].toFloat(), t[3].toFloat(), t[4].toFloat(), t[5].toFloat(), VILLAGE_HOUSE_SCALE))
                }
                "WP" -> rawWps.add(t)
            }
        }

        onProgress?.invoke(0.08f)

        // Sanitize river elevations before lifting bridges & carving channels so water never floats above banks or ends
        sanitizeRivers(rivers, rawHeightAt)
        onProgress?.invoke(0.14f)

        // Lift roads cleanly above river & waterfall water levels (fixes L[6] over W[1] & W[0] and S[7]/S[9])
        for (r in roads) {
            val n = r.xs.size
            if (n < 2) continue
            val origY = r.ys.copyOf()
            val arc = FloatArray(n)
            for (j in 1 until n) arc[j] = arc[j - 1] + hypot(r.xs[j] - r.xs[j - 1], r.zs[j] - r.zs[j - 1])
            val pinned = BooleanArray(n)
            val liftTarget = FloatArray(n) { origY[it] }

            for (j in 0 until n) {
                val (d, wy, rHw) = closestRiver(r.xs[j], r.zs[j], rivers)
                if (d < rHw + r.hw + 3.8f) {
                    val minClear = wy + (if (r.isLifted) 2.15f else 1.85f)
                    if (minClear > origY[j]) {
                        pinned[j] = true
                        liftTarget[j] = minClear
                    }
                }
            }
            for (j in 0 until n) {
                if (!pinned[j]) continue
                val delta = liftTarget[j] - origY[j]
                r.ys[j] = max(r.ys[j], liftTarget[j])
                for (m in 0 until n) {
                    val dist = abs(arc[m] - arc[j])
                    if (dist < 36f) {
                        val w = 0.5f * (1f + cos(PI.toFloat() * dist / 36f))
                        r.ys[m] = max(r.ys[m], origY[m] + delta * w)
                    }
                }
            }
            for (pass in 0 until 12) {
                for (j in 1 until n - 1) {
                    if (!pinned[j] && (r.ys[j - 1] > origY[j - 1] + 0.1f || r.ys[j + 1] > origY[j + 1] + 0.1f)) {
                        val mid = 0.5f * (r.ys[j - 1] + r.ys[j + 1])
                        if (mid > r.ys[j]) r.ys[j] = mid
                    }
                }
            }
        }

        // Carve riverbeds deeply below water level AND gently build up low earthen banks/headwalls so rivers never float in mid-air
        val carvedBytes = rawTerrainBytes.copyOf()
        val bb = ByteBuffer.wrap(carvedBytes).order(ByteOrder.LITTLE_ENDIAN)
        val grid = TerrainData.GRID
        val cell = TerrainData.CELL
        val x0 = TerrainData.X0
        for (k in 0 until grid) {
            val z = x0 + k * cell
            for (i in 0 until grid) {
                val idx = k * grid + i
                val rawShort = bb.getShort(idx * 2).toInt()
                if (rawShort == TerrainData.SEA_NONE) continue
                val origH = rawShort * 0.1f
                val x = x0 + i * cell
                val hit = closestRiverDetail(x, z, rivers)
                val d = hit.dist
                val wy = hit.wy
                val rHw = hit.hw
                val outerBankR = max(rHw * 2.15f, rHw + 7.2f)
                if (d >= outerBankR) continue

                val (rdDist, rdY, rdHw) = closestRoadInfo(x, z, roads)
                if (rdDist < rdHw + 1.8f && rdY < wy + 0.65f) continue

                var finalH = origH
                if (hit.behindStart) {
                    // Never carve a pit behind river start (j=0); form an enclosing spring headwall instead
                    if (wy > 0.12f && origH > -0.4f && d > rHw * 0.45f) {
                        val t = ((d - rHw * 0.45f) / max(1f, outerBankR - rHw * 0.45f)).coerceIn(0f, 1f)
                        val w = sin(t * PI.toFloat())
                        val headTarget = wy + 0.44f
                        if (origH < headTarget) finalH = max(origH, origH + (headTarget - origH) * w)
                    }
                } else {
                    val carveOuter = max(rHw * 1.32f, rHw + 3.6f)
                    if (d < carveOuter) {
                        val innerR = rHw * 0.88f
                        val bankT = if (d <= innerR) 0f else ((d - innerR) / max(0.5f, carveOuter - innerR)).coerceIn(0f, 1f)
                        val smoothBank = bankT * bankT * (3f - 2f * bankT)
                        val centerBed = min(origH, wy - 3.8f)
                        val carvedH = centerBed * (1f - smoothBank) + origH * smoothBank
                        finalH = min(origH, carvedH)
                    } else if (wy > 0.14f && origH > -0.55f) {
                        // Gentle riverbank levee collar where natural ground dips below river level
                        val bankStart = max(rHw * 1.12f, carveOuter - 0.5f)
                        val t = ((d - bankStart) / max(1f, outerBankR - bankStart)).coerceIn(0f, 1f)
                        val w = sin(t * PI.toFloat())
                        val leveeTarget = wy + 0.38f
                        if (origH < leveeTarget) finalH = max(origH, origH + (leveeTarget - origH) * w)
                    }
                }
                bb.putShort(idx * 2, (finalH * 10f).roundToInt().coerceIn(-50, 30000).toShort())
            }
        }

        onProgress?.invoke(0.28f)

        // Cluster temples/palaces/monuments from WP, shift any overlapping a road/river onto clear dry ground, and flatten beneath every monument
        val transformedWps = ArrayList<List<String>>(rawWps.size)
        for (w in rawWps) transformedWps.add(w)
        val archIndices = ArrayList<Int>(rawWps.size)
        val archBounds = ArrayList<FloatArray>(rawWps.size)
        val archIsTaj = ArrayList<Boolean>(rawWps.size)
        for (wi in rawWps.indices) {
            val t = rawWps[wi]
            val mat = t[2].toInt()
            val b = wpBounds(t) ?: continue
            val inTajBox = b[6] in -140f..-21f && b[7] in -211f..-156f
            // Strip Taj Mahal green lawn strips (mat=23) and artificial cone trees (mat=21)
            if (inTajBox && (mat == 21 || mat == 23)) {
                transformedWps[wi] = emptyList()
                continue
            }
            if (mat == 7 || mat == 11 || mat == 15 || mat == 16 || mat == 17 || mat == 26 || mat == 31) continue
            if (mat == 13 || mat == 33 || mat == 34) {
                val (rdD, _, rdHw) = closestRoadInfo(b[6], b[7], roads)
                if (rdD <= rdHw + 4.5f) continue
            }
            archIndices.add(wi)
            archBounds.add(b)
            archIsTaj.add(inTajBox)
        }

        val visited = BooleanArray(archIndices.size)
        val landmarkShifts = HashMap<String, FloatArray>()
        val monumentBoxes = ArrayList<FloatArray>()
        val clusterR2 = 14f * 14f
        val cellW = 16f
        val spatialCells = HashMap<Long, ArrayList<Int>>(archIndices.size / 4 + 16)
        val tajList = ArrayList<Int>(512)
        fun cellKey(gx: Int, gz: Int): Long = (gx.toLong() shl 32) xor (gz.toLong() and 0xFFFFFFFFL)
        for (i in archIndices.indices) {
            val b = archBounds[i]
            val gx = floor(b[6] / cellW).toInt()
            val gz = floor(b[7] / cellW).toInt()
            spatialCells.getOrPut(cellKey(gx, gz)) { ArrayList(4) }.add(i)
            if (archIsTaj[i]) tajList.add(i)
        }

        for (si in archIndices.indices) {
            if (visited[si]) continue
            visited[si] = true
            val q = java.util.ArrayDeque<Int>()
            q.add(si)
            val members = ArrayList<Int>()
            var clusterHasTaj = archIsTaj[si]
            var tajMerged = false
            while (q.isNotEmpty()) {
                val c = q.removeFirst()
                members.add(c)
                val cb = archBounds[c]
                val cTaj = archIsTaj[c]
                if (cTaj) {
                    clusterHasTaj = true
                    if (!tajMerged) {
                        tajMerged = true
                        for (ti in tajList) {
                            if (!visited[ti]) {
                                visited[ti] = true
                                q.addLast(ti)
                            }
                        }
                    }
                }
                val gx0 = floor(cb[6] / cellW).toInt()
                val gz0 = floor(cb[7] / cellW).toInt()
                for (dxCell in -1..1) for (dzCell in -1..1) {
                    val bucket = spatialCells[cellKey(gx0 + dxCell, gz0 + dzCell)] ?: continue
                    for (bi in bucket.indices) {
                        val ni = bucket[bi]
                        if (visited[ni]) continue
                        val nb = archBounds[ni]
                        val dx = nb[6] - cb[6]; val dz = nb[7] - cb[7]
                        if (dx * dx + dz * dz <= clusterR2) {
                            visited[ni] = true
                            q.addLast(ni)
                        }
                    }
                }
            }
            if (members.size < 250) continue

            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
            for (m in members) {
                val b = archBounds[m]
                if (b[0] < minX) minX = b[0]; if (b[1] > maxX) maxX = b[1]
                if (b[2] < minY) minY = b[2]; if (b[3] > maxY) maxY = b[3]
                if (b[4] < minZ) minZ = b[4]; if (b[5] > maxZ) maxZ = b[5]
            }

            fun footprintClear(ox: Float, oz: Float, requireLand: Boolean): Boolean {
                val xGrid = if (clusterHasTaj) 5 else 2
                for (ix in 0..xGrid) for (iz in 0..2) {
                    val fx = (minX + ox - 2.2f) + (ix / xGrid.toFloat()) * (maxX - minX + 4.4f)
                    val fz = (minZ + oz - 2.2f) + (iz / 2f) * (maxZ - minZ + 4.4f)
                    val (rdD, _, rdHw) = closestRoadInfo(fx, fz, roads)
                    if (rdD < rdHw + 2.8f) return false
                    val (rvD, _, rvHw) = closestRiver(fx, fz, rivers)
                    if (rvD < rvHw + (if (clusterHasTaj) 5.0f else 2.4f)) return false
                    if (requireLand && rawHeightAt(fx, fz) <= (if (clusterHasTaj) 1.0f else 0.35f)) return false
                }
                if (clusterHasTaj && requireLand) {
                    val padMinX = minX + ox - 7.5f; val padMaxX = maxX + ox + 7.5f
                    val padMinZ = minZ + oz - 7.5f; val padMaxZ = maxZ + oz + 7.5f
                    for (rh in rawHouses) {
                        if (rh.x in padMinX..padMaxX && rh.z in padMinZ..padMaxZ) return false
                    }
                }
                return true
            }

            var shiftX = 0f; var shiftZ = 0f
            if (!footprintClear(0f, 0f, requireLand = false)) {
                var found = false
                val maxSteps = if (clusterHasTaj) 16 else 11
                for (stepR in 1..maxSteps) {
                    val rad = stepR * 5.5f
                    for (angI in 0 until 24) {
                        val a = angI * (2f * PI.toFloat() / 24f)
                        val ox = cos(a) * rad; val oz = sin(a) * rad
                        if (footprintClear(ox, oz, requireLand = true)) {
                            shiftX = ox; shiftZ = oz; found = true; break
                        }
                    }
                    if (found) break
                }
            }

            // Compute median ground elevation across final footprint and level terrain pad beneath monument
            val samples = FloatArray(9)
            var sc = 0
            for (ix in 0..2) for (iz in 0..2) {
                val sx = (minX + shiftX) + (ix / 2f) * (maxX - minX)
                val sz = (minZ + shiftZ) + (iz / 2f) * (maxZ - minZ)
                samples[sc++] = rawHeightAt(sx, sz)
            }
            samples.sort()
            val padY = max(0.55f, samples[4])
            val dy = (padY - 0.04f) - minY

            val pMinX = minX + shiftX - 3.2f; val pMaxX = maxX + shiftX + 3.2f
            val pMinZ = minZ + shiftZ - 3.2f; val pMaxZ = maxZ + shiftZ + 3.2f
            val skirt = if (clusterHasTaj) 10.0f else 6.0f
            val gi0 = floor((pMinX - skirt - x0) / cell).toInt().coerceIn(0, grid - 1)
            val gi1 = ceil((pMaxX + skirt - x0) / cell).toInt().coerceIn(0, grid - 1)
            val gk0 = floor((pMinZ - skirt - x0) / cell).toInt().coerceIn(0, grid - 1)
            val gk1 = ceil((pMaxZ + skirt - x0) / cell).toInt().coerceIn(0, grid - 1)

            for (gk in gk0..gk1) {
                val gz = x0 + gk * cell
                val dzEdge = max(0f, max(pMinZ - gz, gz - pMaxZ))
                for (gi in gi0..gi1) {
                    val gx = x0 + gi * cell
                    val dxEdge = max(0f, max(pMinX - gx, gx - pMaxX))
                    val edgeD = hypot(dxEdge, dzEdge)
                    if (edgeD >= skirt) continue
                    val idx = gk * grid + gi
                    val rawShort = bb.getShort(idx * 2).toInt()
                    if (rawShort == TerrainData.SEA_NONE) continue
                    val origH = rawShort * 0.1f
                    if (origH <= -1.2f) continue
                    val (rivD, _, rivHw) = closestRiver(gx, gz, rivers)
                    if (rivD < rivHw + 2.4f) continue
                    val (rdD, _, rdHw) = closestRoadInfo(gx, gz, roads)
                    if (rdD < rdHw + 1.8f) continue
                    val w = (edgeD / skirt).coerceIn(0f, 1f)
                    val sm = w * w * (3f - 2f * w)
                    val leveled = padY * (1f - sm) + origH * sm
                    bb.putShort(idx * 2, (leveled * 10f).roundToInt().coerceAtLeast(2).toShort())
                }
            }

            for (m in members) {
                val wi = archIndices[m]
                transformedWps[wi] = shiftWpTokens(rawWps[wi], shiftX, dy, shiftZ)
            }
            monumentBoxes.add(floatArrayOf(pMinX - 1f, pMaxX + 1f, pMinZ - 1f, pMaxZ + 1f))
            if (abs(shiftX) > 0.01f || abs(shiftZ) > 0.01f) {
                for (lm in IndiaGeography.LANDMARKS) {
                    val xz = IndiaGeography.lonLatToXZ(lm.lon, lm.lat)
                    val lx = xz[0] + lm.dx; val lz = xz[1] + lm.dz
                    if (lx in (minX - 18f)..(maxX + 18f) && lz in (minZ - 18f)..(maxZ + 18f)) {
                        landmarkShifts[lm.id] = floatArrayOf(shiftX, shiftZ)
                    }
                }
            }
        }

        // Nudge any 2x village house overlapping a highway outward onto clear ground & flatten terrain beneath each house
        val adjustedHouses = ArrayList<V3HouseInst>(rawHouses.size)
        for (h in rawHouses) {
            var hx = h.x
            var hz = h.z
            val footR = (houseHalfExt[h.kind.coerceIn(0, 7)] * h.scale).coerceIn(5.0f, 15.0f)
            val rp = closestRoadPush(hx, hz, roads)
            val minClearRoad = rp[3] + footR + 1.8f
            if (rp[0] < minClearRoad) {
                var dx = hx - rp[1]
                var dz = hz - rp[2]
                var len = hypot(dx, dz)
                if (len < 0.05f) { dx = cos(h.yaw); dz = sin(h.yaw); len = 1f }
                val nx1 = rp[1] + (dx / len) * minClearRoad
                val nz1 = rp[2] + (dz / len) * minClearRoad
                val nx2 = rp[1] - (dx / len) * minClearRoad
                val nz2 = rp[2] - (dz / len) * minClearRoad
                val (rv1, _, rh1) = closestRiver(nx1, nz1, rivers)
                val (rv2, _, rh2) = closestRiver(nx2, nz2, rivers)
                val h1 = rawHeightAt(nx1, nz1)
                val h2 = rawHeightAt(nx2, nz2)
                val pick2 = (rv1 < rh1 + footR && rv2 >= rh2 + footR) || (h1 <= 0.35f && h2 > 0.35f)
                hx = if (pick2) nx2 else nx1
                hz = if (pick2) nz2 else nz1
            }

            val s = footR * 0.65f
            val avgY = (
                rawHeightAt(hx, hz) * 2f +
                rawHeightAt(hx + s, hz) + rawHeightAt(hx - s, hz) +
                rawHeightAt(hx, hz + s) + rawHeightAt(hx, hz - s)
            ) / 6f
            val padY = max(0.35f, avgY)

            val padR = footR + 1.4f
            val blendR = padR + 4.2f
            val iMin = floor((hx - blendR - x0) / cell).toInt().coerceIn(0, grid - 1)
            val iMax = ceil((hx + blendR - x0) / cell).toInt().coerceIn(0, grid - 1)
            val kMin = floor((hz - blendR - x0) / cell).toInt().coerceIn(0, grid - 1)
            val kMax = ceil((hz + blendR - x0) / cell).toInt().coerceIn(0, grid - 1)

            for (gk in kMin..kMax) {
                val gz = x0 + gk * cell
                for (gi in iMin..iMax) {
                    val idx = gk * grid + gi
                    val rawShort = bb.getShort(idx * 2).toInt()
                    if (rawShort == TerrainData.SEA_NONE) continue
                    val gx = x0 + gi * cell
                    val dist = hypot(gx - hx, gz - hz)
                    if (dist >= blendR) continue
                    val (rivD, _, rivHw) = closestRiver(gx, gz, rivers)
                    if (rivD < rivHw + 2.2f) continue
                    val (rdD, _, rdHw) = closestRoadInfo(gx, gz, roads)
                    if (rdD < rdHw + 1.6f) continue
                    val origH = rawShort * 0.1f
                    if (origH <= 0.2f) continue
                    val w = if (dist <= padR) 0f else ((dist - padR) / (blendR - padR)).coerceIn(0f, 1f)
                    val sm = w * w * (3f - 2f * w)
                    val leveled = padY * (1f - sm) + origH * sm
                    bb.putShort(idx * 2, (leveled * 10f).roundToInt().coerceAtLeast(1).toShort())
                }
            }

            adjustedHouses.add(V3HouseInst(h.kind, hx, padY - 0.04f, hz, h.yaw, h.scale))
        }

        val carvedData = TerrainData(carvedBytes)
        return V3SanitizedScene(carvedBytes, carvedData, rivers, roads, embanks, pathList, adjustedHouses, transformedWps, landmarkShifts, monumentBoxes)
    }

    /** Subdivided sea mesh encoding coastal water depth in vertex col.r, excluding inland elevated river trenches. */
    fun buildSeaMesh(td: TerrainData, rivers: List<V3River> = emptyList()): V3Batch {
        val sea = V3Batch().apply { mat = 35f }
        val gridN = 128
        val ext = 2600f
        val step = (2f * ext) / gridN
        val depths = FloatArray((gridN + 1) * (gridN + 1))
        val ids = IntArray((gridN + 1) * (gridN + 1))
        for (kz in 0..gridN) {
            val z = -ext + kz * step
            for (ix in 0..gridN) {
                val x = -ext + ix * step
                var rawD = td.waterDepth(x, z)
                if (rawD > 0f && rivers.isNotEmpty()) {
                    val (rvD, rvY, rvHw) = closestRiver(x, z, rivers)
                    if (rvD <= rvHw * 1.95f && rvY > 0.08f) rawD = 0f
                }
                val d = (rawD / 28f).coerceIn(0f, 1f)
                depths[kz * (gridN + 1) + ix] = rawD
                val col = floatArrayOf(d, 0.5f, 1f)
                ids[kz * (gridN + 1) + ix] = sea.vertex(x, 0f, z, 0f, 1f, 0f, col)
            }
        }
        val stride = gridN + 1
        for (kz in 0 until gridN) {
            for (ix in 0 until gridN) {
                val i00 = kz * stride + ix
                val i10 = i00 + 1
                val i11 = i00 + stride + 1
                val i01 = i00 + stride
                if (depths[i00] <= 0.001f && depths[i10] <= 0.001f && depths[i11] <= 0.001f && depths[i01] <= 0.001f) continue
                sea.tri(ids[i00], ids[i01], ids[i10])
                sea.tri(ids[i10], ids[i01], ids[i11])
            }
        }
        return sea
    }

    /** Continuous UV flowing river ribbon fitted snugly inside carved banks, embedded cleanly at start & sea mouth. */
    fun emitFlowingRiverRibbon(out: V3Batch, r: V3River) {
        val n = r.xs.size
        if (n < 2) return
        val baseHw = r.hw * 1.15f
        val lx = FloatArray(n); val lz = FloatArray(n)
        val rx = FloatArray(n); val rz = FloatArray(n)
        val slope = FloatArray(n)
        var accDist = 0f

        for (j in 0 until n) {
            val j0 = if (j > 0) j - 1 else 0
            val j1 = if (j < n - 1) j + 1 else n - 1
            var tx = r.xs[j1] - r.xs[j0]
            var tz = r.zs[j1] - r.zs[j0]
            val segLen = max(sqrt(tx * tx + tz * tz), 1e-4f)
            tx /= segLen; tz /= segLen
            val startTaper = when (j) { 0 -> 0.62f; 1 -> 0.84f; 2 -> 0.96f; else -> 1f }
            val hw = baseHw * startTaper
            val nx = -tz * hw; val nz = tx * hw
            lx[j] = r.xs[j] + nx; lz[j] = r.zs[j] + nz
            rx[j] = r.xs[j] - nx; rz[j] = r.zs[j] - nz
            val drop = abs(r.ys[j0] - r.ys[j1])
            slope[j] = ((drop / segLen) * 3.2f).coerceIn(0f, 1f)
        }

        var prevL = -1; var prevR = -1
        for (j in 0 until n) {
            if (j > 0) accDist += hypot(r.xs[j] - r.xs[j - 1], r.zs[j] - r.zs[j - 1])
            val vCoord = accDist / max(baseHw * 2f, 8f)
            val rapid = max(
                slope[j],
                max(slope[max(0, j - 1)], slope[min(n - 1, j + 1)]) * 0.7f
            )
            val mouthFade = ((r.ys[j] + 0.015f) / 0.16f).coerceIn(0f, 1f)
            val yVert = when {
                j == 0 -> r.ys[0] - 0.20f
                j == 1 -> r.ys[1] - 0.06f
                r.ys[j] <= 0.005f -> -0.02f
                else -> r.ys[j]
            }
            val c = floatArrayOf(rapid, (r.hw / 12f).coerceIn(0.2f, 1f), mouthFade)
            val il = addRibbonVert(out, lx[j], yVert, lz[j], c, 0f, vCoord)
            val ir = addRibbonVert(out, rx[j], yVert, rz[j], c, 1f, vCoord)
            if (j > 0 && (r.ys[j - 1] > 0.001f || r.ys[j] > 0.001f)) {
                out.tri(prevL, prevR, ir)
                out.tri(prevL, ir, il)
            }
            prevL = il; prevR = ir
        }
    }

    private fun addRibbonVert(out: V3Batch, x: Float, y: Float, z: Float, c: FloatArray, u: Float, v: Float): Int {
        val idx = out.verts.n / 12
        out.verts.add(x); out.verts.add(y); out.verts.add(z)
        out.verts.add(0f); out.verts.add(1f); out.verts.add(0f)
        out.verts.add(c[0]); out.verts.add(c[1]); out.verts.add(c[2])
        out.verts.add(out.mat)
        out.verts.add(u); out.verts.add(v)
        return idx
    }

    /** Filters WP bridge pier primitives (mat=7) that cut through a lower road's driving lanes. */
    fun shouldKeepWp(t: List<String>, roads: List<V3Road>): Boolean {
        if (t[2] != "7") return true
        fun v(i: Int): Float = t[3 + i].toFloat()
        val cx: Float; val cz: Float; val minY: Float; val maxY: Float
        when (t[1]) {
            "X" -> {
                cx = v(0); cz = v(2)
                val cy = v(1); val hy = v(4)
                minY = cy - hy; maxY = cy + hy
            }
            "Q" -> {
                cx = (v(0) + v(3) + v(6) + v(9)) * 0.25f
                cz = (v(2) + v(5) + v(8) + v(11)) * 0.25f
                minY = min(min(v(1), v(4)), min(v(7), v(10)))
                maxY = max(max(v(1), v(4)), max(v(7), v(10)))
            }
            "T" -> {
                cx = (v(0) + v(3) + v(6)) / 3f
                cz = (v(2) + v(5) + v(8)) / 3f
                minY = min(v(1), min(v(4), v(7)))
                maxY = max(v(1), max(v(4), v(7)))
            }
            else -> return true
        }

        for (r in roads) {
            val n = r.xs.size
            for (k in 0 until n - 1) {
                val (d2, u) = distPtSegSq(cx, cz, r.xs[k], r.zs[k], r.xs[k + 1], r.zs[k + 1])
                val limit = r.hw + 2.2f
                if (d2 < limit * limit) {
                    val ry = r.ys[k] * (1f - u) + r.ys[k + 1] * u
                    if (maxY >= ry - 0.15f && minY <= ry + 2.45f) return false
                }
            }
        }
        return true
    }

    /** Emits non-inverted embankment walls that never cross inside rivers or block lower lanes. */
    fun emitFilteredEmbanks(out: V3Batch, embanks: List<V3EmbankRecord>, rivers: List<V3River>, roads: List<V3Road>) {
        out.mat = 28f
        for (e in embanks) {
            val p = e.pts
            for (j in 0 until e.n - 1) {
                val o0 = 6 * j; val o1 = o0 + 6
                val xt0 = p[o0]; val yt0 = p[o0 + 1]; val zt0 = p[o0 + 2]
                val xb0 = p[o0 + 3]; val yb0 = p[o0 + 4]; val zb0 = p[o0 + 5]
                val xt1 = p[o1]; val yt1 = p[o1 + 1]; val zt1 = p[o1 + 2]
                val xb1 = p[o1 + 3]; val yb1 = p[o1 + 4]; val zb1 = p[o1 + 5]
                if (yb0 > yt0 + 0.05f || yb1 > yt1 + 0.05f) continue

                val mx = 0.25f * (xt0 + xt1 + xb0 + xb1)
                val mz = 0.25f * (zt0 + zt1 + zb0 + zb1)
                val minY = min(yb0, yb1)
                val maxY = max(yt0, yt1)

                val (rDist, _, rHw) = closestRiver(mx, mz, rivers)
                if (rDist < rHw + 5.5f) continue

                var blocksLowerRoad = false
                for (rd in roads) {
                    val rn = rd.xs.size
                    for (k in 0 until rn - 1) {
                        val (d2, u) = distPtSegSq(mx, mz, rd.xs[k], rd.zs[k], rd.xs[k + 1], rd.zs[k + 1])
                        if (d2 < (rd.hw + 1.6f) * (rd.hw + 1.6f)) {
                            val ry = rd.ys[k] * (1f - u) + rd.ys[k + 1] * u
                            if (minY < ry + 2.5f && maxY > ry + 0.4f) {
                                blocksLowerRoad = true
                                break
                            }
                        }
                    }
                    if (blocksLowerRoad) break
                }
                if (blocksLowerRoad) continue

                out.quad(
                    floatArrayOf(xt0, yt0, zt0),
                    floatArrayOf(xb0, yb0, zb0),
                    floatArrayOf(xb1, yb1, zb1),
                    floatArrayOf(xt1, yt1, zt1),
                    V3Palette.EMBANK
                )
            }
        }
    }

    /** Generates 2048x2048 ARGB_8888 terrain surface mask: R = footpaths (A), G = riverbanks (W), B = ground asphalt roads (S/L). */
    fun buildWorldMaskBitmap(parts: V3SceneParts): Bitmap {
        val sz = 2048
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFF000000.toInt())
        val canvas = android.graphics.Canvas(bmp)
        val x0 = TerrainData.X0
        val span = TerrainData.GRID * TerrainData.CELL
        val scale = sz / span

        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.LIGHTEN)
        }

        // Green channel: natural rocky & pebble riverbank margins along rivers
        for (r in parts.riverList) {
            if (r.xs.size < 2) continue
            val p = android.graphics.Path()
            p.moveTo((r.xs[0] - x0) * scale, (r.zs[0] - x0) * scale)
            for (j in 1 until r.xs.size) p.lineTo((r.xs[j] - x0) * scale, (r.zs[j] - x0) * scale)
            val baseW = (r.hw * 2f) * scale
            paint.color = Color.rgb(0, 115, 0)
            paint.strokeWidth = baseW * 1.85f
            canvas.drawPath(p, paint)
            paint.color = Color.rgb(0, 235, 0)
            paint.strokeWidth = baseW * 1.38f
            canvas.drawPath(p, paint)
        }

        // Red channel: feathered dirt footpaths & village lanes
        for (seg in parts.pathList) {
            if (seg.xs.size < 2) continue
            val p = android.graphics.Path()
            p.moveTo((seg.xs[0] - x0) * scale, (seg.zs[0] - x0) * scale)
            for (j in 1 until seg.xs.size) p.lineTo((seg.xs[j] - x0) * scale, (seg.zs[j] - x0) * scale)
            val bw = max(2.4f, seg.width * scale)
            paint.color = Color.rgb(95, 0, 0)
            paint.strokeWidth = bw * 1.45f
            canvas.drawPath(p, paint)
            paint.color = Color.rgb(195, 0, 0)
            paint.strokeWidth = bw * 1.05f
            canvas.drawPath(p, paint)
            paint.color = Color.rgb(255, 0, 0)
            paint.strokeWidth = bw * 0.72f
            canvas.drawPath(p, paint)
        }

        // Blue channel: ground asphalt roads rendered directly onto terrain (no hovering 3D ribbon strip)
        for (rd in parts.roadList) {
            if (rd.xs.size < 2) continue
            val p = android.graphics.Path()
            p.moveTo((rd.xs[0] - x0) * scale, (rd.zs[0] - x0) * scale)
            for (j in 1 until rd.xs.size) p.lineTo((rd.xs[j] - x0) * scale, (rd.zs[j] - x0) * scale)
            val bw = max(2.6f, (rd.hw * 2f) * scale)
            paint.color = Color.rgb(0, 0, 125)
            paint.strokeWidth = bw * 1.24f
            canvas.drawPath(p, paint)
            paint.color = Color.rgb(0, 0, 255)
            paint.strokeWidth = bw * 0.98f
            canvas.drawPath(p, paint)
        }
        return bmp
    }

    /**
     * Generates an opaque 2048x2048 ARGB_8888 directional daylight shadow map (RGB = sunlight visibility 0..1, A = 255).
     * Projects soft cool shadows along (-uLightDir.xz / uLightDir.y) for all trees, village houses, and monuments.
     */
    fun buildWorldShadowBitmap(parts: V3SceneParts): Bitmap {
        val sz = 2048
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(0xFFFFFFFF.toInt())
        val canvas = android.graphics.Canvas(bmp)
        val x0 = TerrainData.X0
        val span = TerrainData.GRID * TerrainData.CELL
        val scale = sz / span

        // Opposite of sun vector normalize(-55, 67.5, 35) -> shadow falls Southeast (+0.815 * h, -0.5185 * h)
        val sxPerM = 55f / 67.5f
        val szPerM = -35f / 67.5f

        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
        }

        // 1. Directional & base contact shadows for every tree
        for (tb in parts.trees) {
            val inst = tb.inst
            var idx = 0
            while (idx + 4 < inst.size) {
                val tx = inst[idx]
                val tz = inst[idx + 2]
                val hM = (inst[idx + 4] * tb.nativeHeight).coerceIn(3f, 22f)
                idx += 5

                // Root / trunk base ambient contact shadow
                val basePx = (tx - x0) * scale
                val basePz = (tz - x0) * scale
                val baseR = max(1.1f, hM * 0.16f) * scale
                p.shader = android.graphics.RadialGradient(
                    basePx, basePz, baseR,
                    intArrayOf(Color.argb(145, 22, 34, 46), Color.argb(0, 22, 34, 46)),
                    floatArrayOf(0f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawCircle(basePx, basePz, baseR, p)

                // Cast directional canopy shadow (parchayi)
                val crownFactor = when (tb.kind) {
                    2 -> 0.80f   // tall coconut palm crown
                    1 -> 0.60f   // crape myrtle vase crown
                    else -> 0.64f // broadleaf shade tree
                }
                val crownRadM = when (tb.kind) {
                    2 -> max(2.2f, hM * 0.28f)
                    1 -> max(2.5f, hM * 0.39f)
                    else -> max(2.8f, hM * 0.44f)
                }
                val castX = tx + sxPerM * hM * crownFactor
                val castZ = tz + szPerM * hM * crownFactor
                val cxPx = (castX - x0) * scale
                val czPx = (castZ - x0) * scale
                val crPx = crownRadM * scale
                val coreAlpha = if (tb.kind == 2) 155 else 198
                p.shader = android.graphics.RadialGradient(
                    cxPx, czPx, crPx,
                    intArrayOf(
                        Color.argb(coreAlpha, 18, 28, 40),
                        Color.argb((coreAlpha * 0.78f).toInt(), 20, 32, 44),
                        Color.argb(0, 20, 32, 44)
                    ),
                    floatArrayOf(0f, 0.56f, 1f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cxPx, czPx, crPx, p)

                // Connecting mid-trunk penumbra so shadow feels tied to the tree trunk
                if (tb.kind == 2 || hM > 7.5f) {
                    val midX = tx + sxPerM * hM * (crownFactor * 0.46f)
                    val midZ = tz + szPerM * hM * (crownFactor * 0.46f)
                    val mxPx = (midX - x0) * scale
                    val mzPx = (midZ - x0) * scale
                    val mrPx = max(1.4f, hM * 0.17f) * scale
                    p.shader = android.graphics.RadialGradient(
                        mxPx, mzPx, mrPx,
                        intArrayOf(Color.argb(120, 20, 32, 44), Color.argb(0, 20, 32, 44)),
                        floatArrayOf(0f, 1f),
                        android.graphics.Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(mxPx, mzPx, mrPx, p)
                }
            }
        }

        // 2. Grounding directional shadows for village houses
        val houseR = floatArrayOf(3.8f, 4.2f, 4.8f, 4.0f, 4.4f, 4.6f, 4.8f, 5.2f)
        for (h in parts.houseInsts) {
            val radM = houseR[h.kind.coerceIn(0, 7)] * h.scale * 0.72f
            val castX = h.x + sxPerM * 3.8f
            val castZ = h.z + szPerM * 3.8f
            val hxPx = (castX - x0) * scale
            val hzPx = (castZ - x0) * scale
            val hrPx = radM * 1.12f * scale
            p.shader = android.graphics.RadialGradient(
                hxPx, hzPx, hrPx,
                intArrayOf(Color.argb(135, 22, 34, 46), Color.argb(85, 22, 34, 46), Color.argb(0, 22, 34, 46)),
                floatArrayOf(0f, 0.58f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
            canvas.drawCircle(hxPx, hzPx, hrPx, p)
        }

        // 3. Monument sun shadows (walls, domes, gates)
        for (b in parts.wpColliders) {
            val bh = b.hy * 2f
            val bxSpan = b.hx * 2f
            val bzSpan = b.hz * 2f
            if (bh < 2.2f || bxSpan > 36f || bzSpan > 36f) continue
            val cx = b.cx + sxPerM * min(bh, 12f) * 0.42f
            val cz = b.cz + szPerM * min(bh, 12f) * 0.42f
            val radM = max(1.8f, 0.55f * max(bxSpan, bzSpan))
            val px = (cx - x0) * scale
            val pz = (cz - x0) * scale
            val pr = radM * 1.35f * scale
            p.shader = android.graphics.RadialGradient(
                px, pz, pr,
                intArrayOf(Color.argb(120, 22, 34, 46), Color.argb(0, 22, 34, 46)),
                floatArrayOf(0f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
            canvas.drawCircle(px, pz, pr, p)
        }

        p.shader = null
        return bmp
    }

    /**
     * Emits 3D road deck ribbon spans ONLY for bridges and their sloped approaches (dhalan),
     * while anchoring non-bridge vertices flush to terrain so ground roads use terrain texture cleanly.
     */
    fun emitBridgeRoadSpans(out: V3Batch, r: V3Road, heightAt: (Float, Float) -> Float) {
        val n = r.xs.size
        if (n < 2) return
        val gY = FloatArray(n) { heightAt(r.xs[it], r.zs[it]) }
        val clear = FloatArray(n) { r.ys[it] - gY[it] }
        val bridgeCore = BooleanArray(n) { clear[it] > 0.28f }
        val inBridgeOrRamp = BooleanArray(n)

        var i = 0
        while (i < n) {
            if (!bridgeCore[i]) {
                i++
                continue
            }
            var s = i
            while (s > 0 && (bridgeCore[s - 1] || clear[s - 1] > 0.05f)) s--
            if (s > 0) s--
            var e = i
            while (e < n - 1 && (bridgeCore[e + 1] || clear[e + 1] > 0.05f)) e++
            if (e < n - 1) e++

            val cnt = e - s + 1
            if (cnt >= 2) {
                val subX = FloatArray(cnt)
                val subY = FloatArray(cnt)
                val subZ = FloatArray(cnt)
                for (k in 0 until cnt) {
                    val idx = s + k
                    inBridgeOrRamp[idx] = true
                    subX[k] = r.xs[idx]
                    subZ[k] = r.zs[idx]
                    val isEndToe = (k == 0 || k == cnt - 1) && clear[idx] <= 0.14f
                    subY[k] = if (isEndToe) gY[idx] - 0.06f else max(r.ys[idx], gY[idx] + 0.02f)
                }
                V3Geo.ribbon(out, subX, subY, subZ, cnt, r.hw * 2f, V3Palette.ROAD, continuousUv = true)
            }
            i = e + 1
        }

        // Keep flat ground road segments anchored to ground elevation for physics & footY queries
        for (j in 0 until n) {
            if (!inBridgeOrRamp[j]) {
                r.ys[j] = gY[j]
            }
        }
    }
}


// ---- Ktv3BridgeUpgrades ----


internal object Ktv3BridgeUpgrades {

    /** Curved spline-aligned masonry bridge decks & fascia following lifted roads — zero protruding slabs, zero blocked lower lanes. */
    fun buildCurvedBridges(out: V3Batch, roads: List<V3Road>, rivers: List<V3River>, heightAt: (Float, Float) -> Float) {
        val guardrailGold = v3HexCol(0xE8B931)
        val railPostCol = v3HexCol(0x2D3138)
        for (r in roads) {
            val n = r.xs.size
            if (n < 2) continue
            val clear = FloatArray(n) { r.ys[it] - heightAt(r.xs[it], r.zs[it]) }
            val elevated = BooleanArray(n) { clear[it] > 0.65f }

            var s = 0
            while (s < n - 1) {
                if (!elevated[s] && !elevated[s + 1]) {
                    s++
                    continue
                }
                var e = s + 1
                while (e < n - 1 && (elevated[e] || elevated[e - 1])) e++
                emitCurvedSpan(out, r, s, e, clear, roads, rivers, heightAt, guardrailGold, railPostCol)
                s = e + 1
            }
        }
    }

    private fun emitCurvedSpan(
        out: V3Batch,
        r: V3Road,
        s: Int,
        e: Int,
        clear: FloatArray,
        roads: List<V3Road>,
        rivers: List<V3River>,
        heightAt: (Float, Float) -> Float,
        railGold: FloatArray,
        railDark: FloatArray
    ) {
        val count = e - s + 1
        val lx = FloatArray(count); val lz = FloatArray(count)
        val rx = FloatArray(count); val rz = FloatArray(count)
        val cx = FloatArray(count); val cz = FloatArray(count)
        val topY = FloatArray(count); val botY = FloatArray(count)
        val hwDeck = r.hw + 0.42f

        for (idx in 0 until count) {
            val j = s + idx
            val j0 = max(0, j - 1); val j1 = min(r.xs.size - 1, j + 1)
            var tx = r.xs[j1] - r.xs[j0]; var tz = r.zs[j1] - r.zs[j0]
            val l = max(sqrt(tx * tx + tz * tz), 1e-5f)
            tx /= l; tz /= l
            val nx = -tz * hwDeck; val nz = tx * hwDeck
            cx[idx] = r.xs[j]; cz[idx] = r.zs[j]
            lx[idx] = r.xs[j] + nx; lz[idx] = r.zs[j] + nz
            rx[idx] = r.xs[j] - nx; rz[idx] = r.zs[j] - nz
            topY[idx] = r.ys[j] - 0.05f
            val depth = min(0.52f, max(0.18f, (clear[j] - 0.1f) * 0.55f))
            botY[idx] = r.ys[j] - 0.05f - depth
        }

        // Smooth curved soffit box-girder and stone fascia edges
        for (k in 0 until count - 1) {
            out.mat = 7f
            out.quad(
                floatArrayOf(rx[k], botY[k], rz[k]),
                floatArrayOf(lx[k], botY[k], lz[k]),
                floatArrayOf(lx[k + 1], botY[k + 1], lz[k + 1]),
                floatArrayOf(rx[k + 1], botY[k + 1], rz[k + 1]),
                V3Palette.DECK
            )
            out.mat = 10f
            out.quad(
                floatArrayOf(lx[k], botY[k], lz[k]),
                floatArrayOf(lx[k], topY[k] + 0.14f, lz[k]),
                floatArrayOf(lx[k + 1], topY[k + 1] + 0.14f, lz[k + 1]),
                floatArrayOf(lx[k + 1], botY[k + 1], lz[k + 1]),
                V3Palette.PARAPET
            )
            out.quad(
                floatArrayOf(rx[k], topY[k] + 0.14f, rz[k]),
                floatArrayOf(rx[k], botY[k], rz[k]),
                floatArrayOf(rx[k + 1], botY[k + 1], rz[k + 1]),
                floatArrayOf(rx[k + 1], topY[k + 1] + 0.14f, rz[k + 1]),
                V3Palette.PARAPET
            )

            // Guardrails for river bridges & elevated S-road spans
            val midX = 0.5f * (cx[k] + cx[k + 1])
            val midZ = 0.5f * (cz[k] + cz[k + 1])
            val (rDist, _, rHw) = Ktv3Upgrades.closestRiver(midX, midZ, rivers)
            val nearWater = rDist < rHw + 12f
            if (!r.isLifted || nearWater) {
                val railOff = 0.94f
                val lrx0 = cx[k] + (lx[k] - cx[k]) * railOff; val lrz0 = cz[k] + (lz[k] - cz[k]) * railOff
                val lrx1 = cx[k + 1] + (lx[k + 1] - cx[k + 1]) * railOff; val lrz1 = cz[k + 1] + (lz[k + 1] - cz[k + 1]) * railOff
                val rrx0 = cx[k] + (rx[k] - cx[k]) * railOff; val rrz0 = cz[k] + (rz[k] - cz[k]) * railOff
                val rrx1 = cx[k + 1] + (rx[k + 1] - cx[k + 1]) * railOff; val rrz1 = cz[k + 1] + (rz[k + 1] - cz[k + 1]) * railOff
                val railCol = if (k % 2 == 0) railGold else railDark
                out.mat = if (k % 2 == 0) 33f else 11f
                emitBar(out, lrx0, topY[k] + 0.45f, lrz0, lrx1, topY[k + 1] + 0.45f, lrz1, 0.08f, 0.10f, railCol)
                emitBar(out, rrx0, topY[k] + 0.45f, rrz0, rrx1, topY[k + 1] + 0.45f, rrz1, 0.08f, 0.10f, railCol)
                if (k % 2 == 0) {
                    out.mat = 11f
                    V3Geo.box(out, lrx0, topY[k] + 0.25f, lrz0, 0.07f, 0.28f, 0.07f, 0f, railDark)
                    V3Geo.box(out, rrx0, topY[k] + 0.25f, rrz0, 0.07f, 0.28f, 0.07f, 0f, railDark)
                }
            }
        }

        // Straddle portal bents cleanly outside crossing lower roads + extra river piers
        var distAcc = 0f
        var nextPierDist = 10f
        for (k in 0 until count - 1) {
            distAcc += hypot(cx[k + 1] - cx[k], cz[k + 1] - cz[k])
            val j = s + k
            val (otherDist, otherY, otherHw) = Ktv3Upgrades.closestRoadInfo(cx[k], cz[k], roads, skip = r)
            val overOtherRoad = otherDist < otherHw + r.hw && r.ys[j] > otherY + 2.4f
            if (overOtherRoad && k % 3 == 0) {
                var tx = cx[k + 1] - cx[k]; var tz = cz[k + 1] - cz[k]
                val tl = max(sqrt(tx * tx + tz * tz), 1e-4f)
                tx /= tl; tz /= tl
                val spanHalf = otherHw + r.hw + 3.2f
                val p1x = cx[k] - tz * spanHalf; val p1z = cz[k] + tx * spanHalf
                val p2x = cx[k] + tz * spanHalf; val p2z = cz[k] - tx * spanHalf
                val (d1, _, _) = Ktv3Upgrades.closestRoadInfo(p1x, p1z, roads, skip = r)
                val (d2, _, _) = Ktv3Upgrades.closestRoadInfo(p2x, p2z, roads, skip = r)
                if (d1 > otherHw + 2.4f && d2 > otherHw + 2.4f) {
                    val g1 = heightAt(p1x, p1z) - 1.5f
                    val g2 = heightAt(p2x, p2z) - 1.5f
                    val beamY = botY[k] - 0.35f
                    out.mat = 7f
                    if (beamY - g1 > 1f) V3Geo.cylinder(out, p1x, g1, p1z, 0.72f, 0.62f, beamY - g1, 10, V3Palette.PIER)
                    if (beamY - g2 > 1f) V3Geo.cylinder(out, p2x, g2, p2z, 0.72f, 0.62f, beamY - g2, 10, V3Palette.PIER)
                    emitBar(out, p1x, beamY, p1z, p2x, beamY, p2z, 0.55f, 0.42f, V3Palette.PARAPET)
                }
            } else if ((!r.isLifted || j < 8) && distAcc >= nextPierDist && clear[j] > 1.8f && otherDist > otherHw + 2.6f) {
                nextPierDist = distAcc + 18f
                val ground = heightAt(cx[k], cz[k]) - 1.6f
                val h = botY[k] - ground
                if (h > 0.8f) {
                    out.mat = 7f
                    V3Geo.cylinder(out, cx[k], ground, cz[k], 0.85f, 0.68f, h, 10, V3Palette.PIER)
                }
            }
        }
    }

    private fun emitBar(
        out: V3Batch,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        hw: Float, hh: Float, c: FloatArray
    ) {
        var dx = bx - ax; var dy = by - ay; var dz = bz - az
        val dl = max(sqrt(dx * dx + dy * dy + dz * dz), 1e-6f)
        dx /= dl; dy /= dl; dz /= dl
        val upx = if (abs(dy) > 0.99f) 1f else 0f
        val upy = if (abs(dy) > 0.99f) 0f else 1f
        var e1 = floatArrayOf(-dz * upy, dz * upx, dx * upy - dy * upx)
        val l1 = max(sqrt(e1[0] * e1[0] + e1[1] * e1[1] + e1[2] * e1[2]), 1e-6f)
        e1 = floatArrayOf(e1[0] / l1 * hw, e1[1] / l1 * hw, e1[2] / l1 * hw)
        var e2 = floatArrayOf(dy * e1[2] - dz * e1[1], dz * e1[0] - dx * e1[2], dx * e1[1] - dy * e1[0])
        val l2 = max(sqrt(e2[0] * e2[0] + e2[1] * e2[1] + e2[2] * e2[2]), 1e-6f)
        e2 = floatArrayOf(e2[0] / l2 * hh, e2[1] / l2 * hh, e2[2] / l2 * hh)
        val corner = arrayOf(
            floatArrayOf(e1[0] + e2[0], e1[1] + e2[1], e1[2] + e2[2]),
            floatArrayOf(-e1[0] + e2[0], -e1[1] + e2[1], -e1[2] + e2[2]),
            floatArrayOf(-e1[0] - e2[0], -e1[1] - e2[1], -e1[2] - e2[2]),
            floatArrayOf(e1[0] - e2[0], e1[1] - e2[1], e1[2] - e2[2])
        )
        fun at(px: Float, py: Float, pz: Float, o: FloatArray) = floatArrayOf(px + o[0], py + o[1], pz + o[2])
        for (i in 0 until 4) {
            val c0 = corner[i]; val c1 = corner[(i + 1) % 4]
            out.quad(at(ax, ay, az, c0), at(bx, by, bz, c0), at(bx, by, bz, c1), at(ax, ay, az, c1), c)
        }
    }
}


// ---- Ktv3SceneBuilder ----


object V3Palette {
    val SEA = v3Colour(14, 107, 150)
    val BEACH = v3Colour(219, 204, 153)
    val PLAIN = v3Colour(92, 158, 66)
    val HILL = v3Colour(72, 127, 56)
    val HIGH = v3Colour(133, 112, 86)
    val SNOW = v3Colour(225, 226, 230)
    val ROAD = v3Colour(70, 72, 77)
    val RIVER = v3Colour(16, 112, 156)
    val EMBANK = v3Colour(156, 139, 104)
    val DECK = v3Colour(106, 110, 117)
    val PARAPET = v3Colour(188, 178, 156)
    val PIER = v3Colour(164, 158, 146)
    val LANE = v3Colour(188, 164, 110)
    val FOOT = v3Colour(179, 155, 111)
}

class V3InstancedSet(val template: V3Batch, val inst: FloatArray, val count: Int)

data class V3BoxPrim(
    val cx: Float, val cy: Float, val cz: Float,
    val hx: Float, val hy: Float, val hz: Float,
    val yaw: Float, val mat: Int
)

data class V3HouseInst(val kind: Int, val x: Float, val y: Float, val z: Float, val yaw: Float, val scale: Float = 2f)

class V3SceneParts(
    val upgradedRealistic: Boolean,
    val rawTerrain: V3Batch?,
    val upgradedTerrainVerts: FloatArray?,
    val upgradedTerrainIdx: IntArray?,
    val sea: V3Batch?,
    val water: V3Batch,
    val roads: V3Batch,
    val embank: V3Batch,
    val bridges: V3Batch,
    val paths: V3Batch,
    val world: V3Batch,
    val instanced: List<V3InstancedSet>,
    val trees: List<V3TreeBatchSet>,
    val terrainData: TerrainData,
    val roadList: List<V3Road>,
    val riverList: List<V3River>,
    val embanks: List<V3EmbankRecord>,
    val pathList: List<V3PathSeg>,
    val landmarkShifts: Map<String, FloatArray>,
    val houseTemplates: Array<List<V3BoxPrim>>,
    val houseInsts: List<V3HouseInst>,
    val wpColliders: List<V3BoxPrim>
)

private class V3HeightSampler(terrainBytes: ByteArray) {
    val size = TerrainData.GRID
    val cell = TerrainData.CELL
    val x0 = TerrainData.X0
    val h = FloatArray(size * size)
    val sea = BooleanArray(size * size)

    init {
        val sb = ByteBuffer.wrap(terrainBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until size * size) {
            val v = sb.get(i).toInt()
            if (v == TerrainData.SEA_NONE) sea[i] = true else h[i] = v * 0.1f
        }
    }

    fun heightAt(x: Float, z: Float): Float {
        val fi = ((x - x0) / cell).coerceIn(0f, size - 1.001f)
        val fk = ((z - x0) / cell).coerceIn(0f, size - 1.001f)
        val i0 = fi.toInt(); val k0 = fk.toInt()
        val tx = fi - i0; val tz = fk - k0
        val a = h[k0 * size + i0] * (1f - tx) + h[k0 * size + i0 + 1] * tx
        val b = h[(k0 + 1) * size + i0] * (1f - tx) + h[(k0 + 1) * size + i0 + 1] * tx
        return a * (1f - tz) + b * tz
    }

    fun buildRawTerrain(out: V3Batch) {
        val n = size
        val ids = IntArray(n * n)
        for (k in 0 until n) for (i in 0 until n) {
            val c = k * n + i
            val il = if (i > 0) i - 1 else i
            val ir = if (i < n - 1) i + 1 else i
            val kd = if (k > 0) k - 1 else k
            val ku = if (k < n - 1) k + 1 else k
            val dhx = (h[k * n + ir] - h[k * n + il]) / ((ir - il) * cell)
            val dhz = (h[ku * n + i] - h[kd * n + i]) / ((ku - kd) * cell)
            val nx = -dhx; val ny = 1f; val nz = -dhz
            val l = sqrt(nx * nx + ny * ny + nz * nz)
            val hc = h[c]; val isSea = sea[c]
            out.mat = when {
                isSea -> -1f
                hc < 1.5f -> 14f
                hc < 40f -> 27f
                hc < 70f -> 28f
                else -> 32f
            }
            val col = when {
                isSea -> V3Palette.SEA
                hc < 1.5f -> V3Palette.BEACH
                hc < 14f -> V3Palette.PLAIN
                hc < 40f -> V3Palette.HILL
                hc < 70f -> V3Palette.HIGH
                else -> V3Palette.SNOW
            }
            ids[c] = out.vertex(x0 + i * cell, hc, x0 + k * cell, nx / l, ny / l, nz / l, col)
        }
        for (k in 0 until n - 1) for (i in 0 until n - 1) {
            val a = ids[k * n + i]; val b = ids[k * n + i + 1]
            val c = ids[(k + 1) * n + i + 1]; val d = ids[(k + 1) * n + i]
            out.tri(a, d, b); out.tri(b, d, c)
        }
    }
}

object Ktv3SceneBuilder {
    private const val DOOR_OPEN = -1.12f
    private const val HOUSE_KINDS = 8

    fun build(context: Context, upgradedRealistic: Boolean, onProgress: ((Float) -> Unit)? = null): V3SceneParts {
        onProgress?.invoke(0.02f)
        val terrainBytes = context.assets.open("maps/india_v3_terrain.bin").use { it.readBytes() }
        return context.assets.open("maps/india_v3_records.txt").use { stream ->
            BufferedReader(InputStreamReader(stream)).useLines { lines ->
                buildFromRaw(terrainBytes, lines, upgradedRealistic, onProgress)
            }
        }
    }

    fun buildFromRaw(
        terrainBytes: ByteArray,
        recordsLines: Sequence<String>,
        upgradedRealistic: Boolean,
        onProgress: ((Float) -> Unit)? = null
    ): V3SceneParts {
        val rawTerrain: V3Batch?
        val upTerrainVerts: FloatArray?
        val upTerrainIdx: IntArray?
        val seaBatch: V3Batch?
        val water = V3Batch().also { it.mat = 35f }
        val roads = V3Batch().also { it.mat = 25f }
        val embank = V3Batch().also { it.mat = 28f }
        val bridges = V3Batch().also { it.mat = 7f }
        val paths = V3Batch().also { it.mat = 28f }
        val world = V3Batch()

        val treeInst = Array(3) { V3FloatList() }
        val wall = Array(HOUSE_KINDS) { V3Batch() }
        val door = Array(HOUSE_KINDS) { V3Batch() }
        val hinge = Array(HOUSE_KINDS) { FloatArray(3) }
        val inst = Array(HOUSE_KINDS) { V3FloatList() }
        val doorInst = Array(HOUSE_KINDS) { V3FloatList() }
        val pal = ArrayList<FloatArray>()
        val houseTpl = Array(HOUSE_KINDS) { ArrayList<V3BoxPrim>() }
        val houseInstList = ArrayList<V3HouseInst>()
        val wpColList = ArrayList<V3BoxPrim>()
        var resultTd: TerrainData? = null
        var resultRoads: List<V3Road> = emptyList()
        var resultRivers: List<V3River> = emptyList()
        var resultEmbanks: List<V3EmbankRecord> = emptyList()
        var resultPaths: List<V3PathSeg> = emptyList()
        var resultLmShifts: Map<String, FloatArray> = emptyMap()

        if (upgradedRealistic) {
            rawTerrain = null
            val rawLines = recordsLines.toList()
            onProgress?.invoke(0.06f)
            val rawSampler = V3HeightSampler(terrainBytes)
            val sanitized = Ktv3Upgrades.prepare(terrainBytes, rawLines, { p -> onProgress?.invoke(0.06f + p * 0.48f) }) { x, z -> rawSampler.heightAt(x, z) }
            onProgress?.invoke(0.56f)
            val td = sanitized.carvedTerrainData
            resultTd = td
            resultRoads = sanitized.roads
            resultRivers = sanitized.rivers
            resultEmbanks = sanitized.embanks
            resultPaths = sanitized.pathList
            resultLmShifts = sanitized.landmarkShifts
            val mesh = td.buildTerrainMesh()
            upTerrainVerts = mesh.first
            upTerrainIdx = mesh.second
            seaBatch = Ktv3Upgrades.buildSeaMesh(td, sanitized.rivers)
            onProgress?.invoke(0.70f)

            val postSampler = V3HeightSampler(sanitized.carvedTerrainBytes)
            for (r in sanitized.rivers) Ktv3Upgrades.emitFlowingRiverRibbon(water, r)
            for (rd in sanitized.roads) Ktv3Upgrades.emitBridgeRoadSpans(roads, rd) { x, z -> postSampler.heightAt(x, z) }
            Ktv3Upgrades.emitFilteredEmbanks(embank, sanitized.embanks, sanitized.rivers, sanitized.roads)
            Ktv3BridgeUpgrades.buildCurvedBridges(bridges, sanitized.roads, sanitized.rivers) { x, z -> postSampler.heightAt(x, z) }
            onProgress?.invoke(0.82f)

            var houseIdx = 0
            for (line in rawLines) {
                if (line.isEmpty()) continue
                val t = line.split(' ')
                when (t[0]) {
                    "A" -> Unit // Village paths are baked cleanly into terrain surface texture via world mask
                    "T" -> {
                        val k = t[1].toInt()
                        val tx = t[2].toFloat(); val tz = t[3].toFloat()
                        val (rdD, _, rdHw) = Ktv3Upgrades.closestRoadInfo(tx, tz, sanitized.roads)
                        if (rdD < rdHw + 1.8f) continue
                        val (rvD, _, rvHw) = Ktv3Upgrades.closestRiver(tx, tz, sanitized.rivers)
                        if (rvD < rvHw + 1.2f) continue
                        val postY = postSampler.heightAt(tx, tz)
                        if (postY <= 0.15f) continue
                        var inMonument = false
                        for (mb in sanitized.monumentBoxes) {
                            if (tx >= mb[0] && tx <= mb[1] && tz >= mb[2] && tz <= mb[3]) {
                                inMonument = true; break
                            }
                        }
                        if (inMonument) continue
                        treeInst[k].add(tx); treeInst[k].add(postY - 0.06f); treeInst[k].add(tz)
                        treeInst[k].add(t[5].toFloat()); treeInst[k].add(t[6].toFloat())
                    }
                    "PAL" -> for (j in 1 until t.size) pal.add(v3HexCol(t[j].toInt()))
                    "TH" -> hinge[t[1].toInt()] = floatArrayOf(t[2].toFloat(), t[3].toFloat(), t[4].toFloat())
                    "TP" -> {
                        val hk = t[1].toInt()
                        addPrim(wall[hk], t, 2, pal)
                        if (t[2] == "X") {
                            houseTpl[hk].add(V3BoxPrim(t[4].toFloat(), t[5].toFloat(), t[6].toFloat(), t[7].toFloat(), t[8].toFloat(), t[9].toFloat(), t[10].toFloat(), t[3].toInt()))
                        }
                    }
                    "TD" -> addPrim(door[t[1].toInt()], t, 2, pal)
                    "I" -> {
                        val ah = sanitized.adjustedHouses.getOrNull(houseIdx++)
                        val k = ah?.kind ?: t[1].toInt()
                        val x = ah?.x ?: t[2].toFloat()
                        val y = ah?.y ?: t[3].toFloat()
                        val z = ah?.z ?: t[4].toFloat()
                        val yaw = ah?.yaw ?: t[5].toFloat()
                        val sc = ah?.scale ?: 2.0f
                        houseInstList.add(V3HouseInst(k, x, y, z, yaw, sc))
                        inst[k].add(x); inst[k].add(y); inst[k].add(z); inst[k].add(yaw); inst[k].add(sc)
                        val h = hinge[k]
                        val c = cos(yaw); val s = sin(yaw)
                        doorInst[k].add(x + (h[0] * c + h[2] * s) * sc)
                        doorInst[k].add(y + h[1] * sc)
                        doorInst[k].add(z + (-h[0] * s + h[2] * c) * sc)
                        doorInst[k].add(yaw + DOOR_OPEN)
                        doorInst[k].add(sc)
                    }
                }
            }
            for (wt in sanitized.transformedWps) {
                if (wt.isNotEmpty() && Ktv3Upgrades.shouldKeepWp(wt, sanitized.roads)) {
                    addPrim(world, wt, 1, pal)
                    extractWpCollider(wt, wpColList)
                }
            }

            // Plant realistic game trees in the shifted Taj Mahal Charbagh garden rows (no patti / cone trees)
            val tajSh = sanitized.landmarkShifts["taj"]
            val tajSx = tajSh?.get(0) ?: 0f
            val tajSz = tajSh?.get(1) ?: 0f
            val tajZc = -183.5f + tajSz
            val xsGarden = floatArrayOf(-81f + tajSx, -68f + tajSx, -55f + tajSx, -42f + tajSx)
            val zOffsets = floatArrayOf(-12.5f, 12.5f, -19.5f, 19.5f)
            for (xi in xsGarden.indices) {
                for (zi in zOffsets.indices) {
                    if (zi >= 2 && (xi == 1 || xi == 2)) continue
                    val tx = xsGarden[xi]
                    val tz = tajZc + zOffsets[zi]
                    val (rdD, _, rdHw) = Ktv3Upgrades.closestRoadInfo(tx, tz, sanitized.roads)
                    if (rdD < rdHw + 2.2f) continue
                    val (rvD, _, rvHw) = Ktv3Upgrades.closestRiver(tx, tz, sanitized.rivers)
                    if (rvD < rvHw + 2.0f) continue
                    val py = postSampler.heightAt(tx, tz)
                    if (py <= 0.4f) continue
                    val tk = if ((xi + zi) % 3 == 0) 1 else 0
                    val yaw = ((xi * 1.17f + zi * 2.09f) % (2f * PI.toFloat()))
                    val th = if (tk == 1) 6.6f else 8.1f
                    treeInst[tk].add(tx); treeInst[tk].add(py - 0.06f); treeInst[tk].add(tz)
                    treeInst[tk].add(yaw); treeInst[tk].add(th)
                }
            }
        } else {
            val sampler = V3HeightSampler(terrainBytes)
            upTerrainVerts = null
            upTerrainIdx = null
            seaBatch = null
            rawTerrain = V3Batch().also { sampler.buildRawTerrain(it) }

            for (line in recordsLines) {
                if (line.isEmpty()) continue
                val t = line.split(' ')
                when (t[0]) {
                    "W" -> river(water, t, sampler)
                    "S" -> roadRun(roads, t, sampler, continuousUv = false)
                    "L" -> liftedRun(roads, t, continuousUv = false)
                    "K" -> embankment(embank, t)
                    "B" -> deckRaw(bridges, t)
                    "A" -> villagePath(paths, t, sampler, continuousUv = false)
                    "T" -> {
                        val k = t[1].toInt()
                        treeInst[k].add(t[2].toFloat()); treeInst[k].add(t[4].toFloat()); treeInst[k].add(t[3].toFloat())
                        treeInst[k].add(t[5].toFloat()); treeInst[k].add(t[6].toFloat())
                    }
                    "PAL" -> for (j in 1 until t.size) pal.add(v3HexCol(t[j].toInt()))
                    "TH" -> hinge[t[1].toInt()] = floatArrayOf(t[2].toFloat(), t[3].toFloat(), t[4].toFloat())
                    "TP" -> addPrim(wall[t[1].toInt()], t, 2, pal)
                    "TD" -> addPrim(door[t[1].toInt()], t, 2, pal)
                    "WP" -> addPrim(world, t, 1, pal)
                    "I" -> {
                        val k = t[1].toInt()
                        val x = t[2].toFloat(); val y = t[3].toFloat(); val z = t[4].toFloat()
                        val yaw = t[5].toFloat()
                        inst[k].add(x); inst[k].add(y); inst[k].add(z); inst[k].add(yaw); inst[k].add(1f)
                        val h = hinge[k]
                        val c = cos(yaw); val s = sin(yaw)
                        doorInst[k].add(x + h[0] * c + h[2] * s)
                        doorInst[k].add(y + h[1])
                        doorInst[k].add(z - h[0] * s + h[2] * c)
                        doorInst[k].add(yaw + DOOR_OPEN)
                        doorInst[k].add(1f)
                    }
                }
            }
        }

        val sets = ArrayList<V3InstancedSet>()
        for (k in 0 until HOUSE_KINDS) {
            if (inst[k].n > 0) sets.add(V3InstancedSet(wall[k], inst[k].a.copyOf(inst[k].n), inst[k].n / 5))
            if (doorInst[k].n > 0) sets.add(V3InstancedSet(door[k], doorInst[k].a.copyOf(doorInst[k].n), doorInst[k].n / 5))
        }

        val kit = V3TreeKit(pal, upgradedRealistic)
        val trees = ArrayList<V3TreeBatchSet>()
        for (k in 0 until 3) {
            val n = treeInst[k].n / 5
            if (n == 0) continue
            val instArr = treeInst[k].a.copyOf(treeInst[k].n)
            for (i in 0 until n) instArr[i * 5 + 4] = instArr[i * 5 + 4] / kit.nativeHeight[k]
            trees.add(V3TreeBatchSet(k, kit.full[k], kit.far[k], instArr, n, kit.nativeHeight[k]))
        }

        return V3SceneParts(
            upgradedRealistic = upgradedRealistic,
            rawTerrain = rawTerrain,
            upgradedTerrainVerts = upTerrainVerts,
            upgradedTerrainIdx = upTerrainIdx,
            sea = seaBatch,
            water = water,
            roads = roads,
            embank = embank,
            bridges = bridges,
            paths = paths,
            world = world,
            instanced = sets,
            trees = trees,
            terrainData = resultTd ?: TerrainData(terrainBytes),
            roadList = resultRoads,
            riverList = resultRivers,
            embanks = resultEmbanks,
            pathList = resultPaths,
            landmarkShifts = resultLmShifts,
            houseTemplates = Array(HOUSE_KINDS) { houseTpl[it] },
            houseInsts = houseInstList,
            wpColliders = wpColList
        )
    }

    private fun extractWpCollider(t: List<String>, out: MutableList<V3BoxPrim>) {
        val mat = t[2].toInt()
        when (t[1]) {
            "X" -> {
                val cx = t[3].toFloat(); val cy = t[4].toFloat(); val cz = t[5].toFloat()
                val hx = t[6].toFloat(); val hy = t[7].toFloat(); val hz = t[8].toFloat()
                val yaw = t[9].toFloat()
                if (hy >= 0.08f && (hx >= 0.04f || hz >= 0.04f)) {
                    out.add(V3BoxPrim(cx, cy, cz, hx, hy, hz, yaw, mat))
                }
            }
            "Q" -> {
                val x0 = t[3].toFloat(); val y0 = t[4].toFloat(); val z0 = t[5].toFloat()
                val x1 = t[6].toFloat(); val y1 = t[7].toFloat(); val z1 = t[8].toFloat()
                val x2 = t[9].toFloat(); val y2 = t[10].toFloat(); val z2 = t[11].toFloat()
                val x3 = t[12].toFloat(); val y3 = t[13].toFloat(); val z3 = t[14].toFloat()
                val minY = min(min(y0, y1), min(y2, y3))
                val maxY = max(max(y0, y1), max(y2, y3))
                val dy = maxY - minY
                val e1x = x1 - x0; val e1z = z1 - z0
                val e2x = x2 - x1; val e2z = z2 - z1
                val len1 = hypot(e1x, e1z)
                val len2 = hypot(e2x, e2z)
                // Flat monument plinth/floor/step vs upright wall quad
                if (dy < 0.25f) {
                    val minX = min(min(x0, x1), min(x2, x3)); val maxX = max(max(x0, x1), max(x2, x3))
                    val minZ = min(min(z0, z1), min(z2, z3)); val maxZ = max(max(z0, z1), max(z2, z3))
                    val hx = (maxX - minX) * 0.5f; val hz = (maxZ - minZ) * 0.5f
                    if (hx >= 0.4f && hz >= 0.4f && hx <= 22f && hz <= 22f) {
                        out.add(V3BoxPrim((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f, hx, max(dy * 0.5f, 0.08f), hz, 0f, -100 - mat))
                    }
                } else if (dy >= 0.35f) {
                    val ax: Float; val az: Float; val len: Float
                    if (len1 >= len2) { ax = e1x; az = e1z; len = len1 } else { ax = e2x; az = e2z; len = len2 }
                    if (len in 0.22f..18f) {
                        val yaw = atan2(ax, az)
                        val cx = 0.25f * (x0 + x1 + x2 + x3)
                        val cz = 0.25f * (z0 + z1 + z2 + z3)
                        val cy = 0.5f * (minY + maxY)
                        out.add(V3BoxPrim(cx, cy, cz, 0.14f, dy * 0.5f, len * 0.5f, yaw, mat))
                    }
                }
            }
        }
    }

    private fun addPrim(out: V3Batch, t: List<String>, base: Int, pal: List<FloatArray>) {
        out.mat = t[base + 1].toFloat()
        val c = pal[t[base + 1].toInt()]
        fun v(i: Int): Float = t[base + 2 + i].toFloat()
        when (t[base]) {
            "X" -> V3Geo.box(out, v(0), v(1), v(2), v(3), v(4), v(5), v(6), c)
            "Q" -> out.quad(
                floatArrayOf(v(0), v(1), v(2)), floatArrayOf(v(3), v(4), v(5)),
                floatArrayOf(v(6), v(7), v(8)), floatArrayOf(v(9), v(10), v(11)), c
            )
            "T" -> out.triangle(
                floatArrayOf(v(0), v(1), v(2)), floatArrayOf(v(3), v(4), v(5)), floatArrayOf(v(6), v(7), v(8)), c
            )
            "B" -> bar(out, v(0), v(1), v(2), v(3), v(4), v(5), v(6), v(7), c)
        }
    }

    private fun bar(
        out: V3Batch,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        hw: Float, hh: Float, c: FloatArray
    ) {
        var dx = bx - ax; var dy = by - ay; var dz = bz - az
        val dl = max(sqrt(dx * dx + dy * dy + dz * dz), 1e-6f)
        dx /= dl; dy /= dl; dz /= dl
        val upx = if (abs(dy) > 0.99f) 1f else 0f
        val upy = if (abs(dy) > 0.99f) 0f else 1f
        var e1 = floatArrayOf(-dz * upy, dz * upx, dx * upy - dy * upx)
        val l1 = max(sqrt(e1[0] * e1[0] + e1[1] * e1[1] + e1[2] * e1[2]), 1e-6f)
        e1 = floatArrayOf(e1[0] / l1 * hw, e1[1] / l1 * hw, e1[2] / l1 * hw)
        var e2 = floatArrayOf(dy * e1[2] - dz * e1[1], dz * e1[0] - dx * e1[2], dx * e1[1] - dy * e1[0])
        val l2 = max(sqrt(e2[0] * e2[0] + e2[1] * e2[1] + e2[2] * e2[2]), 1e-6f)
        e2 = floatArrayOf(e2[0] / l2 * hh, e2[1] / l2 * hh, e2[2] / l2 * hh)
        val corner = arrayOf(
            floatArrayOf(e1[0] + e2[0], e1[1] + e2[1], e1[2] + e2[2]),
            floatArrayOf(-e1[0] + e2[0], -e1[1] + e2[1], -e1[2] + e2[2]),
            floatArrayOf(-e1[0] - e2[0], -e1[1] - e2[1], -e1[2] - e2[2]),
            floatArrayOf(e1[0] - e2[0], e1[1] - e2[1], e1[2] - e2[2])
        )
        fun at(px: Float, py: Float, pz: Float, o: FloatArray) = floatArrayOf(px + o[0], py + o[1], pz + o[2])
        for (i in 0 until 4) {
            val c0 = corner[i]; val c1 = corner[(i + 1) % 4]
            out.quad(at(ax, ay, az, c0), at(bx, by, bz, c0), at(bx, by, bz, c1), at(ax, ay, az, c1), c)
        }
    }

    private fun river(out: V3Batch, t: List<String>, sampler: V3HeightSampler) {
        val hw = t[1].toFloat(); val n = t[2].toInt()
        val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
        for (j in 0 until n) {
            xs[j] = t[3 + 3 * j].toFloat(); zs[j] = t[4 + 3 * j].toFloat()
            ys[j] = max(t[5 + 3 * j].toFloat(), sampler.heightAt(xs[j], zs[j])) + 0.15f
        }
        V3Geo.ribbon(out, xs, ys, zs, n, 2f * hw * 1.04f, V3Palette.RIVER)
    }

    private fun roadRun(out: V3Batch, t: List<String>, sampler: V3HeightSampler, continuousUv: Boolean) {
        val w = t[1].toFloat(); val n = t[2].toInt()
        val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
        for (j in 0 until n) {
            xs[j] = t[3 + 2 * j].toFloat(); zs[j] = t[4 + 2 * j].toFloat()
            ys[j] = sampler.heightAt(xs[j], zs[j]) + 0.32f
        }
        V3Geo.ribbon(out, xs, ys, zs, n, w, V3Palette.ROAD, continuousUv)
    }

    private fun liftedRun(out: V3Batch, t: List<String>, continuousUv: Boolean) {
        val w = t[1].toFloat(); val n = t[2].toInt()
        val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
        for (j in 0 until n) {
            xs[j] = t[3 + 3 * j].toFloat(); ys[j] = t[4 + 3 * j].toFloat() + 0.32f; zs[j] = t[5 + 3 * j].toFloat()
        }
        V3Geo.ribbon(out, xs, ys, zs, n, w, V3Palette.ROAD, continuousUv)
    }

    private fun embankment(out: V3Batch, t: List<String>) {
        val n = t[1].toInt()
        for (j in 0 until n - 1) {
            val o0 = 2 + 6 * j; val o1 = o0 + 6
            out.quad(
                floatArrayOf(t[o0].toFloat(), t[o0 + 1].toFloat(), t[o0 + 2].toFloat()),
                floatArrayOf(t[o0 + 3].toFloat(), t[o0 + 4].toFloat(), t[o0 + 5].toFloat()),
                floatArrayOf(t[o1 + 3].toFloat(), t[o1 + 4].toFloat(), t[o1 + 5].toFloat()),
                floatArrayOf(t[o1].toFloat(), t[o1 + 1].toFloat(), t[o1 + 2].toFloat()),
                V3Palette.EMBANK
            )
        }
    }

    private fun deckRaw(out: V3Batch, t: List<String>) {
        val x = t[1].toFloat(); val z = t[2].toFloat(); val len = t[3].toFloat()
        val w = t[4].toFloat(); val yaw = t[5].toFloat(); val top = t[6].toFloat()
        V3Geo.box(out, x, top - 0.45f, z, w / 2f, 0.45f, len / 2f, yaw, V3Palette.DECK)
    }

    private fun villagePath(out: V3Batch, t: List<String>, sampler: V3HeightSampler, continuousUv: Boolean) {
        val lane = t[1] == "0"; val w = t[2].toFloat(); val n = t[3].toInt()
        val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
        for (j in 0 until n) {
            xs[j] = t[4 + 2 * j].toFloat(); zs[j] = t[5 + 2 * j].toFloat()
            ys[j] = sampler.heightAt(xs[j], zs[j]) + 0.1f
        }
        V3Geo.ribbon(out, xs, ys, zs, n, w, if (lane) V3Palette.LANE else V3Palette.FOOT, continuousUv)
    }
}


// ---- Ktv3Shaders ----


object Ktv3Shaders {
    const val STRIDE_V3 = 48

    private val RAW_PROC_GLSL = """
        float dlH(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
        float dlN(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.0-2.0*f);
         float a=dlH(i),b=dlH(i+vec2(1.0,0.0)),c=dlH(i+vec2(0.0,1.0)),d=dlH(i+vec2(1.0,1.0));
         return mix(mix(a,b,f.x),mix(c,d,f.x),f.y);}
        float dlF(vec2 p){return 0.55*dlN(p)+0.3*dlN(p*2.07+3.1)+0.15*dlN(p*4.13+7.7);}
        vec3 dlProc(int id,vec2 uv,vec3 c){
         float f=1.0;
         if(id==0||id==3||id==4){f=0.95+0.09*dlF(uv*3.0);}
         else if(id==1){
          float row=floor(uv.y/0.075);
          vec2 q=vec2(uv.x/0.23+0.5*mod(row,2.0),uv.y/0.075);
          vec2 g=fract(q);
          if(g.x<0.07||g.y<0.14){return vec3(0.80,0.78,0.73)*(0.9+0.12*dlF(uv*20.0));}
          f=(0.8+0.3*dlH(floor(q)))*(0.92+0.14*dlF(uv*6.0));
         }
         else if(id==2){f=(0.84+0.22*dlF(uv*5.0))*(dlH(floor(uv*40.0))>0.97?1.15:1.0);}
         else if(id==5){
          vec2 q=vec2(uv.x/0.16+0.5*mod(floor(uv.y/0.11),2.0),uv.y/0.11);vec2 g=fract(q);
          if(g.x<0.06||g.y<0.1){return c*0.62;}
          f=(0.82+0.3*dlH(floor(q)))*(0.9+0.12*sin(g.x*3.14));
         }
         else if(id==6){f=0.78+0.4*dlN(vec2(uv.x*55.0,uv.y*5.0));}
         else if(id==7||id==26){f=(0.9+0.16*dlF(uv*4.0))*(dlH(floor(uv*120.0))>0.96?1.12:1.0);}
         else if(id==8){
          float seam=step(0.955,fract(uv.x/0.15));
          f=(0.72+0.36*dlN(vec2(uv.x*3.0,uv.y*25.0)))*(seam>0.5?0.55:1.0);
         }
         else if(id==10){
          vec2 g=fract(uv/0.3);
          f=(0.9+0.12*dlH(floor(uv/0.3)))*((g.x<0.03||g.y<0.03)?0.7:1.0);
         }
         else if(id==14){f=0.92+0.14*dlF(uv*8.0)+(dlH(floor(uv*90.0))>0.97?0.1:0.0);}
         else if(id==15||id==16||id==31){f=0.72+0.5*dlF(uv*4.0);}
         else if(id==18){float v=abs(sin((uv.x+2.0*dlF(uv*1.5))*6.0));f=0.97-0.14*smoothstep(0.9,1.0,v)+0.04*dlF(uv*10.0);}
         else if(id==19){f=0.9+0.14*sin(uv.y*40.0+3.0*dlF(uv*2.0))+0.06*dlF(uv*12.0);}
         else if(id==20||id==29){f=0.5+0.7*dlN(vec2(uv.x*18.0,uv.y*1.6));}
         else if(id==21||id==22||id==23||id==17){f=0.72+0.5*dlN(uv*9.0)+(dlH(floor(uv*60.0))>0.9?0.12:0.0);}
         else if(id==25){f=0.8+0.35*dlN(uv*60.0)+(dlH(floor(uv*140.0))>0.96?0.2:0.0);}
         else if(id==27||id==30){f=0.8+0.4*dlN(uv*7.0)+(dlH(floor(uv*80.0))>0.93?0.15:0.0);}
         else if(id==28){f=0.85+0.3*dlN(uv*4.0);}
         else if(id==35){float w=dlF(vec2(uv.x*0.7+uv.y*0.25,uv.y*2.6));f=0.84+0.26*w+(dlH(floor(uv*vec2(7.0,19.0)))>0.985?0.3:0.0);}
         return c*f;
        }
    """.trimIndent()

    const val RAW_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNor;
        layout(location = 2) in vec3 aCol;
        layout(location = 3) in float aMat;
        layout(location = 4) in vec2 aUv;
        uniform mat4 uMVP;
        out vec3 vNor;
        out vec3 vCol;
        out float vMat;
        out vec2 vUv;
        void main() {
            vNor = aNor; vCol = aCol; vMat = aMat; vUv = aUv;
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """

    const val RAW_VERT_INST = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNor;
        layout(location = 2) in vec3 aCol;
        layout(location = 3) in float aMat;
        layout(location = 4) in vec2 aUv;
        layout(location = 5) in vec4 aInst;
        layout(location = 6) in float aScale;
        uniform mat4 uMVP;
        out vec3 vNor;
        out vec3 vCol;
        out float vMat;
        out vec2 vUv;
        vec3 turn(vec3 v, float a) {
            float c = cos(a); float s = sin(a);
            return vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c);
        }
        void main() {
            vNor = turn(aNor, aInst.w); vCol = aCol; vMat = aMat; vUv = aUv * aScale;
            gl_Position = uMVP * vec4(turn(aPos * aScale, aInst.w) + aInst.xyz, 1.0);
        }
    """

    val RAW_FRAG = """#version 300 es
        precision highp float;
        precision highp int;
        in vec3 vNor;
        in vec3 vCol;
        in float vMat;
        in vec2 vUv;
        uniform vec3 uLight;
        out vec4 outColor;
        $RAW_PROC_GLSL
        void main() {
            vec3 base = vCol;
            if (vMat >= 0.0) base = dlProc(int(vMat + 0.5), vUv, vCol);
            float d = abs(dot(normalize(vNor), uLight));
            outColor = vec4(base * (0.42 + 0.58 * d), 1.0);
        }
    """

    private const val UP_SHARED_GLSL = """
        uniform vec3 uCamPos;
        uniform vec3 uLightDir;
        uniform vec3 uFogColor;
        uniform float uFogNear;
        uniform float uFogFar;
        uniform float uFogEnabled;
        vec3 toSrgb(vec3 lin) { return pow(max(lin, vec3(1e-4)), vec3(1.0 / 2.2)); }
        vec3 toLin(vec3 srgb) { return pow(max(srgb, vec3(1e-4)), vec3(2.2)); }
        vec3 srgbSample(sampler2D t, vec2 uv) { return pow(max(texture(t, uv).rgb, vec3(1e-4)), vec3(2.2)); }
        vec3 applyAtmosphereFog(vec3 color, vec3 worldPos, vec3 camPos) {
            if (uFogEnabled < 0.5) return color;
            float fgD = length(worldPos - camPos);
            float fgT = clamp((fgD - uFogNear) / max(uFogFar - uFogNear, 1.0), 0.0, 1.0);
            vec3 fgV = normalize(worldPos - camPos);
            float fgH = mix(1.0, 0.55, smoothstep(25.0, 170.0, worldPos.y));
            float fogFactor = (1.0 - exp(-pow(max(fgT * 1.65, 1e-4), 1.45))) * fgH;
            fogFactor = max(fogFactor, smoothstep(0.85, 1.0, fgT));
            float fgS = pow(max(dot(fgV, vec3(-0.5652, 0.6935, 0.3596)), 1e-4), 7.0);
            vec3 fgCol = uFogColor * mix(vec3(1.0), vec3(0.92, 0.97, 1.04), fgT)
                       + vec3(0.18, 0.13, 0.05) * fgS * fogFactor;
            return mix(color, fgCol, clamp(fogFactor, 0.0, 1.0));
        }
    """

    const val SKY_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        uniform mat4 uMVP;
        uniform vec3 uCamPos;
        out vec3 vRay;
        void main() {
            vRay = aPos;
            gl_Position = uMVP * vec4(aPos * 80.0 + uCamPos, 1.0);
        }
    """

    const val SKY_FRAG = """#version 300 es
        precision highp float;
        in vec3 vRay;
        uniform vec3 uLightDir;
        uniform vec3 uFogColor;
        uniform float uTime;
        out vec4 outColor;
        float skyH(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }
        float skyN(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            return mix(mix(skyH(i), skyH(i + vec2(1.0, 0.0)), f.x),
                       mix(skyH(i + vec2(0.0, 1.0)), skyH(i + vec2(1.0, 1.0)), f.x), f.y);
        }
        float skyFbm(vec2 p) {
            float s = 0.0;
            float a = 0.52;
            mat2 rot = mat2(0.8, 0.6, -0.6, 0.8);
            for (int i = 0; i < 4; i++) {
                s += a * skyN(p);
                p = rot * p * 2.04 + vec2(3.7, 1.9);
                a *= 0.50;
            }
            return s;
        }
        void main() {
            vec3 dir = normalize(vRay);
            vec3 sunDir = normalize(uLightDir);
            float h = clamp(dir.y, -0.2, 1.0);

            // Crisp Free Fire style open daytime blue sky gradient
            vec3 zenithCol = vec3(0.10, 0.42, 0.86);
            vec3 midSkyCol = vec3(0.28, 0.66, 0.96);
            vec3 horizonCol = uFogColor;
            vec3 skyCol = mix(horizonCol, midSkyCol, smoothstep(0.0, 0.28, max(h, 0.0)));
            skyCol = mix(skyCol, zenithCol, smoothstep(0.22, 0.88, max(h, 0.0)));

            // Warm sunward atmospheric scatter
            float sunDot = max(dot(dir, sunDir), 0.0);
            skyCol += vec3(0.32, 0.24, 0.12) * pow(sunDot, 5.0) * (1.0 - 0.55 * smoothstep(0.2, 0.85, max(h, 0.0)));

            // Midday Sun (Suraj) disc + bright corona
            float sunCore = smoothstep(0.9990, 0.99972, sunDot);
            float sunGlow = pow(sunDot, 160.0) * 0.72 + pow(sunDot, 22.0) * 0.20;
            skyCol += vec3(1.25, 1.15, 0.88) * sunCore + vec3(1.0, 0.90, 0.62) * sunGlow;

            // 2-layer sunlit procedural daytime clouds (Baadal)
            if (dir.y > 0.008) {
                float proj = 1.0 / (dir.y + 0.16);
                vec2 uv1 = dir.xz * proj * 1.15 + vec2(uTime * 0.0065, -uTime * 0.0038);
                vec2 uv2 = dir.xz * proj * 2.10 + vec2(-uTime * 0.0040, uTime * 0.0025);
                float cBase = skyFbm(uv1);
                float cDetail = skyFbm(uv2 + vec2(4.2, 7.1));
                float cloudDens = smoothstep(0.47, 0.79, cBase * 0.78 + cDetail * 0.26);
                float wisp = smoothstep(0.56, 0.84, skyFbm(dir.xz * proj * 0.65 - vec2(uTime * 0.0025, 1.4))) * 0.42;
                float totalCloud = clamp(cloudDens + wisp * (1.0 - cloudDens), 0.0, 1.0);
                totalCloud *= smoothstep(0.01, 0.18, dir.y);

                // Sunlit bright cloud crests & soft blue undersides
                float crest = smoothstep(0.42, 0.78, cDetail);
                vec3 cloudLit = mix(vec3(0.79, 0.88, 0.97), vec3(1.0, 0.995, 0.975), crest);
                cloudLit += vec3(0.24, 0.20, 0.11) * pow(sunDot, 7.0) * (1.0 - totalCloud * 0.45);
                skyCol = mix(skyCol, cloudLit, totalCloud * 0.92);
            }

            if (dir.y < 0.0) {
                skyCol = mix(skyCol, horizonCol * vec3(0.95, 0.97, 1.0), smoothstep(0.0, -0.15, dir.y));
            }
            outColor = vec4(skyCol, 1.0);
        }
    """

    const val UPGRADED_VERT = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNor;
        layout(location = 2) in vec3 aCol;
        layout(location = 3) in float aMat;
        layout(location = 4) in vec2 aUv;
        uniform mat4 uMVP;
        out vec3 vWorld;
        out vec3 vNor;
        out vec3 vCol;
        out float vMat;
        out vec2 vUv;
        void main() {
            vWorld = aPos; vNor = aNor; vCol = aCol; vMat = aMat; vUv = aUv;
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """

    const val UPGRADED_VERT_INST = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNor;
        layout(location = 2) in vec3 aCol;
        layout(location = 3) in float aMat;
        layout(location = 4) in vec2 aUv;
        layout(location = 5) in vec4 aInst;
        layout(location = 6) in float aScale;
        uniform mat4 uMVP;
        out vec3 vWorld;
        out vec3 vNor;
        out vec3 vCol;
        out float vMat;
        out vec2 vUv;
        vec3 turn(vec3 v, float a) {
            float c = cos(a); float s = sin(a);
            return vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c);
        }
        void main() {
            vec3 wp = turn(aPos * aScale, aInst.w) + aInst.xyz;
            vWorld = wp;
            vNor = turn(aNor, aInst.w);
            vCol = aCol;
            vMat = aMat;
            vUv = aUv * aScale;
            gl_Position = uMVP * vec4(wp, 1.0);
        }
    """

    /** Material-aware photographic triplanar + PBR shader upgrading raw WP monuments, brick/stone houses, bridges, pools, gold & trees */
    const val UPGRADED_WORLD_FRAG = """#version 300 es
        precision highp float;
        precision highp int;
        in vec3 vWorld;
        in vec3 vNor;
        in vec3 vCol;
        in float vMat;
        in vec2 vUv;
        uniform sampler2D uTexBrick;
        uniform sampler2D uTexCliff;
        uniform sampler2D uTexDirt;
        uniform sampler2D uTexShadow;
        uniform float uTime;
        $UP_SHARED_GLSL
        out vec4 outColor;
        vec3 triplanar(sampler2D t, vec3 n, float scale) {
            vec3 w = pow(max(abs(n) + vec3(0.001), vec3(1e-4)), vec3(3.0));
            w /= (w.x + w.y + w.z);
            return srgbSample(t, vWorld.zy / scale) * w.x
                 + srgbSample(t, vWorld.xz / scale) * w.y
                 + srgbSample(t, vWorld.xy / scale) * w.z;
        }
        void main() {
            vec3 n = normalize(vNor);
            vec3 viewDir = normalize(uCamPos - vWorld);
            vec3 baseLin = toLin(vCol);
            int id = int(vMat + 0.5);
            vec2 shadowUv = clamp((vWorld.xz - vec2(-1066.6667)) / 2133.3333, 0.001, 0.999);

            // Reflecting pool / Sarovar water inside monuments
            if (id == 3 || id == 35) {
                float r1 = cos(vWorld.x * 0.45 + uTime * 1.1) * 0.08 + cos(vWorld.z * 1.2 - uTime * 0.9) * 0.06;
                float r2 = sin(vWorld.z * 0.52 + uTime * 0.9) * 0.08;
                vec3 wn = normalize(vec3(r1, 1.0, r2));
                vec3 h = normalize(uLightDir + viewDir);
                float fres = pow(max(1.0 - max(dot(wn, viewDir), 0.0), 1e-4), 3.0);
                float spec = pow(max(dot(wn, h), 1e-4), 72.0) * 0.72;
                vec3 wc = mix(vec3(0.05, 0.34, 0.52), uFogColor * vec3(0.84, 0.94, 1.04), fres * 0.5) + vec3(spec);
                outColor = vec4(applyAtmosphereFog(toSrgb(wc), vWorld, uCamPos), 1.0);
                return;
            }

            vec3 albedo = baseLin;
            float roughPow = 24.0;
            float specAmt = 0.08;

            if (id == 1 || id == 5) { // Red sandstone / brick masonry
                vec3 bTex = triplanar(uTexBrick, n, 4.2);
                albedo = baseLin * mix(vec3(1.0), bTex * 1.85, 0.75);
            } else if (id == 7 || id == 10 || id == 11 || id == 15 || id == 16 || id == 26 || id == 31) {
                vec3 rTex = triplanar(uTexCliff, n, 6.0);
                albedo = mix(baseLin * mix(vec3(1.0), rTex * 1.85, 0.72), rTex, 0.25);
                specAmt = 0.14;
            } else if (id == 2 || id == 4 || id == 18 || id == 19) { // Marble / Jaipur sandstone / stucco
                vec3 sTex = triplanar(uTexCliff, n, 11.0);
                albedo = baseLin * mix(vec3(1.0), sTex * 1.55, 0.42);
                roughPow = 48.0;
                specAmt = (id == 18 || id == 4) ? 0.22 : 0.12;
            } else if (id == 6 || id == 28 || id == 30) { // Soil / thatch / footpath
                vec3 dTex = triplanar(uTexDirt, n, 7.0);
                albedo = mix(baseLin * mix(vec3(1.0), dTex * 1.85, 0.78), dTex, 0.32);
            } else if (id == 8 || id == 20 || id == 29) { // Bark & dark wood
                vec3 wTex = triplanar(uTexDirt, n, 3.2);
                albedo = baseLin * mix(vec3(1.0), wTex * 1.75, 0.65);
            } else if (id == 12 || id == 33) { // Polished gold domes
                roughPow = 54.0;
                specAmt = 0.65;
            } else if (id == 21 || id == 22 || id == 23 || id == 24 || id == 27) {
                // Soft foliage & blossom subsurface wrap in bright daylight
                float wrap = max(0.0, (dot(n, uLightDir) + 0.45) / 1.45);
                float hemi = 0.5 + 0.5 * n.y;
                vec3 leafLit = baseLin * (0.48 + 0.32 * hemi + 0.86 * wrap);
                outColor = vec4(applyAtmosphereFog(toSrgb(leafLit), vWorld, uCamPos), 1.0);
                return;
            }

            float sunVis = (id == 20) ? 1.0 : mix(1.0, texture(uTexShadow, shadowUv).r, 0.45);
            float ndl = max(dot(n, uLightDir), 0.08) * 0.78 + abs(dot(n, uLightDir)) * 0.22;
            float hemi = 0.5 + 0.5 * n.y;
            vec3 h = normalize(uLightDir + viewDir);
            float spec = pow(max(dot(n, h), 1e-4), roughPow) * specAmt * sunVis;
            vec3 goldBoost = (id == 12 || id == 33) ? albedo * spec * 1.6 : vec3(spec);
            vec3 lit = albedo * (0.46 + 0.28 * hemi + 0.90 * ndl * sunVis) + goldBoost;
            outColor = vec4(applyAtmosphereFog(toSrgb(lit), vWorld, uCamPos), 1.0);
        }
    """

    const val UPGRADED_ROAD_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNor;
        in vec3 vCol;
        in float vMat;
        in vec2 vUv;
        uniform sampler2D uTexRoad;
        uniform sampler2D uTexShadow;
        $UP_SHARED_GLSL
        out vec4 outColor;
        void main() {
            vec3 texNear = srgbSample(uTexRoad, vWorld.xz / 6.5);
            vec3 texAligned = srgbSample(uTexRoad, vec2(vUv.x * 1.6, (vWorld.x + vWorld.z) * 0.075));
            vec3 asp = mix(texNear, texAligned, 0.45) * vec3(0.58, 0.59, 0.61);
            float edgeL = 1.0 - smoothstep(0.04, 0.08, vUv.x);
            float edgeR = smoothstep(0.92, 0.96, vUv.x);
            float centerX = 1.0 - smoothstep(0.015, 0.04, abs(vUv.x - 0.5));
            float dash = step(0.42, fract(vUv.y * 0.5));
            float laneLine = clamp(edgeL + edgeR + centerX * dash, 0.0, 1.0);
            vec3 base = mix(asp, vec3(0.80, 0.78, 0.71), laneLine * 0.92);
            vec3 n = normalize(vNor);
            vec2 shadowUv = clamp((vWorld.xz - vec2(-1066.6667)) / 2133.3333, 0.001, 0.999);
            float sunVis = texture(uTexShadow, shadowUv).r;
            float ndl = max(dot(n, uLightDir), 0.35);
            vec3 lit = base * (0.50 + 0.80 * ndl * mix(0.28, 1.0, sunVis));
            outColor = vec4(applyAtmosphereFog(toSrgb(lit), vWorld, uCamPos), 1.0);
        }
    """

    const val UPGRADED_WATER_FRAG = """#version 300 es
        precision highp float;
        in vec3 vWorld;
        in vec3 vNor;
        in vec3 vCol;
        in float vMat;
        in vec2 vUv;
        uniform float uTime;
        uniform float uIsSea;
        $UP_SHARED_GLSL
        out vec4 outColor;
        float dwH(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }
        float dwN(vec2 p) {
            vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
            return mix(mix(dwH(i), dwH(i + vec2(1.0, 0.0)), f.x),
                       mix(dwH(i + vec2(0.0, 1.0)), dwH(i + vec2(1.0, 1.0)), f.x), f.y);
        }
        float dwFbm(vec2 p) {
            return 0.56 * dwN(p) + 0.30 * dwN(p * 2.13 + vec2(4.7, 1.9)) + 0.14 * dwN(p * 4.37 - vec2(2.3, 6.1));
        }
        void main() {
            vec2 q = vWorld.xz;
            float t = uTime;
            vec3 viewDir = normalize(uCamPos - vWorld);

            if (uIsSea > 0.5) {
                float depth = clamp(vCol.r, 0.0, 1.0);
                if (depth <= 0.0015) discard;
                float swell = dwFbm(q * 0.055 + vec2(t * 0.35, -t * 0.28));
                float chop = dwFbm(q * 0.24 - vec2(t * 0.68, t * 0.52));
                float coastalWave = 0.5 + 0.5 * sin(depth * 34.0 - t * 2.5 + swell * 4.2);
                float surfBand = smoothstep(0.005, 0.05, depth) * (1.0 - smoothstep(0.06, 0.24, depth));
                float seaFoam = surfBand * pow(max(coastalWave, 1e-4), 4.0) * (0.55 + 0.45 * chop)
                              + (1.0 - smoothstep(0.0, 0.035, depth)) * 0.55;

                // Subsurface ocean turbidity & murky sand-plume clouds near coast
                float siltNoise = dwFbm(q * 0.14 + vec2(-t * 0.18, t * 0.22));
                vec3 coastMudTurquoise = mix(vec3(0.16, 0.48, 0.48), vec3(0.11, 0.54, 0.62), siltNoise);
                vec3 midSea = vec3(0.035, 0.26, 0.44);
                vec3 deepSea = vec3(0.015, 0.12, 0.28);
                vec3 baseWater = mix(coastMudTurquoise, midSea, smoothstep(0.04, 0.28, depth));
                baseWater = mix(baseWater, deepSea, smoothstep(0.26, 0.85, depth));
                baseWater *= 0.88 + 0.24 * chop;

                float rx = cos(q.x * 0.24 + t * 1.45) * 0.10 + cos(q.y * 0.72 - t * 1.85) * 0.07;
                float rz = sin(q.y * 0.22 - t * 1.35) * 0.10 + sin(q.x * 0.78 + t * 1.65) * 0.07;
                vec3 n = normalize(vec3(rx, 1.0, rz));
                vec3 h = normalize(uLightDir + viewDir);
                float fres = pow(max(1.0 - max(dot(n, viewDir), 0.0), 1e-4), 3.4);
                float spec = pow(max(dot(n, h), 1e-4), 76.0) * 0.72;
                float sparkle = pow(max(dwN(q * 2.2 + vec2(t * 1.6, -t * 1.3)), 1e-4), 8.0) * 0.35;

                vec3 skyRefl = uFogColor * vec3(0.84, 0.94, 1.04);
                vec3 lit = mix(baseWater * (0.62 + 0.44 * max(dot(n, uLightDir), 0.0)), skyRefl, fres * 0.48)
                         + vec3(spec + sparkle) + vec3(0.88, 0.93, 0.96) * seaFoam * 0.75;
                vec3 srgb = applyAtmosphereFog(toSrgb(lit), vWorld, uCamPos);
                float alpha = mix(0.62, 0.93, smoothstep(0.0, 0.22, depth)) + seaFoam * 0.25;
                outColor = vec4(srgb, clamp(alpha, 0.55, 0.95));
                return;
            }

            // Crisp flowing sea-matched river & waterfall water
            float across = clamp(vUv.x, 0.0, 1.0);
            float rapid = clamp(vCol.r, 0.0, 1.0);
            float mouthFade = clamp(vCol.b, 0.0, 1.0);
            if (mouthFade < 0.01) discard;
            float flowDown = vUv.y * 1.65 - t * (2.05 + 1.45 * rapid);
            float wobble = (dwFbm(vec2(vUv.y * 1.2 - t * 0.45, across * 3.8)) - 0.5) * 0.06;
            float bankPos = clamp(across + wobble, 0.0, 1.0);
            float bankSin = sin(bankPos * 3.14159265);
            float edgeFeather = smoothstep(0.0, 0.09, bankSin) * mouthFade;
            if (edgeFeather < 0.01) discard;

            float swell = dwFbm(q * 0.065 + vec2(t * 0.40, -t * 0.30));
            float chop = dwFbm(vec2(across * 4.5, flowDown * 1.25));
            float chopFine = dwFbm(vec2(across * 9.5 + 1.9, flowDown * 2.15));

            vec3 shallowEdge = vec3(0.06, 0.38, 0.52);
            vec3 midRiver = vec3(0.032, 0.25, 0.44);
            vec3 deepRiver = vec3(0.015, 0.12, 0.28);
            vec3 riverBase = mix(shallowEdge, midRiver, smoothstep(0.08, 0.42, bankSin));
            riverBase = mix(riverBase, deepRiver, smoothstep(0.38, 0.85, bankSin));
            riverBase *= 0.90 + 0.22 * (chop * 0.65 + swell * 0.35);

            float rx = (chop - 0.5) * 0.26 + cos(across * 10.0 + flowDown * 2.8) * 0.08;
            float rz = (chopFine - 0.5) * 0.26 + sin(flowDown * 3.2 - across * 7.5) * 0.08;
            vec3 n = normalize(vec3(rx, 1.0, rz));

            vec3 halfVec = normalize(uLightDir + viewDir);
            float fresnel = pow(max(1.0 - max(dot(n, viewDir), 0.0), 1e-4), 3.2);
            float spec = pow(max(dot(n, halfVec), 1e-4), 76.0) * 0.78;
            float sparkle = pow(max(dwN(q * 2.0 + vec2(t * 1.7, -t * 1.5)), 1e-4), 8.0) * 0.32;
            float currentCrest = smoothstep(0.68, 0.90, chop * 0.55 + chopFine * 0.45) * (0.25 + 0.75 * bankSin);

            // Whitewater rapids only on waterfalls / steep cascades
            float rapidMask = smoothstep(0.16, 0.70, rapid);
            float mistCloud = dwFbm(vec2(across * 3.6, vUv.y * 1.3 - t * 2.6));
            float mistFoam = rapidMask * (0.38 + 0.62 * mistCloud);
            float whiteWater = clamp(currentCrest * 0.24 + mistFoam, 0.0, 0.88);

            vec3 skyRefl = uFogColor * vec3(0.84, 0.94, 1.04);
            vec3 litWater = mix(riverBase * (0.62 + 0.44 * max(dot(n, uLightDir), 0.0)), skyRefl, fresnel * 0.48)
                          + vec3(0.90, 0.95, 0.98) * whiteWater
                          + vec3(spec + sparkle);

            vec3 srgb = applyAtmosphereFog(toSrgb(litWater), vWorld, uCamPos);
            float depthAlpha = mix(0.58, 0.92, smoothstep(0.04, 0.65, bankSin));
            float alpha = clamp((depthAlpha + mistFoam * 0.22) * edgeFeather, 0.0, 0.95);
            outColor = vec4(srgb, alpha);
        }
    """

    fun link(vertSrc: String, fragSrc: String): Int {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            return 0
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, vs)
        GLES30.glAttachShader(p, fs)
        GLES30.glLinkProgram(p)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (ok[0] == 0) {
            Log.e("Ktv3Shaders", "Link error: ${GLES30.glGetProgramInfoLog(p)}")
            GLES30.glDeleteProgram(p)
            return 0
        }
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            Log.e("Ktv3Shaders", "Compile error: ${GLES30.glGetShaderInfoLog(s)}")
            GLES30.glDeleteShader(s)
            return 0
        }
        return s
    }
}


// ---- Ktv3Renderer ----


private class V3GpuMesh(
    val vao: Int,
    val indexCount: Int
) {
    fun draw() {
        if (indexCount <= 0) return
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
    }
}

private class V3GpuInstanced(s: V3InstancedSet) {
    private val count = s.template.idx.n
    private val instances = s.count
    private val vao: Int

    init {
        val names = IntArray(4)
        GLES30.glGenVertexArrays(1, names, 0)
        GLES30.glGenBuffers(3, names, 1)
        vao = names[0]
        if (count > 0 && instances > 0) {
            GLES30.glBindVertexArray(vao)
            uploadV3VertsAndIdx(names[1], names[2], s.template)
            val fb = ByteBuffer.allocateDirect(s.inst.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            fb.put(s.inst).position(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, names[3])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, s.inst.size * 4, fb, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(5)
            GLES30.glVertexAttribPointer(5, 4, GLES30.GL_FLOAT, false, 20, 0)
            GLES30.glVertexAttribDivisor(5, 1)
            GLES30.glEnableVertexAttribArray(6)
            GLES30.glVertexAttribPointer(6, 1, GLES30.GL_FLOAT, false, 20, 16)
            GLES30.glVertexAttribDivisor(6, 1)
            GLES30.glBindVertexArray(0)
        }
    }

    fun draw() {
        if (count <= 0 || instances <= 0) return
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, 0, instances)
    }
}

private class V3GpuInstancedDynamic(b: V3Batch, capacity: Int) {
    private val count = b.idx.n
    private val names = IntArray(4)
    private var instances = 0
    private val staging = ByteBuffer.allocateDirect(max(1, capacity) * 20).order(ByteOrder.nativeOrder()).asFloatBuffer()

    init {
        GLES30.glGenVertexArrays(1, names, 0)
        GLES30.glGenBuffers(3, names, 1)
        GLES30.glBindVertexArray(names[0])
        uploadV3VertsAndIdx(names[1], names[2], b)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, names[3])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, max(1, capacity) * 20, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glEnableVertexAttribArray(5)
        GLES30.glVertexAttribPointer(5, 4, GLES30.GL_FLOAT, false, 20, 0)
        GLES30.glVertexAttribDivisor(5, 1)
        GLES30.glEnableVertexAttribArray(6)
        GLES30.glVertexAttribPointer(6, 1, GLES30.GL_FLOAT, false, 20, 16)
        GLES30.glVertexAttribDivisor(6, 1)
        GLES30.glBindVertexArray(0)
    }

    fun upload(src: FloatArray, n: Int) {
        instances = n
        if (n <= 0) return
        staging.clear()
        staging.put(src, 0, n * 5)
        staging.flip()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, names[3])
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, n * 20, staging)
    }

    fun draw() {
        if (instances <= 0 || count <= 0) return
        GLES30.glBindVertexArray(names[0])
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, 0, instances)
    }
}

private class V3TreeLod(private val set: V3TreeBatchSet) {
    companion object {
        const val FULL_RADIUS = 450f
        val MAX_FULL = intArrayOf(40, 40, 8)
    }

    private val maxFull = MAX_FULL[set.kind]
    private val full = V3GpuInstancedDynamic(set.full, set.count)
    private val far = V3GpuInstancedDynamic(set.far, set.count)
    private val d2 = FloatArray(set.count)
    private val ordered = FloatArray(set.count)
    private val fullInst = FloatArray(set.count * 5)
    private val farInst = FloatArray(set.count * 5)

    fun update(ex: Float, ez: Float) {
        val n = set.count
        val inst = set.inst
        val r2 = FULL_RADIUS * FULL_RADIUS
        for (i in 0 until n) {
            val dx = inst[i * 5] - ex
            val dz = inst[i * 5 + 2] - ez
            d2[i] = dx * dx + dz * dz
            ordered[i] = if (d2[i] < r2) d2[i] else Float.MAX_VALUE
        }
        ordered.sort()
        val limit = if (maxFull < n) ordered[maxFull - 1] else Float.MAX_VALUE
        var nf = 0; var nr = 0
        for (i in 0 until n) {
            if (d2[i] < r2 && d2[i] <= limit && nf < maxFull) {
                for (q in 0 until 5) fullInst[nf * 5 + q] = inst[i * 5 + q]
                nf++
            } else {
                for (q in 0 until 5) farInst[nr * 5 + q] = inst[i * 5 + q]
                nr++
            }
        }
        full.upload(fullInst, nf)
        far.upload(farInst, nr)
    }

    fun draw() {
        full.draw()
        far.draw()
    }
}

private fun uploadV3VertsAndIdx(vbo: Int, ebo: Int, b: V3Batch) {
    val vb = ByteBuffer.allocateDirect(b.verts.n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    vb.put(b.verts.a, 0, b.verts.n).position(0)
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
    GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, b.verts.n * 4, vb, GLES30.GL_STATIC_DRAW)
    GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, KTV3_STRIDE, 0)
    GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, KTV3_STRIDE, 12)
    GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, KTV3_STRIDE, 24)
    GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, KTV3_STRIDE, 36)
    GLES30.glEnableVertexAttribArray(4); GLES30.glVertexAttribPointer(4, 2, GLES30.GL_FLOAT, false, KTV3_STRIDE, 40)

    val ib = ByteBuffer.allocateDirect(b.idx.n * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
    ib.put(b.idx.a, 0, b.idx.n).position(0)
    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
    GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, b.idx.n * 4, ib, GLES30.GL_STATIC_DRAW)
}

private fun uploadV3Batch(b: V3Batch?): V3GpuMesh {
    if (b == null || b.idx.n <= 0) return V3GpuMesh(0, 0)
    val names = IntArray(3)
    GLES30.glGenVertexArrays(1, names, 0)
    GLES30.glGenBuffers(2, names, 1)
    GLES30.glBindVertexArray(names[0])
    uploadV3VertsAndIdx(names[1], names[2], b)
    GLES30.glBindVertexArray(0)
    return V3GpuMesh(names[0], b.idx.n)
}

private fun uploadTerrain15(verts: FloatArray?, idx: IntArray?): V3GpuMesh {
    if (verts == null || idx == null || idx.isEmpty()) return V3GpuMesh(0, 0)
    val names = IntArray(3)
    GLES30.glGenVertexArrays(1, names, 0)
    GLES30.glGenBuffers(2, names, 1)
    GLES30.glBindVertexArray(names[0])

    val vb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    vb.put(verts).position(0)
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, names[1])
    GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vb, GLES30.GL_STATIC_DRAW)

    val stride = IndiaShaders.STRIDE_TERRAIN
    GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
    GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 12)
    GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 24)
    GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, stride, 36)
    GLES30.glEnableVertexAttribArray(4); GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, stride, 52)
    GLES30.glEnableVertexAttribArray(5); GLES30.glVertexAttribPointer(5, 1, GLES30.GL_FLOAT, false, stride, 56)

    val ib = ByteBuffer.allocateDirect(idx.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
    ib.put(idx).position(0)
    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, names[2])
    GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idx.size * 4, ib, GLES30.GL_STATIC_DRAW)
    GLES30.glBindVertexArray(0)
    return V3GpuMesh(names[0], idx.size)
}

private fun uploadSkySphere(stacks: Int = 18, slices: Int = 32): V3GpuMesh {
    val vCount = (stacks + 1) * (slices + 1)
    val verts = FloatArray(vCount * 3)
    var vp = 0
    for (i in 0..stacks) {
        val phi = Math.PI * i / stacks
        val y = cos(phi).toFloat()
        val r = sin(phi).toFloat()
        for (j in 0..slices) {
            val theta = 2.0 * Math.PI * j / slices
            verts[vp++] = (r * cos(theta)).toFloat()
            verts[vp++] = y
            verts[vp++] = (r * sin(theta)).toFloat()
        }
    }
    val idx = IntArray(stacks * slices * 6)
    var ip = 0
    for (i in 0 until stacks) {
        for (j in 0 until slices) {
            val a = i * (slices + 1) + j
            val b = a + slices + 1
            idx[ip++] = a; idx[ip++] = b; idx[ip++] = a + 1
            idx[ip++] = b; idx[ip++] = b + 1; idx[ip++] = a + 1
        }
    }
    val names = IntArray(3)
    GLES30.glGenVertexArrays(1, names, 0)
    GLES30.glGenBuffers(2, names, 1)
    GLES30.glBindVertexArray(names[0])
    val vb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    vb.put(verts).position(0)
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, names[1])
    GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vb, GLES30.GL_STATIC_DRAW)
    GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
    val ib = ByteBuffer.allocateDirect(idx.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
    ib.put(idx).position(0)
    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, names[2])
    GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idx.size * 4, ib, GLES30.GL_STATIC_DRAW)
    GLES30.glBindVertexArray(0)
    return V3GpuMesh(names[0], idx.size)
}

private class V3ProgLocs(val prog: Int) {
    val uMVP = if (prog != 0) GLES30.glGetUniformLocation(prog, "uMVP") else -1
    val uLight = if (prog != 0) GLES30.glGetUniformLocation(prog, "uLight") else -1
    val uTime = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTime") else -1
    val uIsSea = if (prog != 0) GLES30.glGetUniformLocation(prog, "uIsSea") else -1
    val uCamPos = if (prog != 0) GLES30.glGetUniformLocation(prog, "uCamPos") else -1
    val uLightDir = if (prog != 0) GLES30.glGetUniformLocation(prog, "uLightDir") else -1
    val uFogColor = if (prog != 0) GLES30.glGetUniformLocation(prog, "uFogColor") else -1
    val uFogNear = if (prog != 0) GLES30.glGetUniformLocation(prog, "uFogNear") else -1
    val uFogFar = if (prog != 0) GLES30.glGetUniformLocation(prog, "uFogFar") else -1
    val uFogEnabled = if (prog != 0) GLES30.glGetUniformLocation(prog, "uFogEnabled") else -1
    val uTexRoad = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexRoad") else -1
    val uTexBrick = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexBrick") else -1
    val uTexCliff = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexCliff") else -1
    val uTexDirt = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexDirt") else -1
    val uTexGrass = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexGrass") else -1
    val uTexSoil = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexSoil") else -1
    val uTexSnow = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexSnow") else -1
    val uTexBeach = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexBeach") else -1
    val uTexRocky = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexRocky") else -1
    val uTexMask = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexMask") else -1
    val uTexShadow = if (prog != 0) GLES30.glGetUniformLocation(prog, "uTexShadow") else -1
}

class Ktv3Renderer(
    private val context: Context,
    private val parts: V3SceneParts
) : GLSurfaceView.Renderer {
    @Volatile private var yaw = 0f
    @Volatile private var pitch = 0.85f
    @Volatile private var dist = 1650f
    @Volatile private var targetX = 0f
    @Volatile private var targetZ = 0f

    private var aspect = 1f
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val mvp = FloatArray(16)

    private var rawLoc: V3ProgLocs? = null
    private var rawInstLoc: V3ProgLocs? = null
    private var skyLoc: V3ProgLocs? = null
    private var skyMesh = V3GpuMesh(0, 0)
    private var upTerrainLoc: V3ProgLocs? = null
    private var upWorldLoc: V3ProgLocs? = null
    private var upWorldInstLoc: V3ProgLocs? = null
    private var upRoadLoc: V3ProgLocs? = null
    private var upWaterLoc: V3ProgLocs? = null
    private var textures = IntArray(11)

    private lateinit var terrainMesh: V3GpuMesh
    private lateinit var seaMesh: V3GpuMesh
    private lateinit var waterMesh: V3GpuMesh
    private lateinit var roadMesh: V3GpuMesh
    private lateinit var embankMesh: V3GpuMesh
    private lateinit var bridgeMesh: V3GpuMesh
    private lateinit var pathMesh: V3GpuMesh
    private lateinit var worldMesh: V3GpuMesh
    private val instanced = ArrayList<V3GpuInstanced>()
    private val trees = ArrayList<V3TreeLod>()

    private val lightDir = run {
        val lx = -55f; val ly = 67.5f; val lz = 35f
        val l = sqrt(lx * lx + ly * ly + lz * lz)
        floatArrayOf(lx / l, ly / l, lz / l)
    }
    private var lastNs = 0L
    private var elapsedSec = 0f

    fun rotate(dx: Float, dy: Float) {
        yaw -= dx * 0.008f
        pitch = (pitch + dy * 0.005f).coerceIn(0.12f, 1.45f)
    }

    fun pan(dxNorm: Float, dyNorm: Float) {
        val s = dist * 0.85f
        val cs = cos(yaw); val sn = sin(yaw)
        targetX = (targetX - dxNorm * s * cs - dyNorm * s * sn).coerceIn(-1200f, 1200f)
        targetZ = (targetZ + dxNorm * s * sn - dyNorm * s * cs).coerceIn(-1200f, 1200f)
    }

    fun zoom(factor: Float) {
        dist = (dist * factor).coerceIn(60f, 5200f)
    }

    fun reset() {
        yaw = 0f
        pitch = 0.85f
        dist = 1650f
        targetX = 0f
        targetZ = 0f
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.58f, 0.82f, 0.99f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        if (parts.upgradedRealistic) {
            skyLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.SKY_VERT, Ktv3Shaders.SKY_FRAG))
            skyMesh = uploadSkySphere()
            upTerrainLoc = V3ProgLocs(Ktv3Shaders.link(IndiaShaders.TERRAIN_VERT, IndiaShaders.TERRAIN_FRAG))
            upWorldLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.UPGRADED_VERT, Ktv3Shaders.UPGRADED_WORLD_FRAG))
            upWorldInstLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.UPGRADED_VERT_INST, Ktv3Shaders.UPGRADED_WORLD_FRAG))
            upRoadLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.UPGRADED_VERT, Ktv3Shaders.UPGRADED_ROAD_FRAG))
            upWaterLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.UPGRADED_VERT, Ktv3Shaders.UPGRADED_WATER_FRAG))
            loadTextures()
            terrainMesh = uploadTerrain15(parts.upgradedTerrainVerts, parts.upgradedTerrainIdx)
            seaMesh = uploadV3Batch(parts.sea)
        } else {
            rawLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.RAW_VERT, Ktv3Shaders.RAW_FRAG))
            rawInstLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.RAW_VERT_INST, Ktv3Shaders.RAW_FRAG))
            terrainMesh = uploadV3Batch(parts.rawTerrain)
            seaMesh = V3GpuMesh(0, 0)
        }

        waterMesh = uploadV3Batch(parts.water)
        roadMesh = uploadV3Batch(parts.roads)
        embankMesh = uploadV3Batch(parts.embank)
        bridgeMesh = uploadV3Batch(parts.bridges)
        pathMesh = uploadV3Batch(parts.paths)
        worldMesh = uploadV3Batch(parts.world)

        instanced.clear()
        for (s in parts.instanced) instanced.add(V3GpuInstanced(s))
        trees.clear()
        for (tr in parts.trees) trees.add(V3TreeLod(tr))
        lastNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, max(1, width), max(1, height))
        aspect = width.toFloat() / max(1, height).toFloat()
        Matrix.perspectiveM(proj, 0, 52f, aspect, 5f, 12000f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        elapsedSec = (elapsedSec + ((now - lastNs).toFloat() / 1e9f).coerceIn(0.001f, 0.08f)) % 10000f
        lastNs = now

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        val p = pitch; val y = yaw; val d = dist
        val ex = targetX + d * cos(p) * sin(y)
        val ey = d * sin(p)
        val ez = targetZ + d * cos(p) * cos(y)
        Matrix.setLookAtM(view, 0, ex, ey, ez, targetX, 0f, targetZ, 0f, 1f, 0f)
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)

        if (!parts.upgradedRealistic) {
            drawRaw(ex, ez)
        } else {
            drawUpgraded(ex, ey, ez, d)
        }
    }

    private fun drawRaw(ex: Float, ez: Float) {
        rawLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform3f(loc.uLight, 0.45f, 0.8f, 0.4f)
            terrainMesh.draw(); waterMesh.draw(); roadMesh.draw(); embankMesh.draw()
            bridgeMesh.draw(); pathMesh.draw(); worldMesh.draw()
        }
        rawInstLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform3f(loc.uLight, 0.45f, 0.8f, 0.4f)
            for (g in instanced) g.draw()
            for (tr in trees) { tr.update(ex, ez); tr.draw() }
        }
    }

    private fun drawUpgraded(ex: Float, ey: Float, ez: Float, d: Float) {
        val fogNear = max(560f, d * 1.25f)
        val fogFar = max(2500f, d * 2.55f)

        skyLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(false)
            GLES30.glUseProgram(loc.prog)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform3f(loc.uCamPos, ex, ey, ez)
            GLES30.glUniform3fv(loc.uLightDir, 1, lightDir, 0)
            GLES30.glUniform3f(loc.uFogColor, 0.58f, 0.82f, 0.99f)
            GLES30.glUniform1f(loc.uTime, elapsedSec)
            skyMesh.draw()
            GLES30.glDepthMask(true)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        }

        upTerrainLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            for (i in 0..6) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
            }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE7); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[8])
            GLES30.glActiveTexture(GLES30.GL_TEXTURE8); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[9])
            GLES30.glActiveTexture(GLES30.GL_TEXTURE9); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[7])
            GLES30.glActiveTexture(GLES30.GL_TEXTURE10); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[10])
            GLES30.glUniform1i(loc.uTexGrass, 0); GLES30.glUniform1i(loc.uTexSoil, 1)
            GLES30.glUniform1i(loc.uTexSnow, 2); GLES30.glUniform1i(loc.uTexBrick, 3)
            GLES30.glUniform1i(loc.uTexBeach, 4); GLES30.glUniform1i(loc.uTexRocky, 5)
            GLES30.glUniform1i(loc.uTexCliff, 6); GLES30.glUniform1i(loc.uTexDirt, 7)
            GLES30.glUniform1i(loc.uTexMask, 8); GLES30.glUniform1i(loc.uTexRoad, 9)
            GLES30.glUniform1i(loc.uTexShadow, 10)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            terrainMesh.draw()
        }

        upWorldLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            bindWorldTextures(loc)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform1f(loc.uTime, elapsedSec)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            embankMesh.draw(); bridgeMesh.draw(); pathMesh.draw(); worldMesh.draw()
        }

        upRoadLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[7])
            GLES30.glUniform1i(loc.uTexRoad, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[10])
            GLES30.glUniform1i(loc.uTexShadow, 1)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            roadMesh.draw()
        }

        upWorldInstLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            bindWorldTextures(loc)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform1f(loc.uTime, elapsedSec)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            for (g in instanced) g.draw()
            for (tr in trees) { tr.update(ex, ez); tr.draw() }
        }

        upWaterLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            GLES30.glUseProgram(loc.prog)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform1f(loc.uTime, elapsedSec)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            GLES30.glUniform1f(loc.uIsSea, 1f); seaMesh.draw()
            GLES30.glUniform1f(loc.uIsSea, 0f); waterMesh.draw()
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    private fun bindWorldTextures(loc: V3ProgLocs) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[3]); GLES30.glUniform1i(loc.uTexBrick, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[6]); GLES30.glUniform1i(loc.uTexCliff, 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[8]); GLES30.glUniform1i(loc.uTexDirt, 2)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[10]); GLES30.glUniform1i(loc.uTexShadow, 3)
    }

    private fun setShared(loc: V3ProgLocs, ex: Float, ey: Float, ez: Float, fogNear: Float, fogFar: Float) {
        GLES30.glUniform3f(loc.uCamPos, ex, ey, ez)
        GLES30.glUniform3fv(loc.uLightDir, 1, lightDir, 0)
        GLES30.glUniform3f(loc.uFogColor, 0.58f, 0.82f, 0.99f)
        GLES30.glUniform1f(loc.uFogNear, fogNear)
        GLES30.glUniform1f(loc.uFogFar, fogFar)
        GLES30.glUniform1f(loc.uFogEnabled, 1f)
    }

    private fun loadTextures() {
        val names = arrayOf(
            "textures/india/tex_grass.jpg", "textures/india/tex_rajasthan_sand.jpg", "textures/india/tex_snow.jpg",
            "textures/india/tex_brick.jpg", "textures/india/tex_coastal_sand.jpg", "textures/india/tex_rocky_grass.jpg",
            "textures/india/tex_cliff_rock.jpg", "textures/india/tex_asphalt.jpg", "textures/india/tex_dirt_path.jpg"
        )
        GLES30.glGenTextures(textures.size, textures, 0)
        for (i in names.indices) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_MIRRORED_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_MIRRORED_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            context.assets.open(names[i]).use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                bmp.recycle()
            }
        }
        val maskBmp = Ktv3Upgrades.buildWorldMaskBitmap(parts)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[9])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, maskBmp, 0)
        maskBmp.recycle()

        val shadowBmp = Ktv3Upgrades.buildWorldShadowBitmap(parts)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[10])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, shadowBmp, 0)
        shadowBmp.recycle()
    }
}

/**
 * Integrates the upgraded KT3 realistic India world renderer inside GameRenderer's EGL context.
 */
class Ktv3GpuWorld(
    private val context: Context,
    private val parts: V3SceneParts
) {
    private var skyLoc: V3ProgLocs? = null
    private var skyMesh = V3GpuMesh(0, 0)
    private var upTerrainLoc: V3ProgLocs? = null
    private var upWorldLoc: V3ProgLocs? = null
    private var upWorldInstLoc: V3ProgLocs? = null
    private var upRoadLoc: V3ProgLocs? = null
    private var upWaterLoc: V3ProgLocs? = null
    private val textures = IntArray(11)
    val shadowTexId: Int get() = textures[10]

    private var terrainMesh = V3GpuMesh(0, 0)
    private var seaMesh = V3GpuMesh(0, 0)
    private var waterMesh = V3GpuMesh(0, 0)
    private var roadMesh = V3GpuMesh(0, 0)
    private var embankMesh = V3GpuMesh(0, 0)
    private var bridgeMesh = V3GpuMesh(0, 0)
    private var pathMesh = V3GpuMesh(0, 0)
    private var worldMesh = V3GpuMesh(0, 0)
    private val instanced = ArrayList<V3GpuInstanced>()
    private val trees = ArrayList<V3TreeLod>()
    private val sacredLandmarks = SacredLandmarks(context)

    private val lightDir = run {
        val lx = -55f; val ly = 67.5f; val lz = 35f
        val l = sqrt(lx * lx + ly * ly + lz * lz)
        floatArrayOf(lx / l, ly / l, lz / l)
    }

    fun init() {
        skyLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.SKY_VERT, Ktv3Shaders.SKY_FRAG))
        skyMesh = uploadSkySphere()
        upTerrainLoc = V3ProgLocs(Ktv3Shaders.link(IndiaShaders.TERRAIN_VERT, IndiaShaders.TERRAIN_FRAG))
        upWorldLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.UPGRADED_VERT, Ktv3Shaders.UPGRADED_WORLD_FRAG))
        upWorldInstLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.UPGRADED_VERT_INST, Ktv3Shaders.UPGRADED_WORLD_FRAG))
        upRoadLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.UPGRADED_VERT, Ktv3Shaders.UPGRADED_ROAD_FRAG))
        upWaterLoc = V3ProgLocs(Ktv3Shaders.link(Ktv3Shaders.UPGRADED_VERT, Ktv3Shaders.UPGRADED_WATER_FRAG))
        loadTextures()

        terrainMesh = uploadTerrain15(parts.upgradedTerrainVerts, parts.upgradedTerrainIdx)
        seaMesh = uploadV3Batch(parts.sea)
        waterMesh = uploadV3Batch(parts.water)
        roadMesh = uploadV3Batch(parts.roads)
        embankMesh = uploadV3Batch(parts.embank)
        bridgeMesh = uploadV3Batch(parts.bridges)
        pathMesh = uploadV3Batch(parts.paths)
        worldMesh = uploadV3Batch(parts.world)

        instanced.clear()
        for (s in parts.instanced) instanced.add(V3GpuInstanced(s))
        trees.clear()
        for (tr in parts.trees) trees.add(V3TreeLod(tr))
        sacredLandmarks.init(parts.terrainData)
        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    fun drawOpaque(mvp: FloatArray, ex: Float, ey: Float, ez: Float, elapsedSec: Float, fogK: Float) {
        val fogNear = 420f * fogK
        val fogFar = 2350f * fogK
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        skyLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(false)
            GLES30.glUseProgram(loc.prog)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform3f(loc.uCamPos, ex, ey, ez)
            GLES30.glUniform3fv(loc.uLightDir, 1, lightDir, 0)
            GLES30.glUniform3f(loc.uFogColor, 0.58f, 0.82f, 0.99f)
            GLES30.glUniform1f(loc.uTime, elapsedSec)
            skyMesh.draw()
            GLES30.glDepthMask(true)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        }

        upTerrainLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            for (i in 0..6) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
            }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE7); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[8])
            GLES30.glActiveTexture(GLES30.GL_TEXTURE8); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[9])
            GLES30.glActiveTexture(GLES30.GL_TEXTURE9); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[7])
            GLES30.glActiveTexture(GLES30.GL_TEXTURE10); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[10])
            GLES30.glUniform1i(loc.uTexGrass, 0); GLES30.glUniform1i(loc.uTexSoil, 1)
            GLES30.glUniform1i(loc.uTexSnow, 2); GLES30.glUniform1i(loc.uTexBrick, 3)
            GLES30.glUniform1i(loc.uTexBeach, 4); GLES30.glUniform1i(loc.uTexRocky, 5)
            GLES30.glUniform1i(loc.uTexCliff, 6); GLES30.glUniform1i(loc.uTexDirt, 7)
            GLES30.glUniform1i(loc.uTexMask, 8); GLES30.glUniform1i(loc.uTexRoad, 9)
            GLES30.glUniform1i(loc.uTexShadow, 10)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            terrainMesh.draw()
        }

        upWorldLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            bindWorldTextures(loc)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform1f(loc.uTime, elapsedSec)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            embankMesh.draw(); bridgeMesh.draw(); pathMesh.draw(); worldMesh.draw()
        }

        upRoadLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[7])
            GLES30.glUniform1i(loc.uTexRoad, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[10])
            GLES30.glUniform1i(loc.uTexShadow, 1)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            roadMesh.draw()
        }

        upWorldInstLoc?.takeIf { it.prog != 0 }?.let { loc ->
            GLES30.glUseProgram(loc.prog)
            bindWorldTextures(loc)
            GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
            GLES30.glUniform1f(loc.uTime, elapsedSec)
            setShared(loc, ex, ey, ez, fogNear, fogFar)
            for (g in instanced) g.draw()
            for (tr in trees) { tr.update(ex, ez); tr.draw() }
        }

        sacredLandmarks.draw(mvp, ex, ey, ez, fogK)

        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    fun drawWater(mvp: FloatArray, ex: Float, ey: Float, ez: Float, elapsedSec: Float, fogK: Float) {
        val loc = upWaterLoc?.takeIf { it.prog != 0 } ?: return
        val fogNear = 420f * fogK
        val fogFar = 2350f * fogK
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(loc.prog)
        GLES30.glUniformMatrix4fv(loc.uMVP, 1, false, mvp, 0)
        GLES30.glUniform1f(loc.uTime, elapsedSec)
        setShared(loc, ex, ey, ez, fogNear, fogFar)
        GLES30.glUniform1f(loc.uIsSea, 1f); seaMesh.draw()
        GLES30.glUniform1f(loc.uIsSea, 0f); waterMesh.draw()
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    private fun bindWorldTextures(loc: V3ProgLocs) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[3]); GLES30.glUniform1i(loc.uTexBrick, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[6]); GLES30.glUniform1i(loc.uTexCliff, 1)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[8]); GLES30.glUniform1i(loc.uTexDirt, 2)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[10]); GLES30.glUniform1i(loc.uTexShadow, 3)
    }

    private fun setShared(loc: V3ProgLocs, ex: Float, ey: Float, ez: Float, fogNear: Float, fogFar: Float) {
        GLES30.glUniform3f(loc.uCamPos, ex, ey, ez)
        GLES30.glUniform3fv(loc.uLightDir, 1, lightDir, 0)
        GLES30.glUniform3f(loc.uFogColor, 0.58f, 0.82f, 0.99f)
        GLES30.glUniform1f(loc.uFogNear, fogNear)
        GLES30.glUniform1f(loc.uFogFar, fogFar)
        GLES30.glUniform1f(loc.uFogEnabled, 1f)
    }

    private fun loadTextures() {
        val names = arrayOf(
            "textures/india/tex_grass.jpg", "textures/india/tex_rajasthan_sand.jpg", "textures/india/tex_snow.jpg",
            "textures/india/tex_brick.jpg", "textures/india/tex_coastal_sand.jpg", "textures/india/tex_rocky_grass.jpg",
            "textures/india/tex_cliff_rock.jpg", "textures/india/tex_asphalt.jpg", "textures/india/tex_dirt_path.jpg"
        )
        GLES30.glGenTextures(textures.size, textures, 0)
        for (i in names.indices) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_MIRRORED_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_MIRRORED_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            context.assets.open(names[i]).use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                bmp.recycle()
            }
        }
        val maskBmp = Ktv3Upgrades.buildWorldMaskBitmap(parts)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[9])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, maskBmp, 0)
        maskBmp.recycle()

        val shadowBmp = Ktv3Upgrades.buildWorldShadowBitmap(parts)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[10])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, shadowBmp, 0)
        shadowBmp.recycle()
    }
}
