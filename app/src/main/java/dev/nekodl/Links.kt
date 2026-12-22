package dev.nekodl

import java.net.URI

/** The optional public carousel index survives retries without persisting any CDN URL. */
data class Source(val url: String, val platform: String? = null, val slide: Int? = null) {
    fun queueUrl(original: String): String =
        if (platform == "Instagram" && slide != null) "$url?img_index=$slide" else original
}

object Links {
    private val youtubeId = Regex("[a-zA-Z0-9_-]{11}")
    private val instagramPath = Regex("/(?:[a-zA-Z0-9_.]+/)?(reels?|p|tv)/([a-zA-Z0-9_-]{3,64})")
    private val instagramShare = Regex("/share/(?:p/|reel/)?[a-zA-Z0-9_-]{3,64}")
    private val tiktokVideo = Regex("/(?:@[a-zA-Z0-9_.-]{1,128}|share)/video/[0-9]{10,22}")
    private val shortId = Regex("[a-zA-Z0-9_-]{4,64}")
    private val shared = Regex("""https://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    fun fromShare(text: String): String? {
        if (text.length > 32768) return null
        val link = shared.find(text)?.value ?: return null
        return link.takeIf { it.length <= 8192 }
    }

    fun parse(text: String): Source? {
        val value = text.trim()
        if (value.length !in 9..8192) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", true) || uri.rawUserInfo != null || uri.host == null) return null
        val host = uri.host.lowercase()
        val path = uri.rawPath.trimEnd('/')
        fun parameter(name: String) = uri.rawQuery?.split('&')?.firstOrNull {
            it.startsWith("$name=")
        }?.substringAfter('=')
        if (uri.port != -1 && uri.port != 443) return Source(value)
        when (host) {
            "instagram.com", "www.instagram.com", "m.instagram.com" -> {
                val index = parameter("img_index")?.let { it.toIntOrNull()?.takeIf { n -> n in 1..20 } ?: return null }
                if (instagramShare.matches(path))
                    return Source("https://www.instagram.com$path/", "Instagram", index)
                val match = instagramPath.matchEntire(path) ?: return null
                val type = match.groupValues[1].removeSuffix("s")
                val id = match.groupValues[2]
                return Source("https://www.instagram.com/$type/$id/", "Instagram", index)
            }
            "vm.tiktok.com", "vt.tiktok.com" -> {
                if (!shortId.matches(path.removePrefix("/"))) return null
                return Source("https://$host$path/", "TikTok")
            }
            "www.tiktok.com", "tiktok.com", "m.tiktok.com" -> {
                if (tiktokVideo.matches(path)) return Source("https://www.tiktok.com$path", "TikTok")
                if (path.startsWith("/t/") && shortId.matches(path.removePrefix("/t/")))
                    return Source("https://www.tiktok.com$path/", "TikTok")
                val id = path.removePrefix("/v/").removeSuffix(".html")
                if (path.startsWith("/v/") && id.matches(Regex("[0-9]{10,22}")))
                    return Source("https://www.tiktok.com/share/video/$id", "TikTok")
                return null
            }
            "youtu.be", "www.youtu.be", "youtube.com", "www.youtube.com",
            "m.youtube.com", "music.youtube.com" -> {
                val id = when {
                    host.endsWith("youtu.be") -> path.removePrefix("/")
                    path == "/watch" -> parameter("v")
                    path.substringBeforeLast('/') in setOf("/shorts", "/embed", "/live") ->
                        path.substringAfterLast('/')
                    else -> null
                }
                if (id == null || !youtubeId.matches(id)) return null
                return Source("https://www.youtube.com/watch?v=$id", "YouTube")
            }
            else -> return Source(value)
        }
    }
}
