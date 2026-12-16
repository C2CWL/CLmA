package com.clma.app.ui.components.message

import org.junit.Assert.assertEquals
import org.junit.Test
import com.clma.workspace.WorkspaceStorageArea

class EditedPathTest {
    @Test fun distinguishesWorkspaceBoundaryFromLinuxPaths() {
        assertEquals(WorkspaceStorageArea.FILES to "", editedFileLocation("/workspace/"))
        assertEquals(WorkspaceStorageArea.FILES to "a/b", editedFileLocation("/workspace//a/b/"))
        assertEquals(WorkspaceStorageArea.FILES to "a/b", editedFileLocation("a/b/"))
        assertEquals(WorkspaceStorageArea.LINUX to "workspace2/x", editedFileLocation("/workspace2/x"))
        assertEquals(WorkspaceStorageArea.FILES to "", editedFileLocation("/"))
    }
}
