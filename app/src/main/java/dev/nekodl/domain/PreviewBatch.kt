package dev.nekodl

/** Keep the public retry address attached to the preview even when earlier slides are skipped. */
data class PreviewItem(val preview: Preview, val queueUrl: String, val selected: Boolean) {
    val available get() = preview.error == null
}

class PreviewBatch private constructor(val items: List<PreviewItem>) {
    val chosen = items.filter { it.selected && it.available }
    val media = chosen.map { it.preview }.filterNot { it.photo }
    val availableCount = items.count { it.available }
    val allSelected = availableCount > 0 && chosen.size == availableCount
    val isPhotoAlbum = items.size > 1 && items.all {
        it.preview.photo && it.preview.source.slide != null &&
            it.preview.source.url == items.first().preview.source.url
    }

    fun canQueue(quality: Quality) = chosen.isNotEmpty() &&
        media.all { it.variants.isEmpty() || it.variant(quality) != null }

    fun withCover(index: Int, path: String) = PreviewBatch(items.mapIndexed { i, item ->
        if (i == index) item.copy(preview = item.preview.copy(cover = path)) else item
    })

    fun set(index: Int, enabled: Boolean) = PreviewBatch(items.mapIndexed { i, item ->
        if (index == i && item.available) item.copy(selected = enabled) else item
    })

    fun selectAll(enabled: Boolean) = PreviewBatch(items.map {
        it.copy(selected = enabled && it.available)
    })

    companion object {
        val Empty = PreviewBatch(emptyList())

        fun from(lines: List<String>, groups: List<List<Preview>>): PreviewBatch {
            require(lines.size == groups.size)
            return PreviewBatch(groups.flatMapIndexed { index, group ->
                val original = lines[index]
                val requested = Links.parse(original)?.slide
                group.map { preview ->
                    val slide = preview.source.slide
                    PreviewItem(preview, preview.source.queueUrl(original),
                        preview.error == null && (requested == null || slide == null || requested == slide))
                }
            })
        }
    }
}
