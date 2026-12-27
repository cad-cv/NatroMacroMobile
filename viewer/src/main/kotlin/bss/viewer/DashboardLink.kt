// Checks the pasted dashboard link. Only private addresses are allowed, because the page is plain http.
package bss.viewer

object DashboardLink {
    private val FORM = Regex("http://(\\d{1,3}(?:\\.\\d{1,3}){3}):(\\d{1,5})/#[0-9a-f]{32}")

    /** The link without surrounding spaces, or null if it is not one of ours. */
    fun parse(text: String): String? {
        val link = text.trim()
        val (host, port) = FORM.matchEntire(link)?.destructured ?: return null
        val ip = host.split('.').map(String::toInt)
        val private = ip[0] == 10 || ip[0] == 127 || (ip[0] == 192 && ip[1] == 168) ||
            (ip[0] == 172 && ip[1] in 16..31) || (ip[0] == 100 && ip[1] in 64..127) // the last one is Tailscale
        return link.takeIf { private && ip.all { it <= 255 } && port.toInt() in 1..65535 }
    }
}
