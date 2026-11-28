package uz.alien.voidide.runner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineAssetsTest {

    @Test
    fun swaggerFilesFastApiAsksForComeFromAssets() {
        // The URLs in fastapi/openapi/docs.py (fastapi 0.165).
        assertEquals("swagger/swagger-ui-bundle.js",
            OfflineAssets.forUrl("https://cdn.jsdelivr.net/npm/swagger-ui-dist@5/swagger-ui-bundle.js")?.path)
        assertEquals("text/css",
            OfflineAssets.forUrl("https://cdn.jsdelivr.net/npm/swagger-ui-dist@5/swagger-ui.css")?.mimeType)
        assertEquals("swagger/favicon-32x32.png",
            OfflineAssets.forUrl("https://fastapi.tiangolo.com/img/favicon.png")?.path)
        // A pinned version or a query string still matches.
        assertEquals("swagger/swagger-ui.css",
            OfflineAssets.forUrl("https://cdn.jsdelivr.net/npm/swagger-ui-dist@5.9.0/swagger-ui.css?v=1")?.path)
    }

    @Test
    fun everythingElseLoadsNormally() {
        assertNull(OfflineAssets.forUrl("http://127.0.0.1:8000/docs"))
        assertNull(OfflineAssets.forUrl("https://cdn.jsdelivr.net/npm/redoc@2/bundles/redoc.standalone.js"))
        assertNull(OfflineAssets.forUrl("https://cdn.jsdelivr.net/npm/swagger-ui-dist@5/other.js"))
        assertNull(OfflineAssets.forUrl("https://evil.example/npm/swagger-ui-dist@5/swagger-ui.css"))
        assertNull(OfflineAssets.forUrl("https://cdn.jsdelivr.net.evil.example/npm/swagger-ui-dist@5/swagger-ui.css"))
        assertNull(OfflineAssets.forUrl("not a url"))
    }
}
