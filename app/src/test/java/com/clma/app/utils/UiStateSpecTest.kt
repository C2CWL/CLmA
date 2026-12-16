package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class UiStateSpecTest {
    @Test
    fun callbacksRunOnlyForTheirStateAndPreserveIdentity() {
        val failure = IllegalStateException()
        val states = listOf<UiState<Int>>(
            UiState.Idle, UiState.Loading, UiState.Success(42), UiState.Error(failure)
        )
        val calls = mutableListOf<Any>()
        for (state in states) {
            assertSame(state, state.onSuccess { calls.add(it) })
            assertSame(state, state.onError { calls.add(it) })
            assertSame(state, state.onLoading { calls.add("loading") })
            if (state === UiState.Idle) assertEquals(0, calls.size)
        }
        assertEquals(listOf("loading", 42, failure), calls)
    }
}
