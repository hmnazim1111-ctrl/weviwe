package com.example.webviewhelper.sheets

object SheetsUrlParser {

    private val spreadsheetIdRegex = Regex(
        """https://docs\.google\.com/spreadsheets/d/([a-zA-Z0-9-_]+)"""
    )

    /**
     * Google Sheet লিঙ্ক থেকে Spreadsheet ID বের করে।
     * উদাহরণ: https://docs.google.com/spreadsheets/d/1AbC.../edit#gid=0
     */
    fun extractSpreadsheetId(url: String): String? {
        val trimmed = url.trim()
        return spreadsheetIdRegex.find(trimmed)?.groupValues?.getOrNull(1)
    }
}
