// PC test for which links the app accepts.
package bss.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashboardLinkTest {
    private val key = "0123456789abcdef0123456789abcdef"

    @Test fun links() {
        for (ip in listOf("100.111.151.30", "192.168.1.4", "10.0.0.2", "127.0.0.1", "172.20.1.1"))
            assertEquals("http://$ip:8720/#$key", DashboardLink.parse("  http://$ip:8720/#$key\n"))
        for (bad in listOf("", "http://8.8.8.8:8720/#$key", "http://100.10.1.1:8720/#$key", "http://100.111.151.30:8720/",
            "http://100.111.151.30:8720/#abc", "http://evil.com:8720/#$key", "http://100.111.151.30:99999/#$key",
            "http://192.168.1.900:8720/#$key", "javascript:alert(1)", "http://100.111.151.30:8720@evil.com/#$key"))
            assertNull(bad, DashboardLink.parse(bad))
    }
}
