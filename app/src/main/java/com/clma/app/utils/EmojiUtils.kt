package com.clma.app.utils

import android.content.Context
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object EmojiUtils {
    private val tones = listOf("1F3FB", "1F3FC", "1F3FD", "1F3FE", "1F3FF")

    fun loadEmoji(context: Context): EmojiData {
        val text = context.assets.open("emoji/categories.with.modifiers.min.json")
            .bufferedReader().use { it.readText() }
        val root = JsonInstant.parseToJsonElement(text).jsonObject
        val categories = root["emojis"]!!.jsonObject.map { (category, children) ->
            val sections = children.jsonObject.map { (section, items) ->
                EmojiSubCategory(section, items.jsonArray.map(::readEmoji))
            }
            EmojiCategory(category, sections)
        }
        return EmojiData(root["@version"]?.jsonPrimitive?.content ?: "unknown", categories)
    }

    private fun readEmoji(element: JsonElement): Emoji {
        val fields = element.jsonObject
        return Emoji(
            name = fields["name"]?.jsonPrimitive?.content ?: "unknown",
            emoji = fields["emoji"]?.jsonPrimitive?.content ?: "unknown",
            code = fields["code"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
        )
    }

    fun codeToEmoji(codes: List<String>): String = buildString {
        for (code in codes) append(Character.toChars(code.toInt(16)))
    }

    private fun Emoji.baseCodes() = code.filterNot { it in tones }

    fun areEmojiVariants(emoji1: Emoji, emoji2: Emoji): Boolean {
        val base = emoji1.baseCodes()
        return base.isNotEmpty() && base == emoji2.baseCodes()
    }

    private fun toneRank(item: Emoji): Int {
        val first = item.code.firstOrNull { it in tones } ?: return -1
        return tones.indexOf(first)
    }

    fun groupEmojisByVariants(emojis: List<Emoji>): Map<Emoji, List<Emoji>> {
        val groups = linkedMapOf<Emoji, List<Emoji>>()
        val processed = mutableSetOf<Emoji>()
        // Index once while retaining the input order of matching candidates.
        val candidates = emojis.groupBy { it.baseCodes() }
        for (item in emojis) {
            if (!processed.add(item)) continue
            val group = mutableListOf(item)
            val base = item.baseCodes()
            if (base.isNotEmpty()) {
                for (other in candidates.getValue(base)) {
                    if (other != item) {
                        group.add(other)
                        processed.add(other)
                    }
                }
            }
            group.sortBy(::toneRank)
            groups[group.first()] = group
        }
        return groups
    }
}

data class EmojiData(val version: String, val categories: List<EmojiCategory>) {
    fun getAllEmojiVariants(): Map<Emoji, List<Emoji>> =
        EmojiUtils.groupEmojisByVariants(categories.flatMap { it.subCategories }.flatMap { it.emojis })
}

data class EmojiCategory(val name: String, val subCategories: List<EmojiSubCategory>) {
    fun getEmojiVariants(): Map<Emoji, List<Emoji>> =
        EmojiUtils.groupEmojisByVariants(subCategories.flatMap { it.emojis })
}

data class EmojiSubCategory(val name: String, val emojis: List<Emoji>)

data class Emoji(val name: String, val emoji: String, val code: List<String>)
