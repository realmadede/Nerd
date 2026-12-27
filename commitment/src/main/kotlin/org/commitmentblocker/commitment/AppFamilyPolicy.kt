package org.commitmentblocker.commitment

/**
 * Groups alternate/Lite/mod/third-party client apps and companion web domains under one
 * canonical family so users cannot bypass a daily app limit by installing a sibling app
 * (e.g., `com.instagram.lite` after `com.instagram.android` hits its limit) or opening
 * the mobile website in a browser.
 */
data class AppFamily(
    val id: String,
    val displayName: String,
    val packages: Set<String>,
    val packageKeywords: Set<String>,
    val labelKeywords: Set<String>,
    val companionDomains: Set<String>
)

object AppFamilyPolicy {

    val FAMILIES: List<AppFamily> = listOf(
        // Threads MUST precede Instagram because its package starts with `com.instagram.barcelona`
        AppFamily(
            id = "threads",
            displayName = "Threads",
            packages = setOf("com.instagram.barcelona"),
            packageKeywords = setOf("instagram.barcelona"),
            labelKeywords = setOf("threads"),
            companionDomains = setOf("threads.net", "threads.com")
        ),
        AppFamily(
            id = "instagram",
            displayName = "Instagram",
            packages = setOf(
                "com.instagram.android",
                "com.instagram.lite",
                "com.instander.android",
                "com.aeroinsta.android",
                "com.honista.app",
                "com.instapro.app",
                "com.gbinsta.android",
                "com.barinsta.app"
            ),
            packageKeywords = setOf("instagram", "instander", "aeroinsta", "honista", "instapro"),
            labelKeywords = setOf("instagram", "instander", "aeroinsta", "honista"),
            companionDomains = setOf("instagram.com", "instagr.am")
        ),
        AppFamily(
            id = "tiktok",
            displayName = "TikTok",
            packages = setOf(
                "com.zhiliaoapp.musically",
                "com.zhiliaoapp.musically.go",
                "com.ss.android.ugc.trill",
                "com.ss.android.ugc.trill.go",
                "com.ss.android.ugc.aweme",
                "com.ss.android.ugc.aweme.lite"
            ),
            packageKeywords = setOf("musically", "tiktok", "ugc.trill", "ugc.aweme"),
            labelKeywords = setOf("tiktok"),
            companionDomains = setOf("tiktok.com")
        ),
        // YouTube video clients only (deliberately excludes YouTube Music, YT Studio, YT Kids)
        AppFamily(
            id = "youtube",
            displayName = "YouTube",
            packages = setOf(
                "com.google.android.youtube",
                "com.google.android.apps.youtube.mango",
                "app.revanced.android.youtube",
                "app.rvx.android.youtube",
                "com.vanced.android.youtube",
                "org.schabi.newpipe",
                "org.polymorphicshade.newpipe",
                "com.liskovsoft.smarttubetv.beta"
            ),
            packageKeywords = setOf("revanced", "newpipe", "vanced.android.youtube"),
            labelKeywords = setOf("newpipe", "revanced"),
            companionDomains = setOf("youtube.com", "youtu.be")
        ),
        AppFamily(
            id = "facebook",
            displayName = "Facebook",
            packages = setOf(
                "com.facebook.katana",
                "com.facebook.lite",
                "com.facebook.wakizashi"
            ),
            packageKeywords = setOf("facebook.katana", "facebook.lite"),
            labelKeywords = setOf("facebook"),
            companionDomains = setOf("facebook.com", "fb.com")
        ),
        AppFamily(
            id = "x_twitter",
            displayName = "X",
            packages = setOf(
                "com.twitter.android",
                "com.twitter.android.lite",
                "com.x.android"
            ),
            packageKeywords = setOf("twitter"),
            labelKeywords = setOf("twitter"),
            companionDomains = setOf("x.com", "twitter.com")
        ),
        AppFamily(
            id = "reddit",
            displayName = "Reddit",
            packages = setOf(
                "com.reddit.frontpage",
                "com.rubenmayayo.reddit",
                "free.reddit.news",
                "reddit.news",
                "com.laurencedawson.reddit_sync",
                "ml.docilealligator.infinityforreddit",
                "com.andrewshu.android.reddit"
            ),
            packageKeywords = setOf("reddit"),
            labelKeywords = setOf("reddit"),
            companionDomains = setOf("reddit.com", "old.reddit.com", "redd.it")
        ),
        AppFamily(
            id = "snapchat",
            displayName = "Snapchat",
            packages = setOf("com.snapchat.android"),
            packageKeywords = setOf("snapchat"),
            labelKeywords = setOf("snapchat"),
            companionDomains = setOf("snapchat.com", "web.snapchat.com")
        ),
        AppFamily(
            id = "twitch",
            displayName = "Twitch",
            packages = setOf(
                "tv.twitch.android.app",
                "com.bttv.android",
                "com.fgl27.twitch"
            ),
            packageKeywords = setOf("twitch"),
            labelKeywords = setOf("twitch"),
            companionDomains = setOf("twitch.tv")
        ),
        AppFamily(
            id = "pinterest",
            displayName = "Pinterest",
            packages = setOf("com.pinterest", "com.pinterest.twa"),
            packageKeywords = setOf("pinterest"),
            labelKeywords = setOf("pinterest"),
            companionDomains = setOf("pinterest.com")
        ),
        AppFamily(
            id = "telegram",
            displayName = "Telegram",
            packages = setOf(
                "org.telegram.messenger",
                "org.telegram.messenger.web",
                "org.thunderdog.challegram",
                "org.telegram.plus",
                "nekox.messenger"
            ),
            packageKeywords = setOf("telegram"),
            labelKeywords = setOf("telegram"),
            companionDomains = setOf("web.telegram.org", "t.me")
        )
    )

