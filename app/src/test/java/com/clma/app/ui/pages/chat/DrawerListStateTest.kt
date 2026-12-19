package com.clma.app.ui.pages.chat

import androidx.paging.LoadState
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerListStateTest {
    @Test
    fun `cold start is not an empty result`() {
        assertEquals(DrawerListState.LOADING, drawerListState(0, LoadState.Loading))
        assertEquals(DrawerListState.CONTENT, drawerListState(4, LoadState.NotLoading(false)))
        assertEquals(DrawerListState.EMPTY, drawerListState(0, LoadState.NotLoading(false)))
    }

    @Test
    fun `refresh keeps cached rows and only offers retry without content`() {
        val failure = LoadState.Error(IllegalStateException())
        assertEquals(DrawerListState.ERROR, drawerListState(0, failure))
        assertEquals(DrawerListState.CONTENT, drawerListState(4, failure))
        assertEquals(DrawerListState.CONTENT, drawerListState(4, LoadState.Loading))
    }
}
