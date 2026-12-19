package com.dustline.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ExampleUnitTest {

  private fun locateAssetsDir(): File {
    val candidates = listOf(
      File("src/main/assets"),
      File("app/src/main/assets")
    )
    return candidates.firstOrNull { it.isDirectory && File(it, "manifest.txt").isFile }
      ?: error("Could not locate app/src/main/assets from cwd=${File(".").absolutePath}")
  }

  private fun locatePublicDir(): File? {
    val candidates = listOf(File("../public"), File("public"))
    return candidates.firstOrNull { it.isDirectory }
  }

  @Test
  fun charactersAndBotsAndZoneAreConfigured() {
    assertEquals(31, Characters.ALL.size)
    assertEquals(13, Characters.ALL.count { it.category == CharCategory.MALE })
    assertEquals(11, Characters.ALL.count { it.category == CharCategory.FEMALE })
    assertEquals(7, Characters.ALL.count { it.category == CharCategory.MONSTER })
    assertEquals("boxerman", Characters.byId("boxerman").id)
    assertEquals("normal_girl", Characters.byId("normal_girl").id)
    assertEquals("soldier", Characters.byId("soldier").id)
    assertEquals("queen", Characters.byId("queen").id)
    assertEquals("horror_monster", Characters.byId("horror_monster").id)
    assertEquals(2, Characters.ALL.count { it.price == 0 })
    assertTrue(Characters.ALL.filter { it.price == 0 }.map { it.id }.containsAll(listOf("boxerman", "normal_girl")))
    assertEquals(29, Characters.ALL.count { it.price > 0 })
    val freshAcc = Account("Tester", "123456789")
    assertTrue(freshAcc.ownsChar("boxerman"))
    assertTrue(freshAcc.ownsChar("normal_girl"))
    assertTrue(!freshAcc.ownsChar("man_1"))
    assertTrue(!freshAcc.ownsChar("girl_1"))
    assertTrue(!freshAcc.ownsChar("zombie"))
    freshAcc.ownedChars.add("zombie")
    assertTrue(freshAcc.ownsChar("zombie"))
    assertTrue(BotSystem.NAMES.distinct().size >= 70)
    assertEquals(720f, ZP.E.last() + ZP.FINAL_AFTER)
    assertEquals(13, Weapons.ALL.size)
    assertEquals(3, VehicleSystem.Type.values().size)
    assertEquals(11, MapData.STRIDE)
  }

  @Test
  fun realIndiaMapBuildsCleanlyFromAssets() {
    val assets = locateAssetsDir()
    val terrainFile = File(assets, "maps/india_v3_terrain.bin")
    val recordsFile = File(assets, "maps/india_v3_records.txt")
    assertTrue("Missing india_v3_terrain.bin", terrainFile.isFile)
    assertTrue("Missing india_v3_records.txt", recordsFile.isFile)

    val terrainBytes = terrainFile.readBytes()
    assertEquals(TerrainData.GRID * TerrainData.GRID * 2, terrainBytes.size)

    val parts = recordsFile.bufferedReader().useLines { lines ->
      Ktv3SceneBuilder.buildFromRaw(terrainBytes, lines, upgradedRealistic = true)
    }

    val terrainVerts = parts.upgradedTerrainVerts
    val terrainIdx = parts.upgradedTerrainIdx
    assertNotNull(terrainVerts)
    assertNotNull(terrainIdx)
    assertTrue(terrainVerts!!.isNotEmpty())
    assertEquals(0, terrainVerts.size % 15)
    assertTrue(terrainIdx!!.isNotEmpty())
    assertEquals(0, terrainIdx.size % 3)

    assertNotNull(parts.sea)
    assertTrue(parts.sea!!.verts.n > 0)
    assertEquals(0, parts.world.verts.n % 12)
    assertEquals(0, parts.world.idx.n % 3)
    assertTrue(parts.roads.verts.n > 0)
    assertTrue(parts.water.verts.n > 0)
    assertTrue(parts.bridges.verts.n > 0)
    assertEquals("Baked village footpaths must not emit floating strip geometry", 0, parts.paths.verts.n)
    assertTrue("Expected K embankment records", parts.embanks.isNotEmpty())
    assertTrue("Expected rendered embankment geometry", parts.embank.verts.n > 0)
    assertTrue("Expected path records for world mask baking", parts.pathList.isNotEmpty())
    for (texName in listOf("tex_grass.jpg", "tex_rocky_grass.jpg", "tex_cliff_rock.jpg", "tex_dirt_path.jpg")) {
      val tf = File(assets, "textures/india/$texName")
      assertTrue("Missing India terrain texture: $texName", tf.isFile && tf.length() > 10_000)
    }
    assertTrue("Expected >= 285 houses, got ${parts.houseInsts.size}", parts.houseInsts.size >= 285)
    assertTrue("Expected monument/rock colliders", parts.wpColliders.size > 500)
    val totalTrees = parts.trees.sumOf { it.inst.size / 5 }
    assertTrue("Expected >= 500 trees, got $totalTrees", totalTrees >= 500)
  }

  @Test
  fun allGlbCharactersAndGrassModelsAreValid() {
    val assets = locateAssetsDir()
    for (ch in Characters.ALL) {
      val path = "models/characters/${ch.id}.glb"
      val glb = File(assets, path)
      assertTrue("Missing character GLB: $path", glb.isFile)
      val bytes = glb.readBytes()
      assertTrue("GLB too small: $path", bytes.size > 24)
      val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      assertEquals("Bad GLB magic in $path", 0x46546C67, bb.getInt(0))
      assertEquals("Bad GLB version in $path", 2, bb.getInt(4))
      val jsonLen = bb.getInt(12)
      assertEquals("First chunk must be JSON in $path", 0x4E4F534A, bb.getInt(16))
      val json = String(bytes, 20, jsonLen, Charsets.UTF_8)
      assertTrue("Missing TEXCOORD_0 in $path", json.contains("TEXCOORD_0"))
      assertTrue("Missing embedded baseColor texture in $path", json.contains("baseColorTexture"))
      if (ch.id != "horror_monster") {
        assertTrue("No animations in $path", json.contains("\"animations\""))
        assertTrue("No skins in $path", json.contains("\"skins\""))
        assertTrue("Missing Walk clip in $path", json.contains("\"Walk\""))
        assertTrue("Missing Run clip in $path", json.contains("\"Run\""))
      }
    }

    val grassNames = listOf("grass", "grass1", "biggrass", "biggathergrass", "flowergrass", "bigflowergrass")
    for (name in grassNames) {
      val gmb = File(assets, "models/grass/$name.gmb")
      val jpg = File(assets, "models/grass/$name.jpg")
      assertTrue("Missing grass GMB: $name", gmb.isFile)
      assertTrue("Missing grass JPG: $name", jpg.isFile)
      val bytes = gmb.readBytes()
      val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      assertEquals("Bad GMB magic for $name", 0x474D4231, bb.getInt(0))
      val vc = bb.getInt(4)
      val ic = bb.getInt(8)
      assertTrue("Empty grass vertex count in $name", vc > 0)
      assertTrue("Empty grass index count in $name", ic > 0 && ic % 3 == 0)
      val expectedBytes = 12 + vc * 8 * 4 + ic * 2
      assertEquals("Unexpected GMB byte size in $name", expectedBytes, bytes.size)
    }

    for (k in 1..4) {
      val pf = File(assets, "models/grass/plant_$k.png")
      assertTrue("Missing 3D botanical plant texture: plant_$k.png", pf.isFile && pf.length() > 512)
    }

    for (vt in VehicleSystem.Type.values()) {
      val vmb = File(assets, vt.vmbPath)
      assertTrue("Missing vehicle VMB: ${vt.vmbPath}", vmb.isFile)
      val bytes = vmb.readBytes()
      val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      assertEquals("Bad VMB1 magic in ${vt.vmbPath}", 0x31424D56, bb.int)
      val nSub = bb.int
      assertTrue("Vehicle ${vt.vmbPath} has no submeshes", nSub > 0)
      vt.texPath?.let { tp ->
        val tf = File(assets, tp)
        assertTrue("Missing vehicle texture: $tp", tf.isFile && tf.length() > 512)
      }
    }

    assertEquals(14, MoreGamesView.GAMES.size)
    for (g in MoreGamesView.GAMES) {
      val iconF = File(assets, "ui/more_games/${g.iconFile}")
      assertTrue("Missing More Games icon: ${g.iconFile}", iconF.isFile && iconF.length() > 512)
    }
  }

  @Test
  fun gunsPlaneParachuteAndManifestMatchDisk() {
    val assets = locateAssetsDir()
    for (g in Weapons.ALL) {
      val gunFile = File(assets, "models/guns/${g.id}.gun")
      assertTrue("Missing gun file: ${gunFile.name}", gunFile.isFile)
      assertTrue("Gun file too small: ${gunFile.name}", gunFile.length() > 16)
    }
    assertTrue(File(assets, "models/plane/plane.bin").isFile)
    assertTrue(File(assets, "models/parachute/parachute.bin").isFile)
    assertTrue(File(assets, "models/parachute/parachute_tex.jpg").isFile)

    val manifestLines = File(assets, "manifest.txt").readLines().filter { it.isNotBlank() }
    assertTrue("Manifest should have >= 100 entries", manifestLines.size >= 100)
    for (line in manifestLines) {
      val parts = line.split('|')
      assertEquals("Malformed manifest line: $line", 2, parts.size)
      val f = File(assets, parts[0])
      assertTrue("Missing manifest asset: ${parts[0]}", f.isFile)
      assertEquals("Size mismatch in manifest for ${parts[0]}", parts[1].toLong(), f.length())
    }

    val pub = locatePublicDir()
    if (pub != null) {
      val licenses = File(pub, "model_licenses.txt")
      assertTrue("Missing public/model_licenses.txt", licenses.isFile)
      val txt = licenses.readText()
      assertTrue(txt.contains("boxerman.glb"))
      assertTrue(txt.contains("normal_girl.glb"))
      assertTrue(txt.contains("bigflowergrass"))
    }
  }

  @Test
  fun missionSystemAndRankStatsAreAccurate() {
    val daily = MissionSystem.generateForDate("2026-12-15", seedOverride = 42L)
    assertEquals(10, daily.size)
    assertTrue("Every mission must pay 10..50 coins", daily.all { it.rewardCoins in 10..50 })

    val res = Rewards.compute(kills = 6, place = 1, won = true, time = 420f, quit = false, damage = 680)
    assertNotNull(res)
    val acc = Account("Tester", "123456789")
    acc.record(res!!, res.coins)
    assertEquals(1, acc.matches)
    assertEquals(1, acc.wins)
    assertEquals(0, acc.losses)
    assertEquals(1, acc.effectiveTop5)
    assertEquals(6, acc.kills)
    assertEquals(680, acc.history[0].dmg)
    assertEquals("SOLO BR (71P)", acc.history[0].mode)
    assertEquals("INDIA 3D", acc.history[0].map)

    val lossRes = Rewards.compute(kills = 2, place = 4, won = false, time = 300f, quit = false, damage = 210)!!
    acc.record(lossRes, lossRes.coins)
    assertEquals(2, acc.matches)
    assertEquals(1, acc.wins)
    assertEquals(1, acc.losses)
    assertEquals(2, acc.effectiveTop5)

    val tier = RankCalculator.of(acc)
    assertTrue(tier.rp >= 200)

    val progressed = MissionSystem.applyMatch(daily, res)
    assertTrue(progressed)
    assertTrue(daily.any { it.progress > 0 })
    assertTrue(daily.any { it.canClaim })
  }

  @Test
  fun adUnitsAudioDefaultsAndLegalInfoMatchConfig() {
    assertTrue(AdManager.DIAMOND_UNIT_IDS.all { it == "ca-app-pub-7233890075921654/4846805320" })
    assertTrue(AdManager.COIN2X_UNIT_IDS.all { it == "ca-app-pub-7233890075921654/4846805320" })
    assertTrue(AdManager.LEVELUP_UNIT_IDS.all { it == "ca-app-pub-7233890075921654/4846805320" })
    assertEquals("ca-app-pub-7233890075921654/4536823294", BannerAdManager.UNIT_ID)
    assertEquals("ca-app-pub-7233890075921654/1719088262", MatchAdManager.UNIT_ID)
    assertEquals("ca-app-pub-7233890075921654/6097316977", MatchAdManager.REWARDED_INTERSTITIAL_UNIT_ID)
    assertEquals("ca-app-pub-7233890075921654/3088010256", AppOpenAdManager.UNIT_ID)
    assertEquals("ca-app-pub-7233890075921654/5992366034", NativeAdManager.UNIT_ID)

    assertEquals("Ashish Solanki", Legal.DEVELOPER_NAME)
    assertEquals("multitaskerjaa8@gmail.com", Legal.SUPPORT_EMAIL)
    assertEquals("https://pycode1.vercel.app/", Legal.WEBSITE_URL)
    assertEquals("https://pycode1.vercel.app/privacy.html", Legal.PRIVACY_POLICY_URL)
    assertEquals("https://pycode1.vercel.app/term-service.html", Legal.TERMS_URL)

    assertTrue(Prefs.vol >= 80)
    assertTrue(Prefs.music)

    val pub = locatePublicDir()
    if (pub != null) {
      val privacy = File(pub, "privacy.html")
      val terms = File(pub, "term-service.html")
      assertTrue("Missing public/privacy.html", privacy.isFile)
      assertTrue("Missing public/term-service.html", terms.isFile)
      val pt = privacy.readText()
      val tt = terms.readText()
      assertTrue(pt.contains("Ashish Solanki") && pt.contains("multitaskerjaa8@gmail.com") && pt.contains("https://pycode1.vercel.app/"))
      assertTrue(tt.contains("Ashish Solanki") && tt.contains("multitaskerjaa8@gmail.com") && tt.contains("https://pycode1.vercel.app/"))
    }
  }

  @Test
  fun sacredLandmarksAndAnimationLibraryAreValid() {
    val assets = locateAssetsDir()
    assertEquals(3, SacredLandmarks.SPECS.size)
    val mahadev = SacredLandmarks.SPECS.first { it.id == "mahadev_jk" }
    val ram = SacredLandmarks.SPECS.first { it.id == "ram_kanyakumari" }
    val hanuman = SacredLandmarks.SPECS.first { it.id == "hanuman_kanyakumari" }

    assertTrue("Mahadev must be in J&K", mahadev.worldZ < -550f && !mahadev.inSea)
    assertTrue("Mahadev must be doubled (152m)", mahadev.targetHeight >= 150f)
    assertTrue("Ram & Hanuman must stand in Kanyakumari sea", ram.inSea && hanuman.inSea && ram.worldZ > 680f && hanuman.worldZ > 680f)
    assertTrue("Hanuman stands on Ram's right (viewer's left)", hanuman.worldX > ram.worldX)
    assertTrue("Ram >= 150m", ram.targetHeight >= 150f)
    assertTrue("Hanuman >= 80m", hanuman.targetHeight >= 80f)

    for (sp in SacredLandmarks.SPECS) {
      val f = File(assets, sp.meshAsset)
      assertTrue("Missing landmark LMB: ${sp.meshAsset}", f.isFile)
      val bytes = f.readBytes()
      assertTrue(bytes.size > 16)
      val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      assertEquals("Bad LMB1 magic in ${sp.meshAsset}", 0x4C4D4231, bb.int)
      bb.int
      val nv = bb.int
      val ni = bb.int
      assertTrue("Invalid LMB vertex/index count in ${sp.id}", nv in 1000..65535 && ni > 0 && ni % 3 == 0)
      assertEquals("Unexpected LMB size for ${sp.id}", 16 + nv * 44 + ni * 2, bytes.size)
      sp.texAsset?.let { tp ->
        val tf = File(assets, tp)
        assertTrue("Missing landmark texture: $tp", tf.isFile && tf.length() > 10_000)
      }
    }

    val animFile = File(assets, "animations/shared_char_anims.bin")
    assertTrue("Missing shared_char_anims.bin", animFile.isFile && animFile.length() > 10_000)
    val inf = java.util.zip.Inflater()
    val rawComp = animFile.readBytes()
    inf.setInput(rawComp)
    val baos = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (!inf.finished()) {
      val n = inf.inflate(buf)
      if (n <= 0) break
      baos.write(buf, 0, n)
    }
    inf.end()
    val bank = CharacterAnimationLibrary.parseBankBytes(baos.toByteArray())
    assertEquals(11, CharacterAnimationLibrary.CANONICAL_CLIP_NAMES.size)
    for (clipName in CharacterAnimationLibrary.CANONICAL_CLIP_NAMES) {
      val clip = bank[clipName]
      assertNotNull("Missing shared animation clip: $clipName", clip)
      assertTrue("Empty channels for $clipName", clip!!.channels.isNotEmpty())
    }
    assertEquals("UpperArm.L", CharacterAnimationLibrary.canonicalBoneName("mixamorig:LeftArm"))
    assertEquals("UpperLeg.R", CharacterAnimationLibrary.canonicalBoneName("RightUpLeg"))
    assertEquals("Hips", CharacterAnimationLibrary.canonicalBoneName("pelvis"))
    assertEquals("Chest", CharacterAnimationLibrary.canonicalBoneName("Spine2"))
  }
}
