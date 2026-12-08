package com.clma.app.ui.pages.chat

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.uuid.Uuid

class ChatWallpaperFrameCacheTest {
    @Test
    fun onlyTheSameAssistantAndWallpaperCanReuseTheLastFrame() {
        val frames = ChatWallpaperFrameCache<Any>()
        val assistant = Uuid.random()
        val otherAssistant = Uuid.random()
        val frame = Any()
        frames.record(assistant, "first.jpg", frame)

        assertSame(frame, frames[assistant, "first.jpg"])
        assertNull(frames[otherAssistant, "first.jpg"])
        assertNull(frames[assistant, "second.jpg"])

        val replacement = Any()
        frames.record(otherAssistant, "second.jpg", replacement)
        assertNull(frames[assistant, "first.jpg"])
        assertSame(replacement, frames[otherAssistant, "second.jpg"])
    }

    @Test
    fun obsoleteLoadFailureDoesNotRemoveANewerFrame() {
        val frames = ChatWallpaperFrameCache<Any>()
        val assistant = Uuid.random()
        val old = Any()
        val new = Any()
        frames.record(assistant, "bg.jpg", old)
        frames.record(assistant, "bg.jpg", new)

        frames.invalidate(assistant, "bg.jpg", old)
        assertSame(new, frames[assistant, "bg.jpg"])
        frames.invalidate(assistant, "bg.jpg", new)
        assertNull(frames[assistant, "bg.jpg"])
    }
}
