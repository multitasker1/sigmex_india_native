package com.dustline.game

import android.content.Context
import org.json.JSONObject
import kotlin.random.Random

/** Saved player account state. */
class Account(var name: String, var uid: String, var coins: Long = 0, var diamonds: Long = 0, var xp: Long = 0) {
    val owned = ArrayList<String>()
    var eq: String? = null
    val ownedChars = ArrayList<String>()
    val eqCat = HashMap<String, String>()
    var created: Long = System.currentTimeMillis()
    var matches = 0; var wins = 0; var top5 = 0; var top10 = 0; var kills = 0; var timeSec = 0L; var likes = 0; var quits = 0; var bestKills = 0
    val history = ArrayList<Hist>()
    val wish = ArrayList<String>()

    fun record(r: MatchResult, coins: Int) {
        matches++
        if (r.won) wins++
        if (!r.quit && r.place in 1..5) top5++
        if (!r.quit && r.place in 1..10) top10++
        kills += r.kills
        timeSec += r.time.toLong()
        if (r.quit) quits++
        if (r.kills > bestKills) bestKills = r.kills
        history.add(0, Hist(System.currentTimeMillis(), r.place, r.kills, r.time.toInt(), r.xp, coins, r.won, r.quit, r.damage, r.mode, r.map))
        while (history.size > 40) history.removeAt(history.size - 1)
    }

    fun ownsChar(id: String): Boolean = Characters.byId(id).price <= 0 || ownedChars.contains(id)

    fun sanitize(): Boolean {
        var ch = false
        val e = eq
        if (e != null && !owned.contains(e)) { eq = null; ch = true }
        val iter = eqCat.entries.iterator()
        while (iter.hasNext()) { if (!owned.contains(iter.next().value)) { iter.remove(); ch = true } }
        return ch
    }

    val level get() = XpTable.levelFromXp(xp)
    val progress get() = XpTable.progress(xp)
    val losses get() = maxOf(0, matches - wins)
    val effectiveTop5 get() = maxOf(top5, history.count { !it.q && it.p in 1..5 })
}

class Hist(
    val d: Long,
    val p: Int,
    val k: Int,
    val t: Int,
    val xp: Int,
    val c: Int,
    val w: Boolean,
    val q: Boolean,
    val dmg: Int = 0,
    val mode: String = "SOLO BR (71P)",
    val map: String = "INDIA 3D"
)

class Profile(var char: String = "boxerman", var hairStyle: String = "", var hair: String = "")

object RankCalculator {
    class TierInfo(
        val title: String,
        val rp: Int,
        val floorRp: Int,
        val nextRp: Int,
        val color: Int
    ) {
        val progress: Float get() = if (nextRp <= floorRp) 1f else ((rp - floorRp).toFloat() / (nextRp - floorRp)).coerceIn(0f, 1f)
    }

    private data class Band(val name: String, val minRp: Int, val color: Int)
    private val bands = listOf(
        Band("BRONZE", 0, 0xFFCD7F32.toInt()),
        Band("SILVER", 250, 0xFF94A3B8.toInt()),
        Band("GOLD", 600, 0xFFFBBF24.toInt()),
        Band("PLATINUM", 1100, 0xFF38BDF8.toInt()),
        Band("DIAMOND", 1800, 0xFF22D3EE.toInt()),
        Band("SIGMEX HERO", 2700, 0xFF10B981.toInt()),
        Band("SIGMEX ACE", 3800, 0xFF34D399.toInt())
    )

    fun of(a: Account?): TierInfo {
        if (a == null) return TierInfo("BRONZE", 0, 0, 250, 0xFFCD7F32.toInt())
        val rp = maxOf(
            0,
            a.wins * 100 + a.effectiveTop5 * 35 + a.top10 * 15 + a.kills * 12 + a.matches * 10 - a.quits * 15
        )
        var idx = 0
        for (i in bands.indices) if (rp >= bands[i].minRp) idx = i
        val cur = bands[idx]
        val next = if (idx + 1 < bands.size) bands[idx + 1].minRp else cur.minRp
        return TierInfo(cur.name, rp, cur.minRp, next, cur.color)
    }
}

object Store {
    private const val PREF = "sigmex"
    private const val LEGACY_PREF = "dustline"

    /** Every rename after initial ID creation costs $200. */
    const val NAME_CHANGE_DIAMONDS = 200L

