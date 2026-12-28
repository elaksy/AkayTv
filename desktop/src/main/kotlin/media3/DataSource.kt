package androidx.media3.datasource

class HttpDataSource {
    class InvalidResponseCodeException(val responseCode: Int) : Exception("HTTP $responseCode")
}

class DefaultHttpDataSource {
    class Factory {
        @Volatile var userAgent: String = ""
        @Volatile var headers: Map<String, String> = emptyMap()
        fun setAllowCrossProtocolRedirects(b: Boolean) = this
        fun setConnectTimeoutMs(ms: Int) = this
        fun setReadTimeoutMs(ms: Int) = this
        fun setUserAgent(ua: String) = apply { userAgent = ua }
        fun setDefaultRequestProperties(h: Map<String, String>) = apply { headers = h.toMap() }
    }
}
