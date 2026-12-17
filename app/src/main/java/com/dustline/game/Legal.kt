package com.dustline.game

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Privacy Policy, Terms of Service, Ad Consent, and Data Deletion screens for Settings > SYSTEM.
 * Developer: Ashish Solanki (multitaskerjaa8@gmail.com, https://pycode1.vercel.app/)
 */
object Legal {
    const val DEVELOPER_NAME = "Ashish Solanki"
    const val SUPPORT_EMAIL = "multitaskerjaa8@gmail.com"
    const val WEBSITE_URL = "https://pycode1.vercel.app/"
    const val PRIVACY_POLICY_URL = "https://pycode1.vercel.app/privacy.html"
    const val TERMS_URL = "https://pycode1.vercel.app/term-service.html"

    private const val TEXT = """PRIVACY POLICY (Sigmex India: Battle Royale, v3.1.0, updated 17 December 2026)

SUMMARY
Sigmex India: Battle Royale is an offline-capable single-player battle royale game. Your player profile (nickname, player ID, coins, cash ($), XP/level, match history, outfits, settings, and snapshots) is stored locally on your device. The game does not run its own backend server or collect personal account data. Advertising is provided by Google AdMob; Google may process limited device and ad-interaction data as described in Section 4.

1. PUBLISHER INFORMATION
Sigmex India: Battle Royale (package app.sigmax3d.india, version 3.1.0) is developed and published by Ashish Solanki.
Website: https://pycode1.vercel.app/
Email: multitaskerjaa8@gmail.com

2. LOCAL DATA STORED ON YOUR DEVICE
All gameplay progress is kept strictly inside private app storage on your device:
- Operative nickname, generated player ID, and profile creation date;
- Coins, cash ($), XP / level, daily mission progress, unlocked characters, outfits, and wish list;
- Match statistics: matches played, wins, top-5 / top-10 finishes, kills, damage, play time, and recent match logs (date, time, mode, map, rank, kills, coins, XP);
- Selected character model, appearance options, sensitivity presets, graphics/audio toggles, and custom HUD layout;
- Local snapshots saved via the profile camera button or a profile picture selected via Android's system photo picker.
The game does not request access to your contacts, microphone, SMS, call logs, or precise GPS location.

3. ANDROID PERMISSIONS USED
- VIBRATE: Optional combat/button haptic feedback (toggleable in Settings).
- INTERNET & ACCESS_NETWORK_STATE: Used exclusively to load Google AdMob ads, UMP privacy consent forms, and external Play Store / legal links you open.
- com.google.android.gms.permission.AD_ID: Required on Android 13+ so Google AdMob can use the Advertising ID where permitted by law and user consent.

4. ADVERTISING (GOOGLE ADMOB)
Sigmex India: Battle Royale displays ads served by Google Mobile Ads SDK (AdMob):
- Banner Ads: Shown in the upper HUD area during live combat matches without covering game controls.
- Interstitial Ads: Shown before match start (warm-up) and at match end (victory / defeat summary).
- Rewarded Interstitial Ads: Shown on Lucky Spin spins, mission reward claims, outfit/character purchases, coin exchanges, and paid profile edits.
- Rewarded Video Ads: Optional user-triggered ads ("2X COINS", "2X REWARD") to double earned coins.
- App Open Ads: Shown when returning to the app from the background outside active combat.
- Native Advanced Ads: Shown as a compact recommendation card at the bottom of the More Games directory.

When requesting or displaying ads, Google AdMob may process your Advertising ID, IP address (coarse region), device/OS details, crash/performance diagnostics, and ad interaction signals in accordance with Google's policies:
https://policies.google.com/privacy
https://policies.google.com/technologies/partner-sites

Where required by law (EEA, UK, Switzerland, and applicable US states), Google's User Messaging Platform (UMP) displays a consent dialog before ads load. You can review or update your consent choices anytime via Settings > SYSTEM > AD & DATA PRIVACY.

5. USER-INITIATED SHARING
Tapping "COPY UID" copies your in-game player ID to your clipboard. Tapping "INVITE FRIENDS" opens Android's system share sheet with a text invitation. Nothing is sent externally unless you choose an app and recipient.

6. DATA RETENTION & DELETION
You control all local game data on your device. You can erase all progress anytime via Settings > SYSTEM > WIPE LOCAL PROFILE, or by uninstalling the app / clearing app storage in Android Settings.

7. CHILDREN'S PRIVACY
Sigmex India: Battle Royale is intended for players aged 13 and above and is not directed at children under 13. If you believe a child under 13 has used the app in error, contact multitaskerjaa8@gmail.com.

8. CONTACT US
Publisher: Ashish Solanki
Email: multitaskerjaa8@gmail.com
Website: https://pycode1.vercel.app/
Online Privacy Policy: https://pycode1.vercel.app/privacy.html"""

    private const val TERMS_TEXT = """TERMS OF SERVICE (Sigmex India: Battle Royale, v3.1.0, updated 17 December 2026)

1. ACCEPTANCE OF TERMS
By downloading, installing, or playing Sigmex India: Battle Royale (package app.sigmax3d.india), published by Ashish Solanki, you agree to these Terms of Service and our Privacy Policy (https://pycode1.vercel.app/privacy.html). If you do not agree, please discontinue use and uninstall the application.

2. LICENSE & FAIR USE
Ashish Solanki grants you a personal, non-exclusive, non-transferable, revocable license to install and play Sigmex India: Battle Royale for non-commercial entertainment on compatible Android devices. You agree not to:
- Reverse-engineer, decompile, redistribute, or repackage the app or its bundled assets;
- Tamper with local save data, ad SDK integrations, or rewards logic;
- Use automated bots, modified APKs, or exploits to bypass game or ad mechanisms.

3. VIRTUAL ITEMS & IN-GAME CURRENCY
Coins, cash ($), outfits, characters, ranks, and daily mission rewards inside Sigmex India: Battle Royale are purely virtual entertainment items with zero real-world monetary value. They cannot be redeemed for real money, transferred to other users, or carried outside the app. Progress is stored locally on your device and may be lost if you clear app data or uninstall the game.

4. ADVERTISING & THIRD-PARTY LINKS
The app is free to play and supported by Google AdMob advertisements (Banner, Interstitial, Rewarded Interstitial, Rewarded Video, App Open, and Native ads). The More Games directory and legal dialogs may contain links to Google Play Store listings or https://pycode1.vercel.app/. Third-party services and websites operate under their own terms and privacy policies.

5. INTELLECTUAL PROPERTY
All original branding, UI layouts, code, and game configurations associated with Sigmex India: Battle Royale remain the property of Ashish Solanki and respective third-party asset licensors listed under Settings > SYSTEM > MODEL CREDITS & LICENSES.

6. DISCLAIMER & LIMITATION OF LIABILITY
Sigmex India: Battle Royale is provided on an "AS IS" and "AS AVAILABLE" basis without warranties of any kind. To the maximum extent permitted by applicable law, Ashish Solanki is not liable for indirect, incidental, or consequential damages, including loss of local game progress or device incompatibility.

7. UPDATES & CHANGES
We may update gameplay, ad placements, or these Terms from time to time. Continued use of the application after an update constitutes acceptance of the revised Terms.

8. CONTACT
Developer: Ashish Solanki
Email: multitaskerjaa8@gmail.com
Website: https://pycode1.vercel.app/
Online Terms: https://pycode1.vercel.app/term-service.html"""

    fun showPrivacy(act: Activity) {
        val tv = TextView(act).apply { text = TEXT; textSize = 13f; setPadding(40, 30, 40, 30) }
        val sv = ScrollView(act).apply { addView(tv) }
        val b = AlertDialog.Builder(act).setTitle("Privacy Policy").setView(sv).setPositiveButton("OK", null)
        if (PRIVACY_POLICY_URL.startsWith("https://")) {
            b.setNeutralButton("OPEN ONLINE VERSION") { _, _ ->
                try { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL))) } catch (_: Throwable) { }
            }
        }
        b.show()
    }

    fun showTerms(act: Activity) {
        val tv = TextView(act).apply { text = TERMS_TEXT; textSize = 13f; setPadding(40, 30, 40, 30) }
        val sv = ScrollView(act).apply { addView(tv) }
        val b = AlertDialog.Builder(act).setTitle("Terms of Service").setView(sv).setPositiveButton("OK", null)
        if (TERMS_URL.startsWith("https://")) {
            b.setNeutralButton("OPEN ONLINE VERSION") { _, _ ->
                try { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TERMS_URL))) } catch (_: Throwable) { }
            }
        }
        b.show()
    }

    fun contactSupport(act: Activity) {
        AlertDialog.Builder(act).setTitle("Contact / Support")
            .setMessage("Developer: $DEVELOPER_NAME\nWebsite: $WEBSITE_URL\nEmail: $SUPPORT_EMAIL\n\nPlease mention Sigmex India: Battle Royale (v3.1.0) when reaching out.")
            .setPositiveButton("SEND EMAIL") { _, _ ->
                try {
                    val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL"))
                    i.putExtra(Intent.EXTRA_SUBJECT, "Sigmex India: Battle Royale support")
                    act.startActivity(i)
                } catch (_: Throwable) {
                    Toast.makeText(act, "No email app found. Write to $SUPPORT_EMAIL", Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton("WEBSITE") { _, _ ->
                try { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(WEBSITE_URL))) } catch (_: Throwable) { }
            }
            .setNegativeButton("CLOSE", null).show()
    }

    fun adPrivacyChoices(act: Activity) {
        if (ConsentManager.privacyOptionsRequired(act)) {
            ConsentManager.showPrivacyOptions(act)
        } else {
            AlertDialog.Builder(act).setTitle("Data & Privacy Settings")
                .setMessage("No ad-consent choice is required in your region right now. If it becomes required, this button opens the Google consent settings.")
                .setPositiveButton("OK", null).show()
        }
    }

    /** Wipes ALL app data (progress, name, settings, album) and closes the game - works like Android's "Clear storage". */
    fun confirmDeleteAll(act: Activity) {
        AlertDialog.Builder(act).setTitle("Delete all my data?")
            .setMessage("This erases your name, ID, coins, cash ($), outfits, settings and photos from this device. It cannot be undone.")
            .setPositiveButton("DELETE") { _, _ ->
                try {
                    val am = act.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                    if (!am.clearApplicationUserData()) Toast.makeText(act, "Could not delete. Use Android Settings > Apps > Sigmex India > Storage > Clear storage.", Toast.LENGTH_LONG).show()
                } catch (_: Throwable) {
                    Toast.makeText(act, "Use Android Settings > Apps > Sigmex India > Storage > Clear storage.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("CANCEL", null).show()
    }
}
