package com.dustline.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Sigmex India: Battle Royale", appName)
    val ai = context.packageManager.getApplicationInfo(context.packageName, android.content.pm.PackageManager.GET_META_DATA)
    assertEquals("ca-app-pub-7233890075921654~8326885339", ai.metaData.getString("com.google.android.gms.ads.APPLICATION_ID"))
    val pi = context.packageManager.getPackageInfo(context.packageName, 0)
    @Suppress("DEPRECATION")
    assertEquals(5, pi.versionCode)
    assertEquals("3.1.1", pi.versionName)
    assertEquals(true, Prefs.thirdPerson)
    val bank = CharacterAnimationLibrary.loadBank(context)
    assertEquals(11, bank.size)

    val ramBytes = context.assets.open("models/landmarks/ram.lmb").use { it.readBytes() }
    val ramBb = java.nio.ByteBuffer.wrap(ramBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    assertEquals(0x4C4D4231, ramBb.int)
    val flags = ramBb.int
    val nv = ramBb.int
    val ni = ramBb.int
    assertEquals(1, flags)
    org.junit.Assert.assertTrue("ram.lmb nv=$nv must fit 16-bit indices", nv in 1..65535)
    assertEquals(0, ni % 3)
    assertEquals(16 + nv * 44 + ni * 2, ramBytes.size)
    context.assets.open("models/landmarks/ram_tex.jpg").use {
      org.junit.Assert.assertTrue(it.readBytes().size > 100_000)
    }
  }

  @Test
  fun `all character glbs preserve normal human scale with root scale`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    for (id in Characters.IDS) {
      val raw = context.assets.open("models/characters/$id.glb").use { it.readBytes() }
      val bb = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN)
      val jsonLen = bb.getInt(12)
      val g = org.json.JSONObject(String(raw, 20, jsonLen, Charsets.UTF_8))
      val binStart = 20 + jsonLen + 8
      val nodes = g.getJSONArray("nodes")
      val nCount = nodes.length()
      val parents = IntArray(nCount) { -1 }
      val matT = Array(nCount) { floatArrayOf(0f, 0f, 0f) }
      val matR = Array(nCount) { floatArrayOf(0f, 0f, 0f, 1f) }
      val matS = Array(nCount) { floatArrayOf(1f, 1f, 1f) }
      for (i in 0 until nCount) {
        val nd = nodes.getJSONObject(i)
        nd.optJSONArray("translation")?.let { for (k in 0..2) matT[i][k] = it.getDouble(k).toFloat() }
        nd.optJSONArray("rotation")?.let { for (k in 0..3) matR[i][k] = it.getDouble(k).toFloat() }
        nd.optJSONArray("scale")?.let { for (k in 0..2) matS[i][k] = it.getDouble(k).toFloat() }
        nd.optJSONArray("children")?.let { ch -> for (k in 0 until ch.length()) parents[ch.getInt(k)] = i }
      }
      val world = Array(nCount) { FloatArray(16) }
      val computed = BooleanArray(nCount)
      fun trs(t: FloatArray, r: FloatArray, s: FloatArray): FloatArray {
        val x = r[0]; val y = r[1]; val z = r[2]; val w = r[3]
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z
        return floatArrayOf(
          (1f - 2f * (yy + zz)) * s[0], 2f * (xy + wz) * s[0], 2f * (xz - wy) * s[0], 0f,
          2f * (xy - wz) * s[1], (1f - 2f * (xx + zz)) * s[1], 2f * (yz + wx) * s[1], 0f,
          2f * (xz + wy) * s[2], 2f * (yz - wx) * s[2], (1f - 2f * (xx + yy)) * s[2], 0f,
          t[0], t[1], t[2], 1f
        )
      }
      fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(16)
        for (c in 0..3) for (r in 0..3) {
          o[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3]
        }
        return o
      }
      fun getW(i: Int): FloatArray {
        if (computed[i]) return world[i]
        val lm = trs(matT[i], matR[i], matS[i])
        world[i] = if (parents[i] >= 0) mul(getW(parents[i]), lm) else lm
        computed[i] = true
        return world[i]
      }
      val skins = g.optJSONArray("skins")
      if (skins != null && skins.length() > 0) {
        val sk = skins.getJSONObject(0)
        val joint0 = sk.getJSONArray("joints").getInt(0)
        val acc = g.getJSONArray("accessors").getJSONObject(sk.getInt("inverseBindMatrices"))
        val bv = g.getJSONArray("bufferViews").getJSONObject(acc.getInt("bufferView"))
        val off = binStart + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val ibm0 = FloatArray(16) { bb.getFloat(off + it * 4) }
        val sm = mul(getW(joint0), ibm0)
        val sx = kotlin.math.sqrt(sm[0] * sm[0] + sm[1] * sm[1] + sm[2] * sm[2])
        val sy = kotlin.math.sqrt(sm[4] * sm[4] + sm[5] * sm[5] + sm[6] * sm[6])
        org.junit.Assert.assertTrue("$id skin0 scale X=$sx must be ~1.0", sx in 0.9f..1.1f)
        org.junit.Assert.assertTrue("$id skin0 scale Y=$sy must be ~1.0", sy in 0.9f..1.1f)
      }
      val prim = g.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives").getJSONObject(0)
      val pAcc = g.getJSONArray("accessors").getJSONObject(prim.getJSONObject("attributes").getInt("POSITION"))
      val h = pAcc.getJSONArray("max").getDouble(1) - pAcc.getJSONArray("min").getDouble(1)
      org.junit.Assert.assertTrue("$id height=$h must be 1.4m..2.5m", h in 1.4..2.5)
    }
  }

  @Test
  fun `mapData and shadow bitmap build cleanly without hanging`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val t0 = System.currentTimeMillis()
    val progressLog = mutableListOf<Float>()
    val map = MapData(context) { p -> progressLog.add(p) }
    val tMap = System.currentTimeMillis() - t0
    println("MapData built in ${tMap}ms, progress=$progressLog, trees=${map.v3Parts.trees.size}, wps=${map.v3Parts.wpColliders.size}")
    val t1 = System.currentTimeMillis()
    val bmp = Ktv3Upgrades.buildWorldShadowBitmap(map.v3Parts)
    println("Shadow bitmap ${bmp.width}x${bmp.height} built in ${System.currentTimeMillis() - t1}ms")
    org.junit.Assert.assertTrue(progressLog.size >= 5)
    org.junit.Assert.assertTrue(tMap < 10_000)
    org.junit.Assert.assertEquals(2048, bmp.width)
  }

  @Test
  fun `assetPreloader and loadingView complete cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val lv = LoadingView(context)
    lv.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(1280, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY)
    )
    lv.layout(0, 0, 1280, 720)
    val canvas = android.graphics.Canvas(android.graphics.Bitmap.createBitmap(1280, 720, android.graphics.Bitmap.Config.ARGB_8888))
    lv.draw(canvas)

    val doneLatch = java.util.concurrent.CountDownLatch(1)
    var errMsg: String? = null
    val preloader = AssetPreloader(context)
    preloader.start(object : AssetPreloader.Listener {
      override fun onProgress(p: Float) {}
      override fun onDone() { doneLatch.countDown() }
      override fun onError(msg: String) { errMsg = msg; doneLatch.countDown() }
    })
    val deadline = System.currentTimeMillis() + 10_000L
    while (doneLatch.count > 0 && System.currentTimeMillis() < deadline) {
      org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
      Thread.sleep(20)
    }
    assertEquals(null, errMsg)
    assertEquals(0L, doneLatch.count)
  }
}
