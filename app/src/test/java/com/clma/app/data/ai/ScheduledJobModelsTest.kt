package com.clma.app.data.ai

import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.datastore.DEFAULT_AUTO_MODEL_ID
import com.clma.app.data.datastore.Settings
import kotlin.uuid.Uuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduledJobModelsTest {
    @Test
    fun `only enabled chat models are offered or resolved from an explicit pin`() {
        val chat = Model(modelId = "chat", displayName = "Example")
        val image = Model(modelId = "image", type = ModelType.IMAGE)
        val disabled = Model(modelId = "disabled")
        val auto = Model(id = DEFAULT_AUTO_MODEL_ID, modelId = "auto")
        val settings = Settings(providers = listOf(
            ProviderSetting.OpenAI(name = "Provider", models = listOf(chat, image, auto)),
            ProviderSetting.OpenAI(enabled = false, models = listOf(disabled)),
        ))
        assertEquals(listOf(chat), settings.scheduledJobModelProviders().single().models)
        assertEquals(chat, settings.scheduledJobModel(chat.id.toString()))
        assertEquals("Example · Provider", settings.scheduledJobModelLabel(chat.id.toString()))
        for (id in listOf(image.id, disabled.id, auto.id, Uuid.random())) {
            assertNull(settings.scheduledJobModel(id.toString()))
        }
    }
}
