package com.clma.app.data.ai.privacy

import com.clma.ai.provider.ImageGenerationParams
import com.clma.ai.provider.Model
import com.clma.ai.provider.Provider
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.ui.ImageGenerationItem
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.Settings
import com.clma.app.data.usage.UsageCallContext
import com.clma.app.data.usage.currentUsageCallContext
import com.clma.app.ui.components.richtext.restoreChatContacts
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import javax.crypto.spec.SecretKeySpec

class CloudTextMaskingTest {
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "HmacSHA256")
    private val params = TextGenerationParams(model = Model(modelId = "test"))
    private val network = ProviderSetting.OpenAI()

    @Test
    fun `masks common credentials and Chinese adjacent personal data with scoped stable tokens`() {
        val text = "邮箱sample@example.technology和手机+86 13800138000，另一个号码138123456789"
        val masked = CloudTextMasker("a") { key }.mask(text)
        assertTrue(masked.matches(Regex("邮箱\\[CLMA_EMAIL_[a-f0-9]{24}]和手机\\[CLMA_PHONE_[a-f0-9]{24}]，另一个号码138123456789")))
        assertEquals(masked, CloudTextMasker("a") { key }.mask(text))
        assertNotEquals(masked, CloudTextMasker("b") { key }.mask(text))
        assertEquals(masked, CloudTextMasker("a") { key }.mask(masked))

        val apiKey = "sk-" + "A".repeat(24)
        val pem = "-----BEGIN OPENSSH PRIVATE KEY-----\nfixture-content\n-----END OPENSSH PRIVATE KEY-----"
        val fakeBearer = "Bearer " + "f".repeat(24)
        assertEquals(
            "凭据[CLMA_CREDENTIAL] [CLMA_CREDENTIAL]\n[CLMA_CREDENTIAL] 后文",
            CloudTextMasker("a") { error("credential masking does not need a key") }
                .mask("凭据$apiKey $fakeBearer\n$pem 后文"),
        )
        assertEquals(
            "key=[CLMA_CREDENTIAL]",
            CloudTextMasker("a") { key }
                .mask("key=-----BEGIN PRIVATE KEY-----\npartial fixture"),
        )
    }

    @Test
    fun `projects ordinary text and local tools but leaves media and protocol data alone`() {
        val email = "sample@example.test"
        val image = UIMessagePart.Image("data:image/png;base64,fixture-payload")
        val signed =
            UIMessagePart.Reasoning(
                reasoning = "signed provider data",
                metadata = buildJsonObject { put("signature", "fixture-signature") },
            )
        val input = """{"query":"$email","password":"fixture password","password_secret":"vault_ref","count":2}"""
        val output = """{"email":"sample\u0040example.test","ok":true,"nested":["$email",null]}"""
        val tool = UIMessagePart.Tool("c1", "lookup", input, listOf(UIMessagePart.Text(output), image))
        val original = UIMessage.assistant(email).let { it.copy(parts = it.parts + listOf(signed, tool)) }
        val masker = CloudTextMasker("thread") { key }
        val masked = masker.messages(listOf(UIMessage.system(email), original))
        val token = masker.mask(email)
        assertEquals(token, masked[0].toText())
        assertEquals(token, (masked[1].parts.first() as UIMessagePart.Text).text)
        assertSame(signed, masked[1].parts[1])
        val projected = masked[1].getTools().single()
        assertEquals("c1", projected.toolCallId)
        assertEquals(
            Json.parseToJsonElement("""{"query":"$token","password":"***","password_secret":"vault_ref","count":2}"""),
            projected.inputAsJsonObject(),
        )
        assertEquals(
            Json.parseToJsonElement("""{"email":"$token","ok":true,"nested":["$token",null]}"""),
            Json.parseToJsonElement((projected.output.first() as UIMessagePart.Text).text),
        )
        assertSame(image, projected.output[1])
        assertEquals(email, (original.parts.first() as UIMessagePart.Text).text)
        assertEquals(tool, original.getTools().single())
    }

    @Test
    fun `streaming and non streaming send the same scoped placeholder without restoring outputs`() =
        runBlocking {
            val provider = RecordingProvider()
            val wrapper = CloudTextMaskingProvider(provider, testSession(CloudTextMaskingRules()))
            val messages = listOf(UIMessage.user("sample@example.test"))
            withContext(UsageCallContext(conversationId = "chat-a")) {
                val result = wrapper.generateText(network, messages, params)
                val token = provider.messages.single().toText()
                assertTrue(token.startsWith("[CLMA_EMAIL_"))
                assertEquals(token, (result.message.parts.first() as UIMessagePart.Text).text)
                assertEquals(
                    """{"to":"$token"}""",
                    result.message
                        .getTools()
                        .single()
                        .input,
                )
                val chunks = wrapper.streamText(network, messages, params.copy(sessionId = "different-attempt")).toList()
                assertEquals(token, provider.messages.single().toText())
                assertEquals(listOf(StreamChunk.TextDelta("t", token), StreamChunk.Finish()), chunks)
                assertEquals("sample@example.test", messages.single().toText())
            }
            assertEquals(2, provider.calls)
        }

    @Test
    fun `opt out and built in local models do not transform messages`() =
        runBlocking {
            assertFalse(Settings().cloudTextMasking)
            val provider = RecordingProvider()
            val messages = listOf(UIMessage.user("sample@example.test"))
            CloudTextMaskingProvider(provider, testSession(null)).generateText(network, messages, params)
            assertSame(messages, provider.messages)
            CloudTextMaskingProvider(provider, testSession(null))
                .streamText(ProviderSetting.LlamaCppLocal(), messages, params)
                .toList()
            assertSame(messages, provider.messages)
        }

    @Test
    fun `masking failure does not send the original message`() =
        runBlocking {
            val provider = RecordingProvider()
            val wrapper =
                CloudTextMaskingProvider(provider, CloudTextMaskingSession({ throw IOException("key unavailable") }, ChatContactAliases()))
            val messages = listOf(UIMessage.user("sample@example.test"))
            for (stream in listOf(false, true)) {
                try {
                    if (stream) {
                        wrapper.streamText(network, messages, params).toList()
                    } else {
                        wrapper.generateText(network, messages, params)
                    }
                    fail("Expected key failure")
                } catch (expected: IOException) {
                    assertEquals("key unavailable", expected.message)
                }
            }
            assertEquals(0, provider.calls)
        }

    @Test
    fun `opt in rules detect only valid identifiers and do not provide a display mapping`() {
        val rules = CloudTextMaskingRules(categories = setOf(CloudMaskCategory.ID, CloudMaskCategory.BANK_CARD, CloudMaskCategory.LANDLINE))
        val masker = CloudTextMasker("chat", rules) { key }
        // Invented region and sequence; only exercises the documented format and check digit.
        val id = "99000020000229001X"
        val masked = masker.mask("身份$id，卡4111111111111111，电话010-55550100，邮箱sample@example.test")
        assertTrue(masked.contains("[CLMA_ID_"))
        assertTrue(masked.contains("[CLMA_BANK_CARD_"))
        assertTrue(masked.contains("[CLMA_LANDLINE_"))
        assertTrue(masked.endsWith("sample@example.test"))
        assertTrue(masker.contactAliases().isEmpty())
        assertEquals("4111111111111112", masker.mask("4111111111111112"))
        val invalidDate = id.replace("20000229", "20010229")
        assertEquals(invalidDate, masker.mask(invalidDate))
    }

    @Test
    fun `custom and overlapping matches are redacted without reversible values`() {
        val rules = CloudTextMaskingRules(customPatterns = "CASE-[0-9]{4}\nexample\\.test\n^$")
        val masker = CloudTextMasker("chat", rules) { key }
        val masked = masker.mask("CASE-1234 sample@example.test")
        assertEquals("[CLMA_CUSTOM] [CLMA_CUSTOM]", masked)
        assertEquals(masked, masker.mask(masked))
        assertTrue(masker.contactAliases().isEmpty())
        assertEquals("", masker.mask(""))
        val onlyContact = CloudTextMasker("chat", CloudTextMaskingRules(showContactsInChat = false)) { key }
        assertTrue(onlyContact.mask("sample@example.test").startsWith("[CLMA_EMAIL_"))
        assertTrue(onlyContact.contactAliases().isEmpty())
    }

    @Test
    fun `invalid configured regex fails before the provider sees messages`() =
        runBlocking {
            val provider = RecordingProvider()
            val invalid = CloudTextMaskingRules(customPatterns = "CASE-[0-9]+\n(?<=prefix)secret")
            val wrapper = CloudTextMaskingProvider(provider, testSession(invalid))
            try {
                wrapper.streamText(network, listOf(UIMessage.user("fixture")), params).toList()
                fail("Expected a rejected rule")
            } catch (error: InvalidCloudMaskPattern) {
                assertEquals(2, error.line)
            }
            assertEquals(0, provider.calls)
        }

    @Test
    fun `provider records only contact aliases for the active conversation`() =
        runBlocking {
            val provider = RecordingProvider()
            val aliases = ChatContactAliases()
            val wrapper = CloudTextMaskingProvider(provider, testSession(CloudTextMaskingRules(), aliases))
            val email = "sample@example.test"
            val request = listOf(UIMessage.user("$email sk-${"A".repeat(24)}"))
            withContext(UsageCallContext(conversationId = "chat-a")) {
                wrapper.streamText(network, request, params).toList()
            }
            val output = aliases.observe("chat-a").first()
            assertEquals(listOf(email), output.values.toList())
            assertTrue(output.keys.single() in provider.messages.single().toText())
            assertTrue(aliases.observe("chat-b").first().isEmpty())
        }

    @Test
    fun `tool text uses the same rules and records the active conversation`() =
        runBlocking {
            val aliases = ChatContactAliases()
            val session = testSession(CloudTextMaskingRules(), aliases)
            val masked = withContext(UsageCallContext(conversationId = "chat-a")) { session.maskToolText("sample@example.test") }
            assertTrue(masked.startsWith("[CLMA_EMAIL_"))
            assertEquals(
                listOf("sample@example.test"),
                aliases
                    .observe("chat-a")
                    .first()
                    .values
                    .toList(),
            )
            assertEquals("sample@example.test", testSession(null).maskToolText("sample@example.test"))
        }

    @Test
    fun `international phones are opt in and mainland mobiles only use the mainland rule`() {
        assertMasking(
            CloudMaskCategory.INTL_PHONE,
            listOf("+442079460958", "+1 202-555.0143", "+12345678", "+123456789012345"),
            listOf("+1234567", "+012345678", "+1234567890123456", "+1-234-567-890-123-456", "+1 234 567 890 123 456", "+86 13800138000"),
        )
        val masker = CloudTextMasker("chat", CloudTextMaskingRules(categories = CloudMaskCategory.entries.toSet())) { key }
        for (number in listOf("+8613800138000", "+86 13800138000", "+86.138.0013.8000")) {
            assertTrue(masker.mask(number).matches(Regex("""\[CLMA_PHONE_[a-f0-9]{24}]""")))
        }
        // The international match contains a complete mainland-format local number.
        assertTrue(masker.mask("+1 13800138000").matches(Regex("""\[CLMA_INTL_PHONE_[a-f0-9]{24}]""")))
        assertTrue(masker.mask("99000020000229001X").startsWith("[CLMA_ID_"))
        assertTrue(masker.mask("4111111111111111").startsWith("[CLMA_BANK_CARD_"))
        assertTrue(masker.mask("010-55550100").startsWith("[CLMA_LANDLINE_"))
    }

    @Test
    fun `SSN checks all groups and digit boundaries`() {
        assertMasking(
            CloudMaskCategory.US_SSN,
            listOf("123-45-6789", "123 45 6789", "899-01-0001"),
            listOf(
                "000-12-3456", "666-12-3456", "900-12-3456", "999-12-3456",
                "123-00-6789", "123-45-0000", "1123-45-6789", "123-45-67890",
            ),
        )
    }

    @Test
    fun `passport matching keeps the label and requires a nearby number`() {
        val category = CloudMaskCategory.PASSPORT
        val masker = CloudTextMasker("chat", CloudTextMaskingRules(categories = setOf(category))) { key }
        val disabled = CloudTextMasker("chat", CloudTextMaskingRules(categories = emptySet())) { key }
        for ((label, number) in listOf("Passport No.: " to "AB123456", "护照号码：" to "E12345678", "passport # " to "123456")) {
            val input = "$label$number"
            assertTrue(masker.mask(input).matches(Regex(Regex.escape(label) + """\[CLMA_PASSPORT_[a-f0-9]{24}]""")))
            assertEquals(input, disabled.mask(input))
        }
        for (input in listOf("E12345678", "passport renewal", "passport: AB123", "passport AB123456789", "multipassport AB123456")) {
            assertEquals(input, masker.mask(input))
        }
    }

    @Test
    fun `IBAN checks the checksum for compact and grouped numbers`() {
        assertMasking(
            CloudMaskCategory.IBAN,
            listOf("GB82WEST12345698765432", "GB82 WEST 1234 5698 7654 32", "de89 3704 0044 0532 0130 00"),
            listOf("GB83WEST12345698765432", "GB82 WEST 1234 5698 7654 33", "GB82WEST1234", "XGB82WEST12345698765432"),
        )
        val masker = CloudTextMasker("chat", CloudTextMaskingRules(categories = CloudMaskCategory.entries.toSet())) { key }
        val iban = "DE89 3704 0044 0532 0130 00"
        val second = "GB82 WEST 1234 5698 7654 32"
        val token = """\[CLMA_IBAN_[a-f0-9]{24}]"""
        assertTrue(masker.mask("$iban and").matches(Regex("$token and")))
        assertTrue(masker.mask("$iban $second").matches(Regex("$token $token")))
    }

    @Test
    fun `IP addresses are bounded and validated without matching timestamps or MAC addresses`() {
        assertMasking(
            CloudMaskCategory.IP_ADDRESS,
            listOf("192.0.2.1", "255.0.0.255", "2001:db8:0:0:0:0:0:1", "2001:db8::1", "::1", "::", "::ffff:192.0.2.128"),
            listOf(
                "999.1.1.1", "1.2.3.4.5", "12:30:45", "aa:bb:cc:dd:ee:ff", "2001:::1",
                "1::2::3", "1:2:3:4:5:6:7:8:9", "::ffff:999.1.1.1",
            ),
        )
    }

    @Test
    fun `cloud provider credentials use the existing irreversible credential kind`() {
        val secret = "Ab+/".repeat(10)
        val accountKey = "aB+/".repeat(21) + "aA=="
        val credentials = buildList {
            for (prefix in listOf("AKIA", "ASIA", "AGPA", "AIDA", "AROA", "ANPA", "ANVA", "AIPA", "ABIA", "ACCA", "A3TA")) {
                add(prefix + "A1".repeat(8))
            }
            add("aws_secret_access_key=$secret")
            add("AWS secret access key: $secret")
            add("AccountKey=$accountKey")
            add("SharedAccessSignature=sv=2024-01-01&sig=fake%2Bsignature%3D")
            add("AIza" + "a".repeat(35))
            add("xoxb-" + "1".repeat(20))
            add("xapp-1-A12345678-abcdef")
            add("https://hooks.slack.com/services/T00000000/B00000000/fakeWebhookToken")
            for (prefix in listOf("sk_live_", "sk_test_", "rk_live_", "rk_test_", "pk_live_", "pk_test_", "whsec_")) {
                add(prefix + "a".repeat(24))
            }
            for (prefix in listOf("sk-", "sk-proj-", "sk-ant-", "xai-", "ghp_", "gho_", "github_pat_")) {
                add(prefix + "a".repeat(36))
            }
        }
        val masker = CloudTextMasker("chat") { key }
        val disabled = CloudTextMasker("chat", CloudTextMaskingRules(categories = emptySet())) { key }
        for (input in credentials) {
            assertEquals(input, "[CLMA_CREDENTIAL]", masker.mask(input))
            assertEquals(input, disabled.mask(input))
        }
        assertEquals(
            "DefaultEndpointsProtocol=https;[CLMA_CREDENTIAL];EndpointSuffix=core.windows.net",
            masker.mask("DefaultEndpointsProtocol=https;AccountKey=$accountKey;EndpointSuffix=core.windows.net"),
        )
        for (input in listOf(secret, "sig=fakeSignature", "SharedAccessSignature=sv=2024-01-01&notsig=fake", "AKIA123")) {
            assertEquals(input, masker.mask(input))
        }
        assertTrue(masker.contactAliases().isEmpty())
    }

    @Test
    fun `credential labels keep surrounding context and do not create contact aliases`() {
        val masker = CloudTextMasker("chat") { error("credential values must not become contact aliases") }
        val disabled = CloudTextMasker("chat", CloudTextMaskingRules(categories = emptySet())) { key }
        val marker = "[CLMA_CREDENTIAL]"
        val cases = listOf(
            "export DB_PASSWORD='fixture with spaces'" to "export DB_PASSWORD='$marker'",
            """{"clientSecret":"fixture\" tail","ok":true}""" to """{"clientSecret":"$marker","ok":true}""",
            "password=\"unfinished value" to "password=\"$marker",
            "密码：临时口令，下一行" to "密码：$marker，下一行",
            "X-Api-Key: fixture\nAccept: text/plain" to "X-Api-Key: $marker\nAccept: text/plain",
            "Cookie: sid=\"fixture\"; pref=two\r\nNext: ok" to "Cookie: $marker\r\nNext: ok",
            "curl -H 'Cookie: a=b; c=d' https://localhost/" to "curl -H 'Cookie: $marker' https://localhost/",
            "Authorization: Token fixture" to "Authorization: $marker",
            "https://localhost/?access_token=fixture%2Bvalue&page=2" to "https://localhost/?access_token=$marker&page=2",
            "postgres://user:p%40ss@localhost/db" to "postgres://$marker@localhost/db",
            "password=sample@example.test" to "password=$marker",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, masker.mask(input))
            assertEquals(expected, masker.mask(expected))
            assertEquals(input, disabled.mask(input))
        }
        val safe = "token_count=12 max_tokens=2 password_secret=ref private_key_secret=ref stdin_secret=ref https://localhost/path"
        assertEquals(safe, masker.mask(safe))
        assertTrue(masker.contactAliases().isEmpty())
    }

    @Test
    fun `tool projection masks nested header maps and name value pairs without editing the source`() {
        val raw =
            """{"headers":[{"name":"Authorization","value":"fixture"},{"name":"Accept","value":"ok"}],""" +
                """"nested":{"accessToken":1234,"Set-Cookie":"a=b"},"password_secret":"ref"}"""
        val expected =
            """{"headers":[{"name":"Authorization","value":"***"},{"name":"Accept","value":"ok"}],""" +
                """"nested":{"accessToken":"***","Set-Cookie":"***"},"password_secret":"ref"}"""
        val tool = UIMessagePart.Tool("id", "lookup", raw, listOf(UIMessagePart.Text(raw)))
        val message = UIMessage.assistant("result").copy(parts = listOf(tool))
        val projected = CloudTextMasker("chat") { key }.messages(listOf(message)).single().getTools().single()
        assertEquals(Json.parseToJsonElement(expected), projected.inputAsJsonObject())
        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement((projected.output.single() as UIMessagePart.Text).text))
        assertEquals(raw, tool.input)
        assertEquals(raw, (tool.output.single() as UIMessagePart.Text).text)
        val disabled = CloudTextMasker("chat", CloudTextMaskingRules(categories = emptySet())) { key }
        assertSame(message, disabled.messages(listOf(message)).single())
    }

    @Test
    fun `grouped local phones preserve formatting only in the display mapping and cards still need Luhn`() {
        val masker = CloudTextMasker("chat") { key }
        for (number in listOf("138 1234 5678", "138-1234-5678", "86 138.1234.5678")) {
            val marker = masker.mask(number)
            assertTrue(marker.matches(Regex("""\[CLMA_PHONE_[a-f0-9]{24}]""")))
            assertEquals(number, masker.contactAliases()[marker])
            assertEquals(marker, masker.mask(marker))
        }
        assertEquals("138-1234-56789", masker.mask("138-1234-56789"))
        assertMasking(
            CloudMaskCategory.BANK_CARD,
            listOf("4111 1111 1111 1111", "4111-1111-1111-1111", "4000 0000 0000 0000 006"),
            listOf("4111-1111-1111-1112", "4111 1111 1111 111", "4000 0000 0000 0000 007"),
        )
    }

    @Test
    fun `international placeholders survive remasking and restore through the session display aliases`() =
        runBlocking {
            val aliases = ChatContactAliases()
            val rules = CloudTextMaskingRules(CloudMaskCategory.entries.toSet(), customPatterns = "CLMA_[A-Z_]+_[a-f0-9]{24}")
            val session = testSession(rules, aliases)
            val input = "+44 20 7946 0958，123-45-6789，护照号 E12345678，GB82 WEST 1234 5698 7654 32，2001:db8::1"
            withContext(UsageCallContext(conversationId = "chat-a")) {
                val masked = session.maskToolText(input)
                val mapping = aliases.observe("chat-a").first()
                assertEquals(5, mapping.size)
                assertEquals(input, masked.restoreChatContacts(mapping))
                assertEquals(masked, session.maskToolText(masked))
                assertEquals(masked, masked.restoreChatContacts(aliases.observe("chat-b").first()))

                val hidden = testSession(rules.copy(showContactsInChat = false), aliases)
                withContext(UsageCallContext(conversationId = "chat-c")) {
                    assertTrue(aliases.observe("chat-c").first().isEmpty())
                    assertEquals(masked.count { it == '[' }, hidden.maskToolText(input).count { it == '[' })
                    assertTrue(aliases.observe("chat-c").first().isEmpty())
                }
            }
        }

    @Test
    fun `saved category names remain compatible and unknown or missing categories use defaults`() {
        val legacy = Json.decodeFromString<CloudTextMaskingRules>("""{"categories":["ID","PHONE"]}""")
        assertEquals(setOf(CloudMaskCategory.ID, CloudMaskCategory.PHONE), legacy.categories)
        val unknown = Json.decodeFromString<CloudTextMaskingRules>("""{"categories":["FUTURE"],"customPatterns":"case"}""")
        assertEquals(CloudMaskCategory.defaults, unknown.categories)
        assertEquals("case", unknown.customPatterns)
        assertEquals(CloudMaskCategory.defaults, Json.decodeFromString<CloudTextMaskingRules>("{}").categories)
        assertEquals(emptySet<CloudMaskCategory>(), Json.decodeFromString<CloudTextMaskingRules>("""{"categories":[]}""").categories)

        val all = CloudTextMaskingRules(CloudMaskCategory.entries.toSet())
        assertEquals(all, Json.decodeFromString<CloudTextMaskingRules>(Json.encodeToString(all)))
    }

    private fun assertMasking(
        category: CloudMaskCategory,
        positives: List<String>,
        negatives: List<String>,
    ) {
        val masker = CloudTextMasker("chat", CloudTextMaskingRules(categories = setOf(category))) { key }
        val defaults = CloudTextMasker("chat") { key }
        val token = Regex("""\[CLMA_${category}_[a-f0-9]{24}]""")
        for (input in positives) {
            assertTrue(input, masker.mask(input).matches(token))
            assertEquals(input, defaults.mask(input))
        }
        for (input in negatives) {
            assertEquals(input, masker.mask(input))
        }
    }

    private fun testSession(
        rules: CloudTextMaskingRules?,
        aliases: ChatContactAliases = ChatContactAliases(),
    ) = CloudTextMaskingSession(
        {
            rules?.let { CloudTextMasker(currentUsageCallContext()?.conversationId ?: "request", it) { key } }
        },
        aliases,
    )

    private class RecordingProvider : Provider<ProviderSetting> {
        lateinit var messages: List<UIMessage>
        var calls = 0

        override suspend fun listModels(providerSetting: ProviderSetting): List<Model> = emptyList()

        override suspend fun generateImage(
            providerSetting: ProviderSetting,
            params: ImageGenerationParams,
        ): Flow<ImageGenerationItem> = error("not exercised")

        override suspend fun generateText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ): TextGenerationResult {
            this.messages = messages
            calls++
            val text = messages.single().toText()
            val reply =
                UIMessage.assistant(text).let {
                    it.copy(parts = it.parts + UIMessagePart.Tool("t", "mail", """{"to":"$text"}"""))
                }
            return TextGenerationResult("1", params.model.modelId, reply)
        }

        override suspend fun streamText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ): Flow<StreamChunk> {
            this.messages = messages
            calls++
            return flowOf(StreamChunk.TextDelta("t", messages.single().toText()), StreamChunk.Finish())
        }
    }
}
