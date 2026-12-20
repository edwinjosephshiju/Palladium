package com.example.data.adblock

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import com.example.data.prefs.ALL_UBOL_RULESETS
import com.example.data.prefs.UbolFilteringMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class UbolFilterEngine(private val context: Context) {

    private data class CompiledUrlRule(
        val priority: Int,
        val isAllow: Boolean,
        val domainAnchor: String?,
        val needle: String?,
        val regex: Regex?,
        val requestDomains: Set<String>,
        val excludedRequestDomains: Set<String>,
        val initiatorDomains: Set<String>,
        val excludedInitiatorDomains: Set<String>,
        val resourceTypes: Set<String>
    )

    private data class CompiledIndex(
        val blockedDomains: Set<String> = emptySet(),
        val allowedDomains: Set<String> = emptySet(),
        val urlRules: List<CompiledUrlRule> = emptyList(),
        val totalRuleCount: Int = 0
    )

    @Volatile
    private var activeIndex = CompiledIndex()

    @Volatile
    private var enabledRulesets: Map<String, Boolean> =
        ALL_UBOL_RULESETS.associate { it.id to true }

    private val blockedCounter = AtomicInteger(0)
    private val _blockedCount = MutableStateFlow(0)
    val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()

    private val _loadedRuleCount = MutableStateFlow(0)
    val loadedRuleCount: StateFlow<Int> = _loadedRuleCount.asStateFlow()

    private val firstPartyHosts = setOf("anisuge.tv", "www.anisuge.tv")
    private val authAndChallengeHosts = setOf(
        "accounts.google.com",
        "myaccount.google.com",
        "accounts.youtube.com",
        "apis.google.com",
        "oauth2.googleapis.com",
        "ssl.gstatic.com",
        "www.gstatic.com",
        "www.google.com",
        "challenges.cloudflare.com",
        "hcaptcha.com",
        "newassets.hcaptcha.com",
        "appleid.apple.com"
    )

    @Volatile
    var activeAppHost: String? = "anisuge.tv"

    @Volatile
    private var filteringMode: UbolFilteringMode = UbolFilteringMode.COMPLETE

    @Volatile
    private var trustedHosts: Set<String> = emptySet()

    @Volatile
    private var customBlockedDomains: Set<String> = emptySet()

    @Volatile
    private var customAllowedDomains: Set<String> = emptySet()

    @Volatile
    private var customCosmeticSelectors: List<String> = emptyList()

    fun applyDashboardConfig(
        mode: UbolFilteringMode,
        trusted: Set<String>,
        customRulesText: String
    ) {
        filteringMode = mode
        trustedHosts = trusted.map { it.trim().lowercase().removePrefix("www.") }
            .filter { it.isNotBlank() }
            .toSet()

        val blocked = HashSet<String>()
        val allowed = HashSet<String>()
        val cosmetics = ArrayList<String>()

        customRulesText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("# ")) return@forEach
            when {
                line.startsWith("##") -> {
                    val sel = line.removePrefix("##").trim()
                    if (sel.isNotEmpty() && sel.length < 200) {
                        cosmetics.add(sel)
                    }
                }
                line.startsWith("@@||") -> {
                    val dom = line.removePrefix("@@||").substringBefore('^').substringBefore('/').trim().lowercase()
                    if (dom.contains('.')) allowed.add(dom)
                }
                line.startsWith("||") -> {
                    val dom = line.removePrefix("||").substringBefore('^').substringBefore('/').trim().lowercase()
                    if (dom.contains('.')) blocked.add(dom)
                }
                line.contains('.') && !line.contains(' ') -> {
                    blocked.add(line.lowercase())
                }
            }
        }
        customBlockedDomains = blocked
        customAllowedDomains = allowed
        customCosmeticSelectors = cosmetics
    }

    suspend fun reloadRulesets(enabledMap: Map<String, Boolean>) = withContext(Dispatchers.Default) {
        enabledRulesets = enabledMap
        val blockedDomains = HashSet<String>(4096)
        val allowedDomains = HashSet<String>(256)
        val urlRules = ArrayList<CompiledUrlRule>(1024)
        var count = 0

        for (descriptor in ALL_UBOL_RULESETS) {
            if (enabledMap[descriptor.id] != true) continue
            val rules = loadRulesetFromDiskOrAssets(descriptor.id)
            for (rule in rules) {
                count++
                val cond = rule.condition
                val isAllow = rule.actionType == DnrActionType.ALLOW ||
                    rule.actionType == DnrActionType.ALLOW_ALL_REQUESTS

                // Fast-path pure domain-only rules into O(labels) HashSet
                val simpleDomain = extractSimpleDomainAnchor(cond.urlFilter)
                val hasComplexConstraints =
                    cond.excludedRequestDomains.isNotEmpty() ||
                        cond.initiatorDomains.isNotEmpty() ||
                        cond.excludedInitiatorDomains.isNotEmpty() ||
                        cond.resourceTypes.isNotEmpty() ||
                        cond.regexFilter != null

                if (simpleDomain != null && cond.requestDomains.isEmpty() && !hasComplexConstraints) {
                    if (isAllow) allowedDomains.add(simpleDomain) else blockedDomains.add(simpleDomain)
                    continue
                }

                if (cond.urlFilter == null && cond.regexFilter == null &&
                    cond.requestDomains.isNotEmpty() && !hasComplexConstraints
                ) {
                    if (isAllow) {
                        allowedDomains.addAll(cond.requestDomains)
                    } else {
                        blockedDomains.addAll(cond.requestDomains)
                    }
                    continue
                }

                val compiledRegex = compileConditionRegex(cond)
                val domainAnchor = simpleDomain
                val needle = if (domainAnchor == null && cond.urlFilter != null && compiledRegex == null) {
                    cond.urlFilter.lowercase()
                        .removePrefix("||")
                        .removePrefix("|")
                        .replace("^", "")
                        .replace("*", "")
                        .takeIf { it.length >= 3 }
                } else {
                    null
                }

                urlRules.add(
                    CompiledUrlRule(
                        priority = rule.priority,
                        isAllow = isAllow,
                        domainAnchor = domainAnchor,
                        needle = needle,
                        regex = compiledRegex,
                        requestDomains = cond.requestDomains,
                        excludedRequestDomains = cond.excludedRequestDomains,
                        initiatorDomains = cond.initiatorDomains,
                        excludedInitiatorDomains = cond.excludedInitiatorDomains,
                        resourceTypes = cond.resourceTypes
                    )
                )
            }
        }

        // Allow rules evaluate before block rules at equal/higher priority
        urlRules.sortWith(compareByDescending<CompiledUrlRule> { it.priority }.thenByDescending { it.isAllow })

        activeIndex = CompiledIndex(
            blockedDomains = blockedDomains,
            allowedDomains = allowedDomains,
            urlRules = urlRules,
            totalRuleCount = count
        )
        _loadedRuleCount.value = count
    }

    private fun loadRulesetFromDiskOrAssets(id: String): List<DnrRule> {
        val localDir = File(context.filesDir, "ubol_rules")
        val diskFile = File(localDir, "$id.json")
        if (diskFile.exists() && diskFile.length() > 2L) {
            runCatching {
                diskFile.inputStream().use { return UbolDnrParser.parseRuleset(it) }
            }
        }
        return runCatching {
            context.assets.open("ubol/$id.json").use { UbolDnrParser.parseRuleset(it) }
        }.getOrDefault(emptyList())
    }

    fun shouldBlockRequest(
        url: String,
        initiatorHost: String?,
        isMainFrame: Boolean,
        resourceTypeHint: String? = null,
        extraFirstPartyHost: String? = null
    ): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false

        if (filteringMode == UbolFilteringMode.NO_FILTERING) return false

        val host = uri.host?.lowercase() ?: return false
        val lowerInit = initiatorHost?.lowercase()

        // Respect user's Trusted Sites allowlist (both target and initiator site)
        if (matchesAnyDomain(host, trustedHosts)) return false
        if (lowerInit != null && matchesAnyDomain(lowerInit, trustedHosts)) return false

        val index = activeIndex

        // Never block core first-party anisuge.tv, the scoped web app host, or OAuth/CAPTCHA authentication flows
        val scopedHost = extraFirstPartyHost?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
        val isFirstParty = matchesAnyDomain(host, firstPartyHosts) ||
            (scopedHost != null && matchesDomain(host, scopedHost))
        if (isFirstParty && isMainFrame) return false
        if (matchesAnyDomain(host, authAndChallengeHosts)) return false

        if (matchesAnyDomain(host, customAllowedDomains)) return false
        if (matchesAnyDomain(host, customBlockedDomains)) return true

        if (matchesAnyDomain(host, index.allowedDomains)) return false

        val lowerUrl = url.lowercase()

        for (rule in index.urlRules) {
            if (rule.resourceTypes.isNotEmpty() && resourceTypeHint != null) {
                if (resourceTypeHint !in rule.resourceTypes) continue
            }
            if (rule.excludedRequestDomains.isNotEmpty() && matchesAnyDomain(host, rule.excludedRequestDomains)) {
                continue
            }
            if (rule.requestDomains.isNotEmpty() && !matchesAnyDomain(host, rule.requestDomains)) {
                continue
            }
            if (rule.initiatorDomains.isNotEmpty() && (lowerInit == null || !matchesAnyDomain(lowerInit, rule.initiatorDomains))) {
                continue
            }
            if (rule.excludedInitiatorDomains.isNotEmpty() && lowerInit != null && matchesAnyDomain(lowerInit, rule.excludedInitiatorDomains)) {
                continue
            }

            val matched = when {
                rule.domainAnchor != null -> matchesDomain(host, rule.domainAnchor)
                rule.regex != null -> rule.regex.containsMatchIn(lowerUrl)
                rule.needle != null -> lowerUrl.contains(rule.needle)
                else -> rule.requestDomains.isNotEmpty()
            }
            if (matched) {
                return !rule.isAllow
            }
        }

        if (!isFirstParty && matchesAnyDomain(host, index.blockedDomains)) {
            return true
        }

        return false
    }

    fun shouldBlockPopupOrRedirect(
        targetUrl: String,
        extraFirstPartyHost: String? = null
    ): Boolean {
        val uri = runCatching { Uri.parse(targetUrl) }.getOrNull() ?: return true
        if (uri.host.isNullOrBlank()) return true
        if (isFirstPartyHost(targetUrl, extraFirstPartyHost)) return false
        val initHost = extraFirstPartyHost?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
            ?: activeAppHost?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
            ?: "anisuge.tv"
        if (shouldBlockRequest(targetUrl, initHost, isMainFrame = false, resourceTypeHint = "sub_frame", extraFirstPartyHost = extraFirstPartyHost)) {
            return true
        }
        return false
    }

    fun isFirstPartyHost(url: String, extraFirstPartyHost: String? = null): Boolean {
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
        if (matchesAnyDomain(host, firstPartyHosts)) return true
        val active = (extraFirstPartyHost ?: activeAppHost)
            ?.lowercase()
            ?.removePrefix("www.")
            ?.takeIf { it.isNotBlank() }
        return active != null && matchesDomain(host, active)
    }

    fun isInAppAuthHost(url: String): Boolean {
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
        return matchesAnyDomain(host, authAndChallengeHosts)
    }

    fun recordBlocked() {
        _blockedCount.value = blockedCounter.incrementAndGet()
    }

    fun createEmptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            204,
            "No Content",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    fun getCosmeticCss(): String {
        if (filteringMode == UbolFilteringMode.NO_FILTERING || filteringMode == UbolFilteringMode.BASIC) {
            return ""
        }
        val overlaysEnabled = enabledRulesets["annoyances-overlays"] == true
        val cookiesEnabled = enabledRulesets["annoyances-cookies"] == true
        val widgetsEnabled = enabledRulesets["annoyances-widgets"] == true
        val customEnabled = enabledRulesets["anisuge-custom"] == true

        val sb = StringBuilder()
        if (customCosmeticSelectors.isNotEmpty()) {
            sb.append(customCosmeticSelectors.joinToString(", "))
            sb.append(" { display: none !important; visibility: hidden !important; }\n")
        }
        if (customEnabled || enabledRulesets["default"] == true) {
            sb.append(
                """
                ins.adsbygoogle, .adsbygoogle, [id^="ad-"], [class*="ad-banner"],
                [class*="popunder"], [id*="popunder"],
                iframe[src*="nekostream"], iframe[src*="doubleclick"],
                iframe[src*="googlesyndication"], iframe[src*="adsterra"],
                iframe[src*="exoclick"], iframe[src*="propellerads"],
                iframe[src*="popads"], iframe[src*="popcash"], iframe[src*="hilltopads"],
                a[target="_blank"][style*="position: fixed"][style*="inset: 0"] {
                  display: none !important;
                  visibility: hidden !important;
                  pointer-events: none !important;
                  height: 0 !important;
                }
                """.trimIndent()
            )
        }
        if (cookiesEnabled) {
            sb.append(
                """
                #onetrust-consent-sdk, .cc-window, .cookie-banner, #cookie-notice {
                  display: none !important;
                }
                """.trimIndent()
            )
        }
        if (widgetsEnabled) {
            sb.append(
                """
                .sharethis-inline-share-buttons, .st-sticky-share-buttons, #st-1, #st-2 {
                  display: none !important;
                }
                """.trimIndent()
            )
        }
        if (overlaysEnabled) {
            sb.append(
                """
                .fc-ab-root, .fc-dialog-overlay {
                  display: none !important;
                }
                """.trimIndent()
            )
        }
        return sb.toString()
    }

    private fun extractSimpleDomainAnchor(urlFilter: String?): String? {
        if (urlFilter == null) return null
        if (!urlFilter.startsWith("||")) return null
        val trimmed = urlFilter.removePrefix("||")
        val clean = if (trimmed.endsWith("^")) trimmed.dropLast(1) else trimmed
        if (clean.contains('/') || clean.contains('*') || clean.contains('^') || clean.contains('?')) {
            return null
        }
        return clean.lowercase().takeIf { it.contains('.') }
    }

    private fun compileConditionRegex(cond: DnrCondition): Regex? {
        if (!cond.regexFilter.isNullOrBlank()) {
            return runCatching {
                val opts = if (cond.isUrlFilterCaseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                Regex(cond.regexFilter, opts)
            }.getOrNull()
        }
        val uf = cond.urlFilter ?: return null
        if (!uf.contains('*') && !uf.contains('^') && !uf.startsWith("|")) return null
        if (extractSimpleDomainAnchor(uf) != null) return null

        val regexStr = buildString {
            var idx = 0
            if (uf.startsWith("||")) {
                append("^https?://([^/]+\\.)?")
                idx = 2
            } else if (uf.startsWith("|")) {
                append("^")
                idx = 1
            }
            for (i in idx until uf.length) {
                when (val ch = uf[i]) {
                    '*' -> append(".*")
                    '^' -> append("([/?#:&=]|$)")
                    '.', '+', '?', '(', ')', '[', ']', '{', '}', '\\', '$', '|' -> {
                        append('\\')
                        append(ch)
                    }
                    else -> append(ch)
                }
            }
        }
        return runCatching {
            val opts = if (cond.isUrlFilterCaseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            Regex(regexStr, opts)
        }.getOrNull()
    }

    private fun matchesAnyDomain(host: String, domainSet: Set<String>): Boolean {
        if (domainSet.isEmpty()) return false
        var current = host
        while (true) {
            if (current in domainSet) return true
            val dotIdx = current.indexOf('.')
            if (dotIdx < 0 || dotIdx + 1 >= current.length) return false
            current = current.substring(dotIdx + 1)
        }
    }

    private fun matchesDomain(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }
}
