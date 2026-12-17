package com.dustline.game

import android.graphics.Color

class Outfit(val shirt: String, val vest: String, val pants: String, val skin: String, val hair: String, val head: String, val headColor: String)
/** price = $ CASH required to unlock this character (0 = FREE / owned from start; 1 starter man + 1 starter woman are free). */
class Character(val id: String, val name: String, val o: Outfit, val price: Int = 0, val female: Boolean = false)

object Characters {
    val ALL = listOf(
        // 11 Men (1 FREE + 10 $ CASH)
        Character("adventurer",  "ADVENTURER",     Outfit("#5D6B3E", "#4A3728", "#3B4A58", "#D9A87E", "#4A2C18", "hat",    "#4A3728"), 0),
        Character("casual",      "CASUAL",         Outfit("#3B82F6", "#1E3A8A", "#2C3545", "#D7A47C", "#2A1B12", "none",   "#2A1B12"), 300),
        Character("hoodie",      "HOODIE",         Outfit("#DC2626", "#1F2937", "#1E293B", "#C8956C", "#18181B", "hood",   "#DC2626"), 400),
        Character("beach",       "BEACH RUNNER",   Outfit("#06B6D4", "#0E7490", "#EAB308", "#D49B6A", "#422006", "none",   "#FACC15"), 500),
        Character("farmer",      "FARMER",         Outfit("#15803D", "#854D0E", "#1D4ED8", "#D29B72", "#5C3A21", "hat",    "#CA8A04"), 650),
        Character("worker",      "INDUSTRIAL",     Outfit("#EA580C", "#374151", "#1F2937", "#C68B59", "#27272A", "helmet", "#FACC15"), 800),
        Character("punk",        "STREET PUNK",    Outfit("#7C3AED", "#18181B", "#27272A", "#D9A47A", "#EC4899", "none",   "#EC4899"), 1000),
        Character("businessman", "BUSINESS AGENT", Outfit("#1E293B", "#0F172A", "#0F172A", "#D8A67D", "#18181B", "none",   "#18181B"), 1200),
        Character("swat",        "SWAT OPERATIVE", Outfit("#1E293B", "#090D16", "#111827", "#C9936B", "#111827", "helmet", "#0F172A"), 1500),
        Character("astronaut",   "ASTRONAUT",      Outfit("#E2E8F0", "#94A3B8", "#CBD5E1", "#D7A67E", "#334155", "helmet", "#38BDF8"), 1800),
        Character("king",        "ROYAL KING",     Outfit("#B91C1C", "#F59E0B", "#312E81", "#D8A57D", "#3F2A14", "crown",  "#FBBF24"), 2200),
        // 10 Women (1 FREE + 9 $ CASH)
        Character("w_adventurer", "ANYA RANGER",   Outfit("#4D7C0F", "#713F12", "#334155", "#E2B28A", "#3F2312", "hat",    "#713F12"), 0,    female = true),
        Character("w_casual",     "KAVYA",         Outfit("#EC4899", "#9D174D", "#1E293B", "#DBA882", "#1C1410", "none",   "#1C1410"), 300,  female = true),
        Character("w_heroine",    "TARA",          Outfit("#0284C7", "#0F172A", "#1E293B", "#D8A379", "#27180F", "hood",   "#0284C7"), 400,  female = true),
        Character("w_worker",     "MEERA",         Outfit("#F97316", "#374151", "#1F2937", "#CE966C", "#291B12", "helmet", "#FACC15"), 500,  female = true),
        Character("w_punk",       "ZOYA PUNK",     Outfit("#9333EA", "#18181B", "#27272A", "#DFA982", "#F43F5E", "none",   "#F43F5E"), 650,  female = true),
        Character("w_suit",       "RIA AGENT",     Outfit("#0F172A", "#334155", "#090D16", "#E0B089", "#18181B", "none",   "#18181B"), 800,  female = true),
        Character("w_soldier",    "SHAKTI",        Outfit("#3F6212", "#1E293B", "#1C1917", "#D49B72", "#271810", "helmet", "#365314"), 1000, female = true),
        Character("w_medieval",   "RANI",          Outfit("#9F1239", "#D97706", "#312E81", "#DFAC84", "#1F140E", "crown",  "#FBBF24"), 1200, female = true),
        Character("w_scifi",      "NOVA",          Outfit("#06B6D4", "#0F172A", "#1E293B", "#E2B592", "#38BDF8", "helmet", "#38BDF8"), 1500, female = true),
        Character("w_witch",      "MAYA MYSTIC",   Outfit("#581C87", "#3B0764", "#1E1B4B", "#DCAC88", "#2E1065", "witch",  "#4C1D95"), 1800, female = true)
    )

    val IDS = ALL.map { it.id }

    fun byId(id: String): Character = ALL.firstOrNull { it.id == id } ?: ALL[0]

    val HAIR_STYLES = listOf("short", "buzz", "tied", "bald")
    val HAIRS = listOf("#17110d", "#2a1c12", "#3d2a1a", "#5e4228", "#8b6a3a", "#101010", "#7a7a78")
    fun defaultHairStyle(id: String) = if (byId(id).female) "tied" else "short"
    fun col(s: String) = Color.parseColor(s)
}
