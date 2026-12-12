package com.clma.app.ui.pages.setting.scheduledjobs

private val scheduledSearchWhitespace = Regex("\\s+")

internal fun scheduledModelQuery(query: String): List<String> =
    query.trim().split(scheduledSearchWhitespace).filter(String::isNotEmpty)

internal fun scheduledModelMatches(terms: List<String>, vararg fields: String): Boolean =
    terms.all { term -> fields.any { field -> field.contains(term, ignoreCase = true) } }
