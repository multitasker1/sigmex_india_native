package com.dustline.game

import android.graphics.Color

enum class CharCategory(val label: String) {
    MALE("MALE"),
    FEMALE("FEMALE"),
    MONSTER("MONSTER")
}

class Outfit(
    val shirt: String,
    val vest: String,
    val pants: String,
    val skin: String,
    val hair: String,
    val head: String,
    val headColor: String
)

/** price = $ CASH required to unlock this character (0 = FREE / owned from start; boxerman & normal_girl are free). */
class Character(
    val id: String,
    val name: String,
    val o: Outfit,
    val price: Int = 0,
    val category: CharCategory = CharCategory.MALE
) {
    val female: Boolean get() = category == CharCategory.FEMALE
    val monster: Boolean get() = category == CharCategory.MONSTER
}

object Characters {
    val ALL = listOf(
        // 13 Male (boxerman FREE + 12 $ CASH)
        Character("boxerman",        "BOXER",          Outfit("#DC2626", "#991B1B", "#1E293B", "#D9A87E", "#1C1410", "none",   "#1C1410"), 0,    CharCategory.MALE),
        Character("man_1",           "ARJUN",          Outfit("#2563EB", "#1E3A8A", "#1E293B", "#D6A176", "#1C1410", "none",   "#1C1410"), 250,  CharCategory.MALE),
        Character("man_tshirt",      "ROHAN",          Outfit("#F8FAFC", "#475569", "#334155", "#D9A47A", "#27180F", "none",   "#27180F"), 350,  CharCategory.MALE),
        Character("man_base",        "VIKRAM",         Outfit("#64748B", "#334155", "#1F2937", "#CFA079", "#241710", "none",   "#241710"), 450,  CharCategory.MALE),
        Character("man_rigged",      "KABIR",          Outfit("#0EA5E9", "#0F172A", "#1E293B", "#D59E72", "#18181B", "none",   "#18181B"), 550,  CharCategory.MALE),
        Character("guitarist",       "ROCKSTAR",       Outfit("#7C3AED", "#18181B", "#0F172A", "#D8A67D", "#29150A", "none",   "#29150A"), 700,  CharCategory.MALE),
        Character("businessman",     "AGENT",          Outfit("#1E293B", "#0F172A", "#090D16", "#D9A87E", "#18181B", "none",   "#18181B"), 850,  CharCategory.MALE),
        Character("hooded_rogue",    "ROGUE",          Outfit("#374151", "#111827", "#0F172A", "#CFA079", "#18181B", "hood",   "#1F2937"), 1000, CharCategory.MALE),
        Character("pirate",          "CORSAIR",        Outfit("#991B1B", "#451A03", "#1C1917", "#CE966C", "#24140B", "hat",    "#1C1917"), 1200, CharCategory.MALE),
        Character("soldier",         "COMMANDO",       Outfit("#3F6212", "#1E293B", "#1C1917", "#C9936B", "#1C1917", "helmet", "#365314"), 1400, CharCategory.MALE),
        Character("cyberpunk",       "NEON",           Outfit("#EC4899", "#0F172A", "#1E1B4B", "#D9A47A", "#06B6D4", "helmet", "#06B6D4"), 1650, CharCategory.MALE),
        Character("cyborg",          "CYBORG",         Outfit("#94A3B8", "#1E293B", "#0F172A", "#64748B", "#334155", "helmet", "#38BDF8"), 1900, CharCategory.MALE),
        Character("space_marine",    "TITAN",          Outfit("#1D4ED8", "#F59E0B", "#1E3A8A", "#C9936B", "#1E293B", "helmet", "#1D4ED8"), 2200, CharCategory.MALE),

        // 11 Female (normal_girl FREE + 10 $ CASH)
        Character("normal_girl",     "ANANYA",         Outfit("#EC4899", "#9D174D", "#1E293B", "#E2B28A", "#24140B", "none",   "#24140B"), 0,    CharCategory.FEMALE),
        Character("girl_1",          "KAVYA",          Outfit("#F43F5E", "#881337", "#334155", "#DBA882", "#1C1410", "none",   "#1C1410"), 300,  CharCategory.FEMALE),
        Character("jungle_explorer", "RANGER",         Outfit("#4D7C0F", "#713F12", "#3F3F46", "#D9A47A", "#3F2312", "hat",    "#713F12"), 450,  CharCategory.FEMALE),
        Character("christmas_elf",   "NOEL",           Outfit("#15803D", "#DC2626", "#166534", "#E6B89C", "#78350F", "hat",    "#DC2626"), 600,  CharCategory.FEMALE),
        Character("elf_girl",        "SYLVA",          Outfit("#16A34A", "#14532D", "#78350F", "#E6C2A5", "#D97706", "crown",  "#16A34A"), 750,  CharCategory.FEMALE),
        Character("druid_girl",      "VANA",           Outfit("#65A30D", "#3F6212", "#451A03", "#DFAC84", "#365314", "hood",   "#3F6212"), 900,  CharCategory.FEMALE),
        Character("female_soldier",  "SHAKTI",         Outfit("#3F6212", "#1E293B", "#1C1917", "#D49B72", "#271810", "helmet", "#365314"), 1100, CharCategory.FEMALE),
        Character("female_knight",   "VALKYRIE",       Outfit("#CBD5E1", "#475569", "#1E293B", "#E2B28A", "#92400E", "helmet", "#94A3B8"), 1350, CharCategory.FEMALE),
        Character("witch",           "MAYA",           Outfit("#581C87", "#3B0764", "#1E1B4B", "#DCAC88", "#2E1065", "witch",  "#4C1D95"), 1550, CharCategory.FEMALE),
        Character("queen",           "MAHARANI",       Outfit("#9F1239", "#F59E0B", "#312E81", "#DFAC84", "#1F140E", "crown",  "#FBBF24"), 1800, CharCategory.FEMALE),
        Character("scifi_girl",      "NOVA",           Outfit("#06B6D4", "#0F172A", "#1E293B", "#E2B592", "#38BDF8", "helmet", "#38BDF8"), 2100, CharCategory.FEMALE),

        // 7 Monster
        Character("zombie",          "ZOMBIE",         Outfit("#4D7C0F", "#365314", "#1F2937", "#6B8E55", "#1F2937", "none",   "#1F2937"), 900,  CharCategory.MONSTER),
        Character("mummy",           "MUMMY",          Outfit("#D6C7A1", "#A89970", "#B5A57E", "#8A7D5E", "#A89970", "wrap",   "#D6C7A1"), 1100, CharCategory.MONSTER),
        Character("werewolf",        "WEREWOLF",       Outfit("#44403C", "#292524", "#1C1917", "#57534E", "#292524", "beast",  "#57534E"), 1400, CharCategory.MONSTER),
        Character("krampus",         "KRAMPUS",        Outfit("#7F1D1D", "#450A0A", "#1C1917", "#3F3F46", "#18181B", "horns",  "#292524"), 1700, CharCategory.MONSTER),
        Character("dragonkin",       "DRAGONKIN",      Outfit("#B91C1C", "#7F1D1D", "#292524", "#991B1B", "#F59E0B", "horns",  "#F59E0B"), 2000, CharCategory.MONSTER),
        Character("bone_fiend",      "BONE FIEND",     Outfit("#D6C39E", "#78716C", "#44403C", "#E7DCC4", "#78716C", "skull",  "#E7DCC4"), 2300, CharCategory.MONSTER),
        Character("horror_monster",  "HORROR",         Outfit("#18181B", "#450A0A", "#09090B", "#3F3F46", "#09090B", "horror", "#DC2626"), 2600, CharCategory.MONSTER)
    )

    val IDS = ALL.map { it.id }

    fun byId(id: String): Character = ALL.firstOrNull { it.id == id } ?: ALL[0]

    val HAIR_STYLES = listOf("short", "buzz", "tied", "bald")
    val HAIRS = listOf("#17110d", "#2a1c12", "#3d2a1a", "#5e4228", "#8b6a3a", "#101010", "#7a7a78")
    fun defaultHairStyle(id: String) = if (byId(id).female) "tied" else "short"
    fun col(s: String) = Color.parseColor(s)
}
