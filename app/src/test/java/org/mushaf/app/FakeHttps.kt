package org.mushaf.app

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.net.UnknownHostException
import java.util.function.Function

/**
 * The servers, as a test answers for them: Net opens its addresses as ever, and gets the test's bytes. Java takes one
 * factory for the whole JVM, so the answers are kept where each of Robolectric's class loaders finds them.
 * https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/net/URL.html#setURLStreamHandlerFactory(java.net.URLStreamHandlerFactory)
 */
object FakeHttps {

    private const val ANSWERS = "mushaf.test.https"

    /** What each address says from now on: its bytes, null for a 404, an exception when there is no connection. */
    fun answer(with: (String) -> ByteArray?) {
        System.getProperties()[ANSWERS] = Function<String, ByteArray?> { with(it) }
        runCatching { URL.setURLStreamHandlerFactory { if (it == "https") Handler() else null } }
    }

    fun offline() = answer { throw UnknownHostException("offline") }

    private class Handler : URLStreamHandler() {
        override fun getDefaultPort() = 443
        override fun openConnection(url: URL): URLConnection = Answer(url)
    }

    private class Answer(url: URL) : HttpURLConnection(url) {
        @Suppress("UNCHECKED_CAST")
        private val body: ByteArray? by lazy { (System.getProperties()[ANSWERS] as Function<String, ByteArray?>).apply(url.toString()) }

        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = if (body == null) HTTP_NOT_FOUND else HTTP_OK
        override fun getContentLengthLong() = body?.size?.toLong() ?: 0L
        override fun getInputStream() = body!!.inputStream()
    }
}
