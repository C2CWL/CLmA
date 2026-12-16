package com.clma.app.ui.components.ui

import com.clma.app.service.ChatErrorSolution
import com.clma.app.utils.ErrorAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ErrorCardActionTest {
    @Test
    fun explicitSolutionOverridesInferredDestination() {
        assertNull(errorCardAction(null, null))
        assertEquals(ErrorAction.OpenLogs, errorCardAction(null, ErrorAction.OpenLogs))
        assertEquals(
            ErrorAction.OpenModelSettings,
            errorCardAction(ChatErrorSolution.CheckFastModelSettings, ErrorAction.OpenLogs),
        )
    }
}
