package uz.alien.voidide.runner

/**
 * Files the in-app browser serves from the APK instead of the internet.
 *
 * FastAPI's /docs page loads Swagger UI from cdn.jsdelivr.net and a favicon
 * from fastapi.tiangolo.com. Serving them from assets/swagger
 * (tools/fetch_swagger.py) makes /docs work offline and load fast.
 */
object OfflineAssets {

    /** [then]: another asset served right after this one, as one file (our additions to it). */
    data class Asset(val path: String, val mimeType: String, val then: String? = null)

    private const val SWAGGER_PREFIX = "/npm/swagger-ui-dist@"

    /** The asset for [url], or null to load it normally. */
    fun forUrl(url: String): Asset? {
        val match = URL_RE.matchEntire(url) ?: return null
        val host = match.groupValues[1].lowercase()
        val path = match.groupValues[2]
        return when {
            host == "cdn.jsdelivr.net" && path.startsWith(SWAGGER_PREFIX) -> when (path.substringAfterLast('/')) {
                "swagger-ui-bundle.js" -> Asset("swagger/swagger-ui-bundle.js", "application/javascript")
                // With our own rules after it: a phone screen, night mode
                "swagger-ui.css" -> Asset("swagger/swagger-ui.css", "text/css", then = "swagger/swagger-ui-void.css")
                else -> null
            }
            host == "fastapi.tiangolo.com" && path == "/img/favicon.png" -> Asset("swagger/favicon-32x32.png", "image/png")
            else -> null
        }
    }

    // scheme://host[:port]/path, without the query or fragment.
    private val URL_RE = Regex("""https?://([^/:?#]+)(?::\d+)?(/[^?#]*)?(?:[?#].*)?""", RegexOption.IGNORE_CASE)
}
