package com.jakewharton.retrofit2.converter.kotlinx.serialization

fun kotlinx.serialization.json.Json.asConverterFactory(t: okhttp3.MediaType) = retrofit2.Converter(this)
