package com.example.network

import com.google.firebase.Timestamp
import com.squareup.moshi.FromJson
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class FirebaseTimestampJsonAdapter {
    private val isoMillisFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val isoSecFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val dateOnlyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    @FromJson
    fun fromJson(raw: String?): Timestamp? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val parsed = runCatching { isoMillisFormat.parse(clean) }.getOrNull()
            ?: runCatching { isoSecFormat.parse(clean) }.getOrNull()
            ?: runCatching { dateOnlyFormat.parse(clean.take(10)) }.getOrNull()
        return parsed?.let { Timestamp(it) }
    }

    @ToJson
    fun toJson(value: Timestamp?): String? {
        if (value == null) return null
        return synchronized(isoMillisFormat) {
            isoMillisFormat.format(Date(value.seconds * 1000L + value.nanoseconds / 1_000_000L))
        }
    }
}

object MoshiProvider {
    val moshi: Moshi by lazy {
        Moshi.Builder()
            .add(FirebaseTimestampJsonAdapter())
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }
}
