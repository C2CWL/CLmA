package com.clma.app.utils

import com.clma.app.R
import com.clma.app.ui.pages.setting.SettingsSearchTestStrings
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorLocalizationTest {
    private val zh = SettingsSearchTestStrings.chinese

    @Test fun cooldownPreservesNestedLimitAndRawDetails() {
        val raw = "model_cooldown: All credentials for model example are cooling down " +
            "(last error: usage_limit_reached: The usage limit has been reached)"
        val error = IOException(raw).explainForUser()
        assertEquals("模型暂时不可用", zh(error.title))
        assertEquals(R.string.error_model_cooldown_limit_reason, error.reason)
        assertEquals(ErrorAction.SwitchModel, error.action)
        assertTrue(error.detail.contains(raw))
        assertEquals(R.string.error_model_cooldown_reason,
            IOException("model_cooldown (last error: timeout)").explainForUser().reason)
        assertEquals(R.string.error_usage_limit, IOException("HTTP 429: usage_limit_reached").summaryTitle(true))
        assertEquals(R.string.ui_io, IOException(raw).summaryTitle(false))
    }

    @Test fun wrappedTransportFailuresKeepOriginalDetail() {
        for ((message, label) in mapOf(
            "connection reset by peer" to "连接被重置",
            "Broken pipe" to "连接已断开",
            "Socket closed" to "连接已关闭",
            "Unexpected end of stream" to "数据流意外中断",
            "Stream was reset: CANCEL" to "数据流被重置",
            "Unable to resolve host example.org" to "无法解析服务器地址",
            "Connection refused" to "连接被拒绝",
            "Read timed out" to "读取数据超时",
        )) {
            val cause = SocketException(message)
            assertEquals(label, IOException("wrapper", cause).userMessage(zh))
            assertTrue(cause.explainForUser().detail.contains(message))
        }
    }

    @Test fun exactTransportLabelsSurviveRepeatedAndWrappedCauses() {
        val offline = IllegalStateException("offline", IllegalStateException("offline"))
        assertEquals(zh(R.string.error_explain_network_title), offline.userMessage(zh, provider = true))
        assertEquals(R.string.error_explain_timeout_title, IOException("wrapper", IOException("timeout")).summaryTitle())
        assertEquals(R.string.ui_io, IOException("offline cache missing").summaryTitle())
    }

    @Test fun fileAndServiceFailuresAreDistinct() {
        assertEquals(R.string.ui_io, IOException("other").explainForUser().title)
        assertEquals(R.string.error_explain_storage_title, FileNotFoundException().explainForUser().title)
        assertEquals(R.string.ui_full, IOException("ENOSPC").summaryTitle())
        assertEquals(R.string.ui_not_found, IOException("HTTP 404").summaryTitle())
        assertEquals(R.string.error_explain_model_title, IOException("HTTP 404").summaryTitle(provider = true))
        assertEquals(R.string.error_explain_rate_limit_title, IOException("HTTP 429").summaryTitle())
        assertEquals(R.string.ui_unauthorized, IOException("HTTP 401").summaryTitle())
        assertEquals(R.string.ui_server_error, IOException("HTTP 503").summaryTitle())
        assertTrue(IOException("unusual detail").userMessage(zh).contains("unusual detail"))
        assertEquals("文件已移动", IOException("文件已移动").userMessage(zh))
    }

    @Test fun uiStringsHaveChineseTextAndMatchingFormatArguments() {
        val args = Regex("%[0-9]+[$][ds]|%%")
        val keys = SettingsSearchTestStrings.en.keys.filter { it.startsWith("ui_") }
        assertTrue("Missing UI resources", "ui_raw_error" in keys)
        for (key in keys) {
            val english = SettingsSearchTestStrings.en.getValue(key)
            val chinese = SettingsSearchTestStrings.zh.getValue(key)
            assertTrue(key, key == "ui_raw_error" || chinese.any { it in '一'..'鿿' })
            assertEquals(key, args.findAll(english).map { it.value }.sorted().toList(),
                args.findAll(chinese).map { it.value }.sorted().toList())
        }
    }
}