    /** App stores blocked unconditionally when the optional "Block new app installs" guard is active. */
    val APP_STORE_PACKAGES: Set<String> = setOf(
        "com.android.vending",              // Google Play Store
        "com.sec.android.app.samsungapps",  // Samsung Galaxy Store
        "com.amazon.venezia",               // Amazon Appstore
        "com.xiaomi.mipicks",               // Xiaomi GetApps
        "com.huawei.appmarket",             // Huawei AppGallery
        "com.heytap.market",                // OPPO / OnePlus App Market
        "com.oppo.market",
        "com.bbk.appstore",                 // Vivo V-Appstore
        "org.fdroid.fdroid",                // F-Droid
        "com.aurora.store",                 // Aurora Store
        "com.apkpure.aegon",                // APKPure
        "com.uptodown"                      // Uptodown
    )

    val PACKAGE_INSTALLER_PACKAGES: Set<String> = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.oplus.appdetail",
        "com.coloros.appdetail",
        "com.oneplus.packageinstaller",
        "com.vivo.packageinstaller"
    )

    private val INSTALL_ACTION_TERMS = listOf(
        "do you want to install",
        "install this app",
        "install an update",
        "installing…",
        "installing...",
        "install anyway"
    )

    private val UNINSTALL_ACTION_TERMS = listOf(
        "do you want to uninstall",
        "uninstall this app",
        "uninstall"
    )

    private val GENERIC_PACKAGE_SEGMENTS = setOf(
        "com", "org", "net", "io", "tv", "co", "me", "app", "apps", "android",
        "mobile", "lite", "go", "mini", "pro", "plus", "free", "beta", "web",
        "client", "official", "google", "sec", "samsung", "miui", "huawei", "main",
        "facebook", "meta", "microsoft", "amazon", "adobe", "yahoo", "apple",
        "xiaomi", "oplus", "coloros", "oneplus", "oppo", "heytap", "vivo", "bbk",
        "motorola", "sony", "nothing", "mozilla", "opera", "brave", "supercell",
        "ubercab", "mihoyo", "tencent", "ea", "activision", "zynga"
    )

    private val LABEL_VARIANT_SUFFIXES = setOf(
        "lite", "go", "mini", "beta", "pro", "plus", "web", "app", "mobile", "hd", "free"
    )

    /** Resolves the curated [AppFamily] for [packageName] and optional launcher [appLabel], or null. */
    fun familyFor(packageName: String, appLabel: String? = null): AppFamily? {
        val pkgLower = packageName.trim().lowercase()
        if (pkgLower.isEmpty()) return null

        // 1. Exact known package match first (prevents e.g. com.instagram.barcelona matching instagram keyword)
        FAMILIES.firstOrNull { pkgLower in it.packages }?.let { return it }

        // 2. Curated package keyword match
        FAMILIES.firstOrNull { family ->
            family.packageKeywords.any { kw -> pkgLower.contains(kw) }
        }?.let { return it }

        // 3. Curated label keyword match (for obscure clones/mods like "Instagram Pro" or "TikTok Mod")
        val labelLower = appLabel?.trim()?.lowercase().orEmpty()
        if (labelLower.isNotEmpty()) {
            FAMILIES.firstOrNull { family ->
                family.labelKeywords.any { kw ->
                    labelLower == kw || labelLower.startsWith("$kw ") || labelLower.contains(" $kw")
                }
            }?.let { return it }
        }
        return null
    }

    /**
     * Resolves a candidate [packageName] (e.g., `com.instagram.lite`) to the matching active
     * [CommitmentAppRule] (e.g., `com.instagram.android`) so both share the exact same daily quota.
     */
    fun findMatchingRule(
        packageName: String,
        appLabel: String? = null,
        activeRules: List<CommitmentAppRule>,
        trackedLabels: Map<String, String> = emptyMap()
    ): CommitmentAppRule? {
        if (packageName.isBlank() || activeRules.isEmpty()) return null

        // 1. Exact package match
        activeRules.firstOrNull { it.packageName == packageName }?.let { return it }

        // 2. Curated App Family match — if the candidate belongs to a known curated family
        //    (e.g. Threads vs Instagram), match strictly within that family.
        val candidateFamily = familyFor(packageName, appLabel)
        if (candidateFamily != null) {
            return activeRules.firstOrNull { rule ->
                familyFor(rule.packageName, trackedLabels[rule.packageName])?.id == candidateFamily.id
            }
        }

        // 3. Dynamic heuristic fallback for any app not in the curated list:
        //    a) Same normalized base launcher label (e.g. "Spotify" <-> "Spotify Lite")
        val candidateBaseLabel = normalizeBaseLabel(appLabel)
        if (candidateBaseLabel.length >= 4) {
            activeRules.firstOrNull { rule ->
                val trackedBase = normalizeBaseLabel(trackedLabels[rule.packageName])
                trackedBase.length >= 4 && trackedBase == candidateBaseLabel
            }?.let { return it }
        }

        //    b) Same 2-segment vendor+brand package prefix (e.g., `com.snapchat.android` <-> `com.snapchat.lite`)
        val candidatePrefix = brandPackagePrefix(packageName)
        if (candidatePrefix != null) {
            activeRules.firstOrNull { rule ->
                brandPackagePrefix(rule.packageName) == candidatePrefix
            }?.let { return it }
        }

        return null
    }

    /**
     * Returns all installed sibling packages (excluding [rule.packageName] and any other
     * independently tracked packages in [allTrackedPackages]) that belong to the same family
     * or brand as [rule].
     */
    fun findInstalledSiblings(
        rule: CommitmentAppRule,
        ruleLabel: String?,
        installedApps: List<Pair<String, String>>,
        allTrackedPackages: Set<String> = emptySet()
    ): Set<String> {
        val rules = listOf(rule)
        val labels = if (!ruleLabel.isNullOrBlank()) mapOf(rule.packageName to ruleLabel) else emptyMap()
        return installedApps.mapNotNull { (pkg, label) ->
            if (pkg == rule.packageName || pkg in allTrackedPackages) return@mapNotNull null
            if (findMatchingRule(pkg, label, rules, labels) != null) pkg else null
        }.toSet()
    }

    /** Returns all companion web domains for a set of currently locked app rules. */
    fun companionDomainsFor(
        lockedRules: List<CommitmentAppRule>,
        trackedLabels: Map<String, String> = emptyMap()
    ): Set<String> {
        val domains = LinkedHashSet<String>()
        lockedRules.forEach { rule ->
            familyFor(rule.packageName, trackedLabels[rule.packageName])
                ?.companionDomains
                ?.let { domains.addAll(it) }
        }
        return domains
    }

    /**
     * Returns true when a PackageInstaller screen is prompting to install a new app/APK
     * (excluding Nerd's own update prompts and excluding app uninstall screens).
     */
    fun isBlockedInstallPrompt(
        packageName: String,
        screenTexts: List<String>,
        ownLabels: List<String> = emptyList(),
        extraInstallTerms: Collection<String> = emptyList(),
        extraUninstallTerms: Collection<String> = emptyList()
    ): Boolean {
        if (packageName in APP_STORE_PACKAGES) return true
        if (packageName !in PACKAGE_INSTALLER_PACKAGES) return false

        val normalized = screenTexts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return false

        val allUninstallTerms = (UNINSTALL_ACTION_TERMS + extraUninstallTerms.map { it.trim().lowercase() })
            .filter { it.length >= 2 }
            .distinct()
        val looksLikeUninstall = normalized.any { text ->
            allUninstallTerms.any { term -> text.contains(term) }
        }
        if (looksLikeUninstall) return false

        // Whole-word match for Nerd's own label so apps like "NerdWallet" or "Nerdle" cannot bypass
        val mentionsOwnApp = ownLabels.map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .any { lbl ->
                val pattern = Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(lbl) + "($|[^\\p{L}\\p{N}])")
                normalized.any { it == lbl || pattern.containsMatchIn(it) }
            }
        if (mentionsOwnApp) return false

        val allInstallTerms = (INSTALL_ACTION_TERMS + extraInstallTerms.map { it.trim().lowercase() })
            .filter { it.length >= 2 }
            .distinct()
        return normalized.any { text ->
            text == "install" || allInstallTerms.any { term -> text == term || text.contains(term) }
        }
    }

    internal fun normalizeBaseLabel(rawLabel: String?): String {
        if (rawLabel.isNullOrBlank()) return ""
        val tokens = rawLabel.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .toMutableList()
        while (tokens.size > 1 && tokens.last() in LABEL_VARIANT_SUFFIXES) {
            tokens.removeAt(tokens.lastIndex)
        }
        return tokens.joinToString(" ")
    }

    internal fun brandPackagePrefix(packageName: String): String? {
        val parts = packageName.trim().lowercase().split('.').filter { it.isNotEmpty() }
        if (parts.size < 3) return null
        val vendor = parts[0]
        val brand = parts[1]
        if (brand.length < 4 || brand in GENERIC_PACKAGE_SEGMENTS) return null
        return "$vendor.$brand"
    }
}
