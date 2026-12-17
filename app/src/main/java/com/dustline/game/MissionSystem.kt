package com.dustline.game

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Daily Missions system:
 * Generates 10 random combat/survival tasks each calendar day, tracks real match progress,
 * and rewards 10 to 50 coins when claimed.
 */
object MissionSystem {
    enum class Kind {
        PLAY_MATCHES,
        COMPLETE_MATCHES,
        GET_KILLS,
        DEAL_DAMAGE,
        TOP_10,
        TOP_5,
        WIN_MATCH,
        SURVIVE_MINUTES,
        SINGLE_MATCH_KILLS,
        SINGLE_MATCH_DAMAGE
    }

    data class Mission(
        val id: String,
        val kind: Kind,
        val title: String,
        val desc: String,
        val target: Int,
        val rewardCoins: Int,
        var progress: Int = 0,
        var claimed: Boolean = false
    ) {
        val completed: Boolean get() = progress >= target
        val canClaim: Boolean get() = completed && !claimed
    }

    private data class Template(
        val key: String,
        val kind: Kind,
        val titleFmt: String,
        val descFmt: String,
        val targets: IntArray,
        val minReward: Int,
        val maxReward: Int
    )

    private val templates = listOf(
        Template("play", Kind.PLAY_MATCHES, "BATTLE READY", "Deploy into %d Battle Royale matches", intArrayOf(1, 2, 3), 10, 30),
        Template("finish", Kind.COMPLETE_MATCHES, "NO RETREAT", "Finish %d full matches without quitting", intArrayOf(1, 2, 3), 15, 35),
        Template("kills_sm", Kind.GET_KILLS, "FIELD HUNTER", "Eliminate %d enemies across matches", intArrayOf(3, 5, 7), 15, 40),
        Template("kills_lg", Kind.GET_KILLS, "APEX STRIKER", "Eliminate %d enemies in Battle Royale", intArrayOf(10, 12, 15), 30, 50),
        Template("dmg_sm", Kind.DEAL_DAMAGE, "FIREPOWER", "Deal %d total damage to enemies", intArrayOf(250, 400, 600), 15, 35),
        Template("dmg_lg", Kind.DEAL_DAMAGE, "HEAVY BARRAGE", "Deal %d cumulative combat damage", intArrayOf(800, 1200, 1500), 30, 50),
        Template("top10", Kind.TOP_10, "FINAL CIRCLE", "Finish inside Top 10 in %d match(es)", intArrayOf(1, 2), 20, 45),
        Template("top5", Kind.TOP_5, "ELITE SURVIVOR", "Finish inside Top 5 in %d match(es)", intArrayOf(1, 2), 25, 50),
        Template("win", Kind.WIN_MATCH, "SIGMEX CHAMPION", "Win %d Battle Royale match (#1)", intArrayOf(1), 40, 50),
        Template("survive", Kind.SURVIVE_MINUTES, "ZONE RUNNER", "Survive %d total minutes in combat", intArrayOf(5, 8, 12), 15, 40),
        Template("single_k", Kind.SINGLE_MATCH_KILLS, "HOT DROP SPREE", "Score %d eliminations in one match", intArrayOf(3, 4, 5), 25, 50),
        Template("single_d", Kind.SINGLE_MATCH_DAMAGE, "LOCKED IN", "Deal %d damage in a single match", intArrayOf(300, 450, 600), 20, 45)
    )

    private const val PREF = "sigmex"
    private const val KEY_DATE = "missions_date"
    private const val KEY_LIST = "missions_list"
    const val DAILY_COUNT = 10

    fun todayKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    /** Generates a fresh deterministic/randomized set of 10 daily missions paying 10-50 coins each. */
    fun generateForDate(dateKey: String, seedOverride: Long? = null): MutableList<Mission> {
        val seed = seedOverride ?: (dateKey.hashCode().toLong() * 31L + System.nanoTime())
        val rnd = Random(seed)
        val picked = templates.shuffled(rnd).take(DAILY_COUNT)
        val list = ArrayList<Mission>(DAILY_COUNT)
        for ((idx, t) in picked.withIndex()) {
            val target = t.targets[rnd.nextInt(t.targets.size)]
            // Pay between 10 and 50 coins in crisp steps of 5
            val minStep = (t.minReward.coerceIn(10, 50) + 4) / 5
            val maxStep = (t.maxReward.coerceIn(10, 50)) / 5
            val coins = (minStep + rnd.nextInt((maxStep - minStep + 1).coerceAtLeast(1))) * 5
            list.add(
                Mission(
                    id = "${dateKey}_${idx}_${t.key}",
                    kind = t.kind,
                    title = t.titleFmt,
                    desc = String.format(Locale.US, t.descFmt, target),
                    target = target,
                    rewardCoins = coins.coerceIn(10, 50),
                    progress = 0,
                    claimed = false
                )
            )
        }
        return list
    }

