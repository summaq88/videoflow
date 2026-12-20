package com.videoflow.pro.core

/** Turns yt-dlp error output into one clear reason the app can show (and translate). */
enum class ErrorKind(val retryable: Boolean = false) {
    PRIVATE, MEMBERS_ONLY, LOGIN_REQUIRED, AGE_RESTRICTED, BOT_CHECK, DRM, LIVE, UNSUPPORTED, NOT_FOUND,
    RATE_LIMITED(true), GEO_BLOCKED, IP_BLOCKED, FORBIDDEN_403(true), NETWORK(true), NO_ALLOWED_NETWORK(true),
    STORAGE, ENGINE, TIMEOUT(true), NO_MOBILE_DATA, UNKNOWN
}

object Errors {
    private val rules: List<Pair<Regex, ErrorKind>> = listOf(
        Regex("drm|widevine|playready", RegexOption.IGNORE_CASE) to ErrorKind.DRM,
        Regex("private video|this video is private|this account is private|is private\\b", RegexOption.IGNORE_CASE) to ErrorKind.PRIVATE,
        Regex("members-only|join this channel|available to this channel's members", RegexOption.IGNORE_CASE) to ErrorKind.MEMBERS_ONLY,
        Regex("confirm your age|age-restricted|inappropriate for some users|can't be seen by certain audiences|age verification", RegexOption.IGNORE_CASE) to ErrorKind.AGE_RESTRICTED,
        Regex("confirm you.?re not a bot", RegexOption.IGNORE_CASE) to ErrorKind.BOT_CHECK,
        Regex("is live|live event will begin|premieres in|this live event", RegexOption.IGNORE_CASE) to ErrorKind.LIVE,
        Regex("ip address is blocked|your ip", RegexOption.IGNORE_CASE) to ErrorKind.IP_BLOCKED,
        Regex("not available in your country|geo.?restrict|not available from your location", RegexOption.IGNORE_CASE) to ErrorKind.GEO_BLOCKED,
        Regex("login required|log in to|sign in|logged-in|registered users|account authentication|requires authentication|--cookies|only works when logged", RegexOption.IGNORE_CASE) to ErrorKind.LOGIN_REQUIRED,
        Regex("unsupported url|no suitable extractor", RegexOption.IGNORE_CASE) to ErrorKind.UNSUPPORTED,
        Regex("http error 429|too many requests|rate.?limit", RegexOption.IGNORE_CASE) to ErrorKind.RATE_LIMITED,
        Regex("http error 403|403: forbidden", RegexOption.IGNORE_CASE) to ErrorKind.FORBIDDEN_403,
        Regex("no video formats found|no video could be found|there is no video|no video found|http error 404|not found|unavailable|has been removed|does not exist|deleted", RegexOption.IGNORE_CASE) to ErrorKind.NOT_FOUND,
        Regex("no space left|enospc|disk full|permission denied.*storage", RegexOption.IGNORE_CASE) to ErrorKind.STORAGE,
        Regex("timed out|timeout", RegexOption.IGNORE_CASE) to ErrorKind.TIMEOUT,
        Regex("errno 7|errno -2|errno 101|errno 104|errno 110|errno 111|errno 113|connection (reset|refused|aborted)|network is unreachable|temporary failure|getaddrinfo|name resolution|ssl|incomplete read|remote end closed|503 service unavailable.*proxy|tunnel connection failed|proxyerror|unable to connect to proxy", RegexOption.IGNORE_CASE) to ErrorKind.NETWORK,
    )

    fun classify(text: String?): ErrorKind {
        val t = text ?: return ErrorKind.UNKNOWN
        // yt-dlp prints the final cause on the last ERROR: line; classify that first.
        val last = t.lines().lastOrNull { it.contains("ERROR:") } ?: t
        for ((re, kind) in rules) if (re.containsMatchIn(last)) return kind
        for ((re, kind) in rules) if (re.containsMatchIn(t)) return kind
        return ErrorKind.UNKNOWN
    }

    /** Short technical detail for the "unknown" case. */
    fun detail(text: String?): String {
        val t = text ?: return ""
        val line = t.lines().lastOrNull { it.contains("ERROR:") } ?: t.lines().lastOrNull { it.isNotBlank() } ?: ""
        return line.replace(Regex("""^.*?ERROR:\s*(\[[^\]]+\]\s*)?([\w-]+:\s*)?"""), "")
            .replace(Regex("""\s*(Use --cookies|See\s+https?://).*$"""), "").trim().take(220)
    }
}
