package at.stefl.quire.places

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavUrlsTest {
    private fun ok(typed: String) = (WebDavUrls.address(typed) as Address.Ok).url

    @Test
    fun nextcloudRoot() {
        assertEquals(
            "https://cloud.example.com/remote.php/dav/files/anna/",
            WebDavUrls.root(PlaceKind.NEXTCLOUD, ok("cloud.example.com"), "anna").toString(),
        )
        assertEquals(
            "https://example.com/nextcloud/remote.php/dav/files/anna%20m/",
            WebDavUrls.root(PlaceKind.NEXTCLOUD, ok("https://example.com/nextcloud/"), "anna m")
                .toString(),
        )
    }

    @Test
    fun ownCloudRoot() {
        assertEquals(
            "https://oc.example.org/remote.php/dav/files/me/",
            WebDavUrls.root(PlaceKind.OWNCLOUD, ok("https://oc.example.org"), "me").toString(),
        )
    }

    @Test
    fun webDavRootIsTheAddress() {
        assertEquals(
            "https://nas.example.net/dav/home/",
            WebDavUrls.root(PlaceKind.WEBDAV, ok("https://nas.example.net/dav/home"), "me")
                .toString(),
        )
    }

    @Test
    fun folderAndFile() {
        val root = "https://h.example/remote.php/dav/files/me/".toHttpUrl()
        val folder = WebDavUrls.folder(root, "/Scans/2026 Briefe/")
        assertEquals(
            "https://h.example/remote.php/dav/files/me/Scans/2026%20Briefe/",
            folder.toString(),
        )
        assertEquals(
            "https://h.example/remote.php/dav/files/me/Scans/2026%20Briefe/2026-12-21%20Wien%20Energie.pdf",
            WebDavUrls.file(folder, "2026-12-21 Wien Energie.pdf").toString(),
        )
        assertEquals(root, WebDavUrls.folder(root, ""))
    }

    @Test
    fun httpOnlyInAPrivateNetworkAndAfterAsking() {
        assertTrue(WebDavUrls.address("http://192.168.1.20:8080") is Address.AskForHttp)
        assertTrue(WebDavUrls.address("http://nas.local/dav") is Address.AskForHttp)
        assertTrue(WebDavUrls.address("http://nas.local/dav", allowHttp = true) is Address.Ok)
        assertEquals(Address.HttpRefused, WebDavUrls.address("http://cloud.example.com"))
        assertEquals(Address.HttpRefused, WebDavUrls.address("http://172.32.0.1"))
        assertEquals(Address.Invalid, WebDavUrls.address("  "))
    }

    @Test
    fun privateHosts() {
        for (host in
            listOf(
                "10.0.0.1",
                "172.16.0.1",
                "172.31.255.255",
                "192.168.0.10",
                "nas.local",
                "localhost",
                "127.0.0.1",
            )) {
            assertTrue(host, WebDavUrls.isPrivateHost(host))
        }
        for (host in
            listOf(
                "8.8.8.8",
                "172.15.0.1",
                "192.169.0.1",
                "example.com",
                "local.example.com",
                "10.0.0",
            )) {
            assertFalse(host, WebDavUrls.isPrivateHost(host))
        }
    }
}
