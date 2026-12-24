package com.example.data

import org.json.JSONArray

object JsonCodec {
    fun encodeStringList(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeStringList(json: String, expectedSize: Int = 0): List<String> {
        return try {
            val arr = JSONArray(json)
            val result = MutableList(arr.length()) { i -> arr.optString(i, "") }
            if (expectedSize > 0 && result.size < expectedSize) {
                while (result.size < expectedSize) result.add("")
            }
            if (expectedSize > 0 && result.size > expectedSize) {
                result.take(expectedSize)
            } else {
                result
            }
        } catch (_: Exception) {
            if (expectedSize > 0) List(expectedSize) { "" } else emptyList()
        }
    }
}
