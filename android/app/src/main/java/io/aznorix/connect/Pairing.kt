package io.aznorix.connect

import android.util.Base64
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

class Pairing(raw: String) {
    private val json = JSONObject(raw)
    val host = json.getString("host")
    val token = json.getString("token")
    private val port = json.getInt("port")
    val url = HttpUrl.Builder().scheme("https").host(host).port(port).build()
    private val certificate = CertificateFactory.getInstance("X.509").generateCertificate(
        Base64.decode(json.getString("certificate"), Base64.DEFAULT).inputStream()
    ) as X509Certificate

    init {
        require(token.length in 24..256)
        certificate.checkValidity()
    }

    fun client(): OkHttpClient {
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry("paired-pc", certificate)
        }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(store)
        }.trustManagers.filterIsInstance<X509TrustManager>().single()
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        return OkHttpClient.Builder().sslSocketFactory(tls.socketFactory, trust)
            .followRedirects(false).followSslRedirects(false)
            .pingInterval(8, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS).build()
    }
}
