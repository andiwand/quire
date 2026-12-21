package at.stefl.quire.places

import java.io.File
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

/** The upload against a server played by an interceptor: each request gets the next answer. */
class WebDavTest {
    private val root = "https://cloud.example.com/remote.php/dav/files/alex/".toHttpUrl()

    /** The requests ("METHOD path") and the answers the server gives, in order. */
    private class Server(vararg answers: Pair<String, Int>) : Interceptor {
        private val script = answers.toMutableList()
        val requests = mutableListOf<String>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val line = "${request.method} ${request.url.encodedPath}"
            requests += line
            val (expected, code) = script.removeAt(0)
            assertEquals(expected, line)
            if (code == NO_ANSWER) throw IOException("no answer")
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("")
                .body("".toResponseBody())
                .build()
        }
    }

    private fun upload(server: Server): UploadResult {
        val client = OkHttpClient.Builder().addInterceptor(server).build()
        val file = File.createTempFile("scan", ".pdf").apply { writeText("%PDF") }
        try {
            return WebDav(client).upload(root, "Scans", "alex", "secret", "Invoice", file)
        } finally {
            file.delete()
        }
    }

    private val dir = "/remote.php/dav/files/alex"

    private companion object {
        /** An answer that never comes: the network went. */
        const val NO_ANSWER = -1
    }

    @Test
    fun uploadsToAFreeName() {
        val server =
            Server("PROPFIND $dir/Scans/Invoice.pdf" to 404, "PUT $dir/Scans/Invoice.pdf" to 201)
        assertEquals(UploadResult.Done("Invoice.pdf"), upload(server))
    }

    @Test
    fun makesAFolderThatIsGoneAndSendsAgain() {
        val server =
            Server(
                "PROPFIND $dir/Scans/Invoice.pdf" to 404,
                "PUT $dir/Scans/Invoice.pdf" to 409,
                "PROPFIND $dir/Scans/" to 404,
                "MKCOL $dir/Scans/" to 201,
                "PUT $dir/Scans/Invoice.pdf" to 201,
            )
        assertEquals(UploadResult.Done("Invoice.pdf"), upload(server))
    }

    @Test
    fun aFolderThatCannotBeMadeIsRefused() {
        val server =
            Server(
                "PROPFIND $dir/Scans/Invoice.pdf" to 404,
                "PUT $dir/Scans/Invoice.pdf" to 404,
                "PROPFIND $dir/Scans/" to 404,
                "MKCOL $dir/Scans/" to 403,
            )
        assertEquals(UploadResult.Refused(folder = true), upload(server))
    }

    @Test
    fun noAnswerWhileMakingTheFolderIsTriedAgain() {
        val server =
            Server(
                "PROPFIND $dir/Scans/Invoice.pdf" to 404,
                "PUT $dir/Scans/Invoice.pdf" to 409,
                "PROPFIND $dir/Scans/" to 404,
                "MKCOL $dir/Scans/" to NO_ANSWER,
            )
        assertEquals(UploadResult.Retry, upload(server))
    }

    @Test
    fun aFullServerIsRefused() {
        val server =
            Server("PROPFIND $dir/Scans/Invoice.pdf" to 404, "PUT $dir/Scans/Invoice.pdf" to 507)
        assertEquals(UploadResult.Refused(full = true), upload(server))
    }

    @Test
    fun aServerErrorIsTriedAgain() {
        val server =
            Server("PROPFIND $dir/Scans/Invoice.pdf" to 404, "PUT $dir/Scans/Invoice.pdf" to 503)
        assertEquals(UploadResult.Retry, upload(server))
    }

    @Test
    fun aRefusedPasswordIsAuth() {
        val server = Server("PROPFIND $dir/Scans/Invoice.pdf" to 401)
        assertEquals(UploadResult.Auth, upload(server))
    }
}
