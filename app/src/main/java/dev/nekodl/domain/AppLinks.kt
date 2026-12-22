package dev.nekodl

/** External destinations are fixed. Never follow a URL supplied by release metadata. */
enum class AppLink(val address: String) {
    SUPPORT("https://buymeacoffee.com/kouxik"),
    PROFILE("https://github.com/kouxik"),
    REPOSITORY("https://github.com/kouxik/NekoDL"),
    RELEASE("https://github.com/kouxik/NekoDL/releases/latest")
}

sealed interface UpdateResult {
    data class New(val version: String) : UpdateResult
    data object Current : UpdateResult
    data object Unlisted : UpdateResult
    data object Limited : UpdateResult
    data object Failed : UpdateResult
}

// Android versions are three numeric components. Reject ambiguous tags and overflow.
private fun versionParts(value: String): List<Int>? {
    val fields = value.removePrefix("v").split('.')
    if (fields.size != 3) return null
    return fields.map {
        val n = it.toIntOrNull() ?: return null
        if (n < 0 || n.toString() != it) return null
        n
    }
}

fun compareRelease(installed: String, tag: String): UpdateResult {
    val current = versionParts(installed) ?: return UpdateResult.Failed
    val latest = versionParts(tag) ?: return UpdateResult.Failed
    for (i in current.indices) {
        if (latest[i] > current[i]) return UpdateResult.New(tag.removePrefix("v"))
        if (latest[i] < current[i]) break
    }
    return UpdateResult.Current
}
