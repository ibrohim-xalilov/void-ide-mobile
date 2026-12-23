package uz.alien.voidide.content

import org.json.JSONObject

/**
 * A set of samples on one theme (nanogame's games, ...), read from
 * `content/<language>/samples/<id>/collection.json`:
 *
 * ```
 * { "order": 1, "title": "Games", "about": "Made with nanogame: ..." }
 * ```
 */
data class SampleCollection(
    val id: String,
    val order: Int,
    val title: String,
    val about: String,
    /** In their order. */
    val samples: List<ProjectTemplate>,
) {
    /** What a draft of [sample] is known by ([uz.alien.voidide.content] has no store): "nanogame/stars". */
    fun key(sample: ProjectTemplate) = "$id/${sample.id}"

    companion object {
        fun parse(id: String, json: String, samples: List<ProjectTemplate>): SampleCollection {
            val o = JSONObject(json)
            return SampleCollection(id, o.optInt("order", Int.MAX_VALUE), o.getString("title"), o.optString("about"), samples)
        }
    }
}
