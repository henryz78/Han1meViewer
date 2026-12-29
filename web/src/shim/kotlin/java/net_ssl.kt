package javax.net.ssl

open class SSLException(message: String?) : java.io.IOException(message)
open class SSLHandshakeException(message: String?) : SSLException(message)