    fun load(c: Context): Account? {
        val s = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("sigmex_account", null)
            ?: c.getSharedPreferences(LEGACY_PREF, Context.MODE_PRIVATE).getString("dustline_account", null)
            ?: return null
        return try {
            val j = JSONObject(s)
            val n = j.optString("name").trim()
            if (n.isEmpty()) null else Account(n, j.optString("uid"), j.optLong("coins").coerceAtLeast(0L), j.optLong("diamonds").coerceAtLeast(0L), j.optLong("xp")).also { a ->
                val st = j.optJSONObject("store")
                if (st != null) {
                    val o = st.optJSONArray("owned"); if (o != null) for (i in 0 until o.length()) a.owned.add(o.getString(i))
                    a.eq = st.optString("eq", "").ifEmpty { null }
                    val oc = st.optJSONArray("chars"); if (oc != null) for (i in 0 until oc.length()) a.ownedChars.add(oc.getString(i))
                    val ec = st.optJSONObject("eqCat"); if (ec != null) for (k in ec.keys()) a.eqCat[k] = ec.optString(k)
                }
                a.sanitize()
                Wear.id = a.eq
                Wear.pants = a.eqCat["pants"]
                a.created = j.optLong("created", a.created)
                a.matches = j.optInt("matches"); a.wins = j.optInt("wins"); a.top5 = j.optInt("top5"); a.top10 = j.optInt("top10"); a.kills = j.optInt("kills")
                a.timeSec = j.optLong("timeSec"); a.likes = j.optInt("likes"); a.quits = j.optInt("quits"); a.bestKills = j.optInt("bestKills")
                j.optJSONArray("history")?.let { h ->
                    for (i in 0 until h.length()) {
                        val o = h.optJSONObject(i) ?: continue
                        a.history.add(
                            Hist(
                                o.optLong("d"),
                                o.optInt("p"),
                                o.optInt("k"),
                                o.optInt("t"),
                                o.optInt("xp"),
                                o.optInt("c"),
                                o.optBoolean("w"),
                                o.optBoolean("q"),
                                o.optInt("dmg", 0),
                                o.optString("mode", "SOLO BR (71P)").ifEmpty { "SOLO BR (71P)" },
                                o.optString("map", "INDIA 3D").ifEmpty { "INDIA 3D" }
                            )
                        )
                    }
                }
                if (a.top5 == 0 && a.history.isNotEmpty()) a.top5 = a.history.count { !it.q && it.p in 1..5 }
                j.optJSONArray("wish")?.let { w ->
                    for (i in 0 until w.length()) {
                        val id = w.getString(i)
                        if (Characters.ALL.any { it.id == id }) a.wish.add(id)
                    }
                }
            }
        } catch (e: Exception) { null }
    }

    fun save(c: Context, a: Account) {
        Wear.id = a.eq; Wear.pants = a.eqCat["pants"]
        val j = JSONObject().put("name", a.name).put("uid", a.uid).put("coins", a.coins).put("diamonds", a.diamonds).put("xp", a.xp)
            .put("store", JSONObject().put("owned", org.json.JSONArray(a.owned)).put("eq", a.eq ?: "").put("chars", org.json.JSONArray(a.ownedChars)).put("eqCat", JSONObject(a.eqCat as Map<*, *>)))
            .put("created", a.created).put("matches", a.matches).put("wins", a.wins).put("top5", a.top5).put("top10", a.top10).put("kills", a.kills)
            .put("timeSec", a.timeSec).put("likes", a.likes).put("quits", a.quits).put("bestKills", a.bestKills)
            .put("wish", org.json.JSONArray(a.wish))
            .put("history", org.json.JSONArray().also { arr ->
                for (h in a.history) {
                    arr.put(
                        JSONObject().put("d", h.d).put("p", h.p).put("k", h.k).put("t", h.t)
                            .put("xp", h.xp).put("c", h.c).put("w", h.w).put("q", h.q)
                            .put("dmg", h.dmg).put("mode", h.mode).put("map", h.map)
                    )
                }
            })
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("sigmex_account", j.toString()).apply()
    }

    fun create(c: Context, name: String): Account {
        val a = Account(name, (100_000_000 + Random.nextInt(900_000_000)).toString())
        save(c, a); return a
    }

    fun loadProfile(c: Context): Profile {
        val sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val leg = c.getSharedPreferences(LEGACY_PREF, Context.MODE_PRIVATE)
        val raw = sp.getString("sigmex_profile_char", null) ?: leg.getString("dustline_profile_char", "boxerman") ?: "boxerman"
        val id = if (raw == "survivor" || raw == "adventurer") "boxerman" else raw
        val hs = sp.getString("sigmex_profile_hairStyle", null) ?: leg.getString("dustline_profile_hairStyle", "") ?: ""
        val hc = sp.getString("sigmex_profile_hair", null) ?: leg.getString("dustline_profile_hair", "") ?: ""
        return Profile(
            if (Characters.ALL.any { it.id == id }) id else "boxerman",
            if (hs in Characters.HAIR_STYLES) hs else "",
            if (hc.matches(Regex("#[0-9a-fA-F]{6}"))) hc else ""
        )
    }

    fun saveProfile(c: Context, p: Profile) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("sigmex_profile_char", p.char)
            .putString("sigmex_profile_hairStyle", p.hairStyle)
            .putString("sigmex_profile_hair", p.hair).apply()
    }
}
