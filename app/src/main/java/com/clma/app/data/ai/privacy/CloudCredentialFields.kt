package com.clma.app.data.ai.privacy

/** Credentials that only become identifiable from their surrounding text or JSON field. */
internal object CloudCredentialFields {
    // Match complete names, not token_count, password_secret or other vault references.
    private const val HEADER = """(?:(?:proxy[-_])?authorization|(?:set[-_])?cookie)"""
    private const val NAME =
        """(?:password|passwd|passphrase|(?:x[-_])?api[-_]?key|(?:access|refresh|id|auth|session|bot|x[-_]?auth)[-_]?token|""" +
            """token|client[-_]?secret|private[-_]?key|$HEADER|密码|口令|令牌|密钥)"""
    private val sensitiveName = Regex("(?i)$NAME|secret")

    // Keep quotes, delimiters and labels. Consume escaped quotes, including in truncated tool text.
    // Possessive runs avoid recursive backtracking on long strings from files and command output.
    private const val QUOTED =
        """"((?:[^"\\\r\n]++|\\[^\r\n])*+)|'((?:[^'\\\r\n]++|\\[^\r\n])*+)"""
    private val assignment = Regex(
        """(?i)(?<![a-z0-9])(?:$NAME|(?<![_-])secret)["']?[ \t]*+[:=：][ \t]*+(?:$QUOTED|([^\s"'&,;，；。}]+))""",
    )
    // Unquoted HTTP headers can contain multiple space- or semicolon-separated secrets.
    // Respect the outer quotes on e.g. curl -H 'Cookie: a=b; c=d' so the URL remains usable.
    private const val HEADER_START = """$HEADER[ \t]*+:[ \t]*+"""
    private val header = Regex(
        """(?i)(?:"$HEADER_START([^"\r\n]+)|'$HEADER_START([^'\r\n]+)|(?<![a-z0-9_-])$HEADER_START(?!["'])([^\r\n]+))""",
    )
    private val userInfo = Regex(
        """(?i)\b(?:https?|ftps?|postgres(?:ql)?|mysql|rediss?|mongodb(?:\+srv)?)://([^\s/?#@"'<>]+)@""",
    )

    private val patterns = listOf(assignment, header, userInfo)

    fun isSensitive(name: String): Boolean = sensitiveName.matches(name.trim())

    fun findIn(text: String, emit: (IntRange) -> Unit) {
        for (pattern in patterns) {
            for (match in pattern.findAll(text)) {
                val value = (1 until match.groups.size).firstNotNullOf { match.groups[it] }
                if (!value.range.isEmpty()) emit(value.range)
            }
        }
    }
}
