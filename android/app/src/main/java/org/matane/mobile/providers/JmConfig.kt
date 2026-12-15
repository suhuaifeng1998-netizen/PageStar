package org.matane.mobile.providers

// Anonymous, read-only public client protocol from YCK 8460 v25.
// No account, session cookies or executable source from the JSON are imported.
internal object JmConfig {
    const val version = "2.1.14"
    const val publicSalt = "185Hcomic3PAPP7R"
    const val ua = "okhttp/4.9.3"
    val hosts = listOf("www.cdnhjk.net","www.cdnutc.cc","www.cdngwc.net","www.cdngwc.club")
    val images = listOf("cdn-msp.jmapiproxy1.cc","cdn-msp2.jmapiproxy1.cc","cdn-msp2.jmapiproxy3.cc","cdn-msp3.jmapiproxy1.cc","cdn-msp3.jmapiproxy3.cc","cdn-msp.jmapiproxy3.cc","cdn-msp.jmdanjonproxy.vip","cdn-msp3.jmdanjonproxy.vip")
}
