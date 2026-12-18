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
