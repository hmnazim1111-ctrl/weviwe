package com.example.webviewhelper.sheets

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object GoogleSheetsManager {

    const val SCOPE_READ_ONLY = "https://www.googleapis.com/auth/spreadsheets.readonly"
    const val SCOPE_READ_WRITE = "https://www.googleapis.com/auth/spreadsheets"

    private const val BASE_URL = "https://sheets.googleapis.com/v4/spreadsheets"

    /**
     * নির্দিষ্ট Spreadsheet ID ও রেঞ্জ থেকে ডেটা পড়ে।
     */
    suspend fun readRange(
        accessToken: String,
        spreadsheetId: String,
        range: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedRange = encodePathSegment(range)
            val endpoint = "$BASE_URL/$spreadsheetId/values/$encodedRange"
            val responseText = executeRequest(
                urlString = endpoint,
                method = "GET",
                accessToken = accessToken,
                jsonBody = null
            )
            formatValuesResponse(responseText)
        }
    }

    /**
     * নির্দিষ্ট সেলে/রেঞ্জে মান লিখে (শুধুমাত্র spreadsheets স্কোপ ও ব্যবহারকারীর এডিট অ্যাক্সেস থাকলে)।
     * নিরাপত্তা হিসেবে valueInputOption=RAW ব্যবহার করা হয়েছে যাতে ফর্মুলা ইনজেকশন না ঘটে।
     */
    suspend fun writeSingleValue(
        accessToken: String,
        spreadsheetId: String,
        range: String,
        value: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedRange = encodePathSegment(range)
            val endpoint = "$BASE_URL/$spreadsheetId/values/$encodedRange?valueInputOption=RAW"
            val payload = JSONObject().apply {
                put("values", JSONArray().put(JSONArray().put(value)))
            }.toString()

            val responseText = executeRequest(
                urlString = endpoint,
                method = "PUT",
                accessToken = accessToken,
                jsonBody = payload
            )
            val json = JSONObject(responseText)
            val updatedRange = json.optString("updatedRange", range)
            val updatedCells = json.optInt("updatedCells", 0)
            "আপডেট সফল: $updatedRange ($updatedCells টি সেল)"
        }
    }

    private fun encodePathSegment(value: String): String {
        return URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")
    }

    private fun executeRequest(
        urlString: String,
        method: String,
        accessToken: String,
        jsonBody: String?
    ): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }

        try {
            if (jsonBody != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(jsonBody)
                    writer.flush()
                }
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()

            if (code !in 200..299) {
                val hint = when (code) {
                    401 -> "অ্যাক্সেস টোকেন মেয়াদোত্তীর্ণ বা অবৈধ। আবার সাইন-ইন করুন।"
                    403 -> "এই শিটে আপনার প্রয়োজনীয় ভিউ/এডিট অনুমতি নেই।"
                    404 -> "শিট লিঙ্ক বা রেঞ্জ পাওয়া যায়নি।"
                    else -> "সার্ভার ত্রুটি ($code)"
                }
                error("$hint\n$body")
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun formatValuesResponse(rawJson: String): String {
        val json = JSONObject(rawJson)
        val values = json.optJSONArray("values") ?: return "কোনো ডেটা পাওয়া যায়নি।"
        if (values.length() == 0) return "কোনো ডেটা পাওয়া যায়নি।"

        val builder = StringBuilder()
        for (i in 0 until values.length()) {
            val row = values.optJSONArray(i) ?: continue
            val cells = mutableListOf<String>()
            for (j in 0 until row.length()) {
                cells.add(row.optString(j, ""))
            }
            builder.append(cells.joinToString(" | "))
            if (i < values.length() - 1) builder.append("\n")
        }
        return builder.toString()
    }
}