    fun loadToday(ctx: Context, nowMs: Long = System.currentTimeMillis()): MutableList<Mission> {
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val today = todayKey(nowMs)
        val savedDate = sp.getString(KEY_DATE, null)
        val savedJson = sp.getString(KEY_LIST, null)
        if (savedDate == today && !savedJson.isNullOrEmpty()) {
            val parsed = parse(savedJson)
            if (parsed.size == DAILY_COUNT) return parsed
        }
        val fresh = generateForDate(today)
        save(ctx, today, fresh)
        return fresh
    }

    fun applyMatch(missions: List<Mission>, r: MatchResult): Boolean {
        var changed = false
        val mins = maxOf(0, (r.time / 60f).toInt())
        for (m in missions) {
            if (m.claimed) continue
            val before = m.progress
            val next = when (m.kind) {
                Kind.PLAY_MATCHES -> before + 1
                Kind.COMPLETE_MATCHES -> if (!r.quit) before + 1 else before
                Kind.GET_KILLS -> before + r.kills
                Kind.DEAL_DAMAGE -> before + r.damage
                Kind.TOP_10 -> if (!r.quit && r.place in 1..10) before + 1 else before
                Kind.TOP_5 -> if (!r.quit && r.place in 1..5) before + 1 else before
                Kind.WIN_MATCH -> if (r.won && !r.quit) before + 1 else before
                Kind.SURVIVE_MINUTES -> before + maxOf(1, mins)
                Kind.SINGLE_MATCH_KILLS -> maxOf(before, r.kills)
                Kind.SINGLE_MATCH_DAMAGE -> maxOf(before, r.damage)
            }
            val clamped = next.coerceIn(0, m.target)
            if (clamped != before) {
                m.progress = clamped
                changed = true
            }
        }
        return changed
    }

    fun recordMatch(ctx: Context, r: MatchResult) {
        val list = loadToday(ctx)
        if (applyMatch(list, r)) {
            save(ctx, todayKey(), list)
        }
    }

    fun claim(ctx: Context, missionId: String, account: Account?): Int {
        val list = loadToday(ctx)
        val m = list.firstOrNull { it.id == missionId } ?: return 0
        if (!m.canClaim) return 0
        m.claimed = true
        account?.let {
            it.coins += m.rewardCoins.toLong()
            Store.save(ctx, it)
        }
        save(ctx, todayKey(), list)
        return m.rewardCoins
    }

    fun claimAll(ctx: Context, account: Account?): Int {
        val list = loadToday(ctx)
        var total = 0
        for (m in list) {
            if (m.canClaim) {
                m.claimed = true
                total += m.rewardCoins
            }
        }
        if (total > 0) {
            account?.let {
                it.coins += total.toLong()
                Store.save(ctx, it)
            }
            save(ctx, todayKey(), list)
        }
        return total
    }

    fun claimableCount(ctx: Context): Int = loadToday(ctx).count { it.canClaim }
    fun completedCount(ctx: Context): Int = loadToday(ctx).count { it.completed }

    private fun save(ctx: Context, dateKey: String, list: List<Mission>) {
        val arr = JSONArray()
        for (m in list) {
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("kind", m.kind.name)
                    .put("title", m.title)
                    .put("desc", m.desc)
                    .put("target", m.target)
                    .put("reward", m.rewardCoins)
                    .put("progress", m.progress)
                    .put("claimed", m.claimed)
            )
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_DATE, dateKey)
            .putString(KEY_LIST, arr.toString())
            .apply()
    }

    private fun parse(json: String): MutableList<Mission> {
        val out = ArrayList<Mission>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val kind = runCatching { Kind.valueOf(o.optString("kind")) }.getOrNull() ?: continue
                out.add(
                    Mission(
                        id = o.optString("id"),
                        kind = kind,
                        title = o.optString("title"),
                        desc = o.optString("desc"),
                        target = o.optInt("target", 1).coerceAtLeast(1),
                        rewardCoins = o.optInt("reward", 10).coerceIn(10, 50),
                        progress = o.optInt("progress", 0).coerceAtLeast(0),
                        claimed = o.optBoolean("claimed", false)
                    )
                )
            }
        } catch (_: Throwable) { }
        return out
    }
}
