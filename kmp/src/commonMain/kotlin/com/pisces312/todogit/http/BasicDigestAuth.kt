package com.pisces312.todogit.http

import at.bitfire.dav4jvm.ktor.DomainAuthProvider
import at.bitfire.dav4jvm.ktor.PreemptiveBasicDigestAuthProvider
import at.bitfire.dav4jvm.ktor.UrlUtils
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.auth.Auth
import io.ktor.util.encodeBase64
import com.pisces312.todogit.caldav.canonicalUrlOrNull

fun basicCredentials(username: String, password: String) =
    "Basic " + "$username:$password".encodeBase64()

fun HttpClientConfig<*>.installBasicDigestAuth(username: String, password: String, url: String?) {
    install(Auth) {
        providers.add(
            DomainAuthProvider(
                UrlUtils.hostToDomain(url.canonicalUrlOrNull()?.host),
                PreemptiveBasicDigestAuthProvider(username, password),
            )
        )
    }
}
