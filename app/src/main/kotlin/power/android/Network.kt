package power.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import power.fingerprint
import java.net.Inet4Address
import java.net.Socket
import javax.net.ssl.SSLEngine
import java.security.*
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.*
import javax.security.auth.x500.X500Principal

@Suppress("DEPRECATION") // Also allow a private Wi-Fi network without internet validation.
fun Context.wifiAddress(): Inet4Address? {
    val cm = getSystemService(ConnectivityManager::class.java)
    return (listOfNotNull(cm.activeNetwork) + cm.allNetworks).distinct().firstNotNullOfOrNull { network ->
        val caps = cm.getNetworkCapabilities(network)
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)!=true || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) null
        else cm.getLinkProperties(network)?.linkAddresses?.map { it.address }
            ?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }
    }
}

object Tls {
    @Synchronized fun identity(ec: Boolean): Pair<SSLContext,String> {
        val alias = if(ec) "power-monitor-tls-ec-v1" else "power-monitor-tls-v1"
        val algorithm = if(ec) "EC" else "RSA"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(alias)) {
            val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .apply {
                    if (ec) {
                        setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
                        // Conscrypt supplies a precomputed digest to Android Keystore.
                        setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                    } else {
                        setKeySize(2048)
                        setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                        setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512)
                    }
                }
                .setCertificateSubject(X500Principal("CN=Power Monitor"))
                .setCertificateNotAfter(Date(System.currentTimeMillis()+10L*365*86400000))
                .build()
            KeyPairGenerator.getInstance(algorithm,"AndroidKeyStore").apply { initialize(spec); generateKeyPair() }
        }
        val key = store.getKey(alias,null) as PrivateKey
        val cert = store.getCertificate(alias) as X509Certificate
        val km = object : X509ExtendedKeyManager() {
            override fun chooseServerAlias(type: String,issuers: Array<out Principal>?,socket: Socket?) =
                if (type==algorithm) alias else null
            override fun chooseEngineServerAlias(type: String,issuers: Array<out Principal>?,engine: SSLEngine?) =
                if (type==algorithm) alias else null
            override fun getServerAliases(type: String,issuers: Array<out Principal>?) =
                if(type==algorithm) arrayOf(alias) else null
            override fun getPrivateKey(name: String?) = key.takeIf { name==alias }
            override fun getCertificateChain(name: String?) = arrayOf(cert).takeIf { name==alias }
            override fun getClientAliases(type: String?,issuers: Array<out Principal>?): Array<String>? = null
            override fun chooseClientAlias(types: Array<out String>?,issuers: Array<out Principal>?,socket: Socket?): String? = null
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf(km),null,SecureRandom()) } to fingerprint(cert)
    }
}
