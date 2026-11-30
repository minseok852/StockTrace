package com.example.stocktrace.backend

import java.net.URLDecoder

/** The portal displays both raw Base64 and percent-encoded versions of the same key. */
internal fun decodedPublicDataKey(value: String): String =
    if ('%' in value) URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8) else value
