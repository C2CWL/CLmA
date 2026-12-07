package com.clma.app.web

/** LAN listeners always authenticate, independently of the local-only preference. */
internal fun requiresWebAuthentication(localhostOnly: Boolean, localAuthenticationEnabled: Boolean): Boolean =
    !localhostOnly || localAuthenticationEnabled
