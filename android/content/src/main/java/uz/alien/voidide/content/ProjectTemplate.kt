package uz.alien.voidide.content

import org.json.JSONObject

/**
 * What a new project starts with: a small working program the learner grows, not a framework
 * scaffold. Read from `content/<language>/templates/<id>/template.json`:
 *
 * ```
 * {
 *   "order": 3,                      // place in the list
 *   "icon": "bot",                   // the app's icon for it: console, canvas, bot, web, javascript, page
 *   "emoji": "🚀",                   // a sample's picture in the list (optional)
 *   "title": "Telegram bot",
 *   "about": "A bot that answers in Telegram (aiogram)",   // one line, in the list
 *   "name": "Telegram bot",          // the new project's name, unless the learner types one
 *   "intro": "The bot runs on this phone...",              // the start dialog's words
 *   "ask": [                         // what the start dialog asks besides the name (optional)
 *     { "key": "BOT_TOKEN", "file": ".env", "label": "Bot token", "hint": "123456:ABC…" }
 *   ],
 *   "files": { "main.py": "main.py", ".env": "dot.env" }
 * }
 * ```
 *
 * [files] maps a path in the project to the asset next to template.json. They differ for names
 * starting with "." (.env): Android leaves such files out of the APK, so they are stored as "dot...".
 */
data class ProjectTemplate(
    val id: String,
    val order: Int,
    val icon: String,
    /** A sample's picture in the list, or "". */
    val emoji: String,
    val title: String,
    val about: String,
    val defaultName: String,
    val intro: String,
    val asks: List<Ask>,
    val files: Map<String, String>,
    /** Where it is: [ContentRepository.TEMPLATES], or "samples/<collection>" for a sample. */
    val folder: String = ContentRepository.TEMPLATES,
) {
    /** A value the start dialog asks for, written as `KEY=value` into [file] (e.g. .env). */
    data class Ask(val key: String, val file: String, val label: String, val hint: String)

    companion object {
        /** [json] is template.json (sample.json) of the template in folder [id] of [folder]. */
        fun parse(id: String, json: String, folder: String = ContentRepository.TEMPLATES): ProjectTemplate {
            val o = JSONObject(json)
            val files = o.getJSONObject("files")
            val asks = o.optJSONArray("ask")
            return ProjectTemplate(
                id = id,
                order = o.optInt("order", Int.MAX_VALUE),
                icon = o.optString("icon", id),
                emoji = o.optString("emoji"),
                title = o.getString("title"),
                about = o.optString("about"),
                defaultName = o.optString("name").ifEmpty { o.getString("title") },
                intro = o.optString("intro"),
                asks = (0 until (asks?.length() ?: 0)).map { i ->
                    val a = asks!!.getJSONObject(i)
                    Ask(a.getString("key"), a.getString("file"), a.optString("label", a.getString("key")), a.optString("hint"))
                },
                files = files.keys().asSequence().associateWith { files.getString(it) },
                folder = folder,
            )
        }

        /**
         * [files] with the start dialog's [answers] (key -> value) put in: `KEY=` lines get the
         * value, a key not there yet is added at the end. Blank answers change nothing.
         */
        fun answered(files: Map<String, String>, asks: List<Ask>, answers: Map<String, String>): Map<String, String> {
            val out = files.toMutableMap()
            for (ask in asks) {
                val value = answers[ask.key]?.trim().orEmpty()
                if (value.isEmpty()) continue
                val text = out[ask.file].orEmpty()
                val line = Regex("""(?m)^${Regex.escape(ask.key)}=.*$""")
                out[ask.file] = if (line.containsMatchIn(text)) text.replace(line, "${ask.key}=$value")
                else text + (if (text.isEmpty() || text.endsWith("\n")) "" else "\n") + "${ask.key}=$value\n"
            }
            return out
        }
    }
}
