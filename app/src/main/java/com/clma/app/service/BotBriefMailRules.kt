// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/host/brief.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.service

internal class BotBriefMailRules(private val includeUnread: Boolean, keywords: String) {
    private val terms = keywords.split(',', '，', '\n').map(String::trim).filter(String::isNotEmpty)

    fun matches(from: String, subject: String, unread: Boolean, flagged: Boolean): Boolean =
        flagged || (includeUnread && unread) ||
            terms.any { from.contains(it, ignoreCase = true) || subject.contains(it, ignoreCase = true) }
}
