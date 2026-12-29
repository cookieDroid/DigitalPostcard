package com.digitalpostcard.data

import java.net.URLEncoder

/**
 * Encodes user text into ASCII-safe values for S3 x-amz-meta-* headers.
 * Uses UTF-8 URL encoding and replaces '+' with '%20' so both urllib.parse.unquote
 * and unquote_plus decode spaces identically.
 */
object MetadataEncoder {
    fun encodeMetadataValue(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")
}
