package com.clma.common.http

import android.content.Context
import android.os.Build
import java.util.Locale
import kotlin.math.max

class AcceptLanguageBuilder private constructor(
    private val locales: List<Locale>,
    private val options: Options,
) {
    data class Options(
        val maxLanguages: Int = 6,
        val qStep: Double = 0.1,
        val minQ: Double = 0.1,
        val includeGenericLanguage: Boolean = true,
        val deduplicate: Boolean = true,
    )

    companion object {
        fun fromJvmSystem(options: Options = Options()): AcceptLanguageBuilder =
            withLocales(listOf(Locale.getDefault()), options)

        fun fromAndroid(context: Context, options: Options = Options()): AcceptLanguageBuilder {
            val configuration = context.resources.configuration
            val locales = if (Build.VERSION.SDK_INT >= 24) {
                val preferred = configuration.locales
                List(preferred.size()) { checkNotNull(preferred[it]) }
            } else {
                @Suppress("DEPRECATION")
                listOf(configuration.locale)
            }
            return withLocales(locales, options)
        }

        fun withLocales(locales: List<Locale>, options: Options = Options()): AcceptLanguageBuilder =
            AcceptLanguageBuilder(locales, options)
    }

    private fun Locale.headerTag(): String = toLanguageTag().ifBlank {
        buildString {
            append(language)
            if (country.isNotBlank()) append('-').append(country)
            if (variant.isNotBlank()) append('-').append(variant)
        }
    }

    private fun quality(index: Int): String {
        val weight = max(1.0 - index * options.qStep, options.minQ)
        return String.format(Locale.ROOT, "%.3f", weight).trimEnd('0').removeSuffix(".")
    }

    fun build(): String {
        val tags = buildList {
            for (locale in locales) {
                val tag = locale.headerTag()
                if (tag.isNotBlank()) add(tag)
                val boundary = tag.indexOf('-')
                if (options.includeGenericLanguage && boundary > 0) {
                    add(tag.substring(0, boundary))
                }
            }
        }
        val ordered = if (options.deduplicate) tags.distinct() else tags
        return ordered.take(options.maxLanguages.coerceAtLeast(1))
            .mapIndexed { index, tag ->
                if (index == 0) tag else "$tag;q=${quality(index)}"
            }
            .joinToString(", ")
    }
}
