package com.voyarina.caliedu

import com.voyarina.caliedu.data.LibraryFolder
import com.voyarina.caliedu.data.PdfItem
import com.voyarina.caliedu.data.PdfLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiFolderLibraryTest {

    private fun item(name: String, folder: String) =
        PdfItem(name = name, uri = "content://$folder/$name", size = 10)

    private fun folder(id: String, vararg names: String) = LibraryFolder(
        treeUri = "content://tree/$id",
        folderName = id,
        folderPath = "内部存储\\$id\\",
        items = names.map { item(it, id) },
    )

    @Test
    fun severalFoldersCoexistAndDeduplicate() {
        val a = folder("a", "1.md", "2.md")
        val b = folder("b", "3.md")
        val lib = PdfLibrary().withFolders(listOf(a, b))
        assertEquals(2, lib.allFolders.size)
        assertEquals(listOf("1.md", "2.md", "3.md"), lib.visibleItems.map { it.name })
        assertEquals("2 个文件夹", lib.folderLabel)
        assertTrue(lib.picked)
    }

    @Test
    fun replacingAFolderKeepsTheOthers() {
        val a = folder("a", "1.md")
        val b = folder("b", "3.md")
        val lib = PdfLibrary().withFolders(listOf(a, b))
        val refreshedA = a.copy(items = listOf(item("new.md", "a")))
        val next = lib.withFolders(lib.allFolders.filterNot { it.treeUri == refreshedA.treeUri } + refreshedA)
        assertEquals(listOf("3.md", "new.md"), next.visibleItems.map { it.name })
        assertEquals(2, next.allFolders.size)
    }

    @Test
    fun removingAFolderLeavesSingleFilesAlone() {
        val a = folder("a", "1.md")
        val b = folder("b", "3.md")
        val lib = PdfLibrary().withFolders(listOf(a, b)).plus(PdfItem(name = "loose.md", uri = "content://loose"))
        val next = lib.withFolders(lib.allFolders.filterNot { it.treeUri == b.treeUri })
        assertEquals(listOf("1.md", "loose.md"), next.visibleItems.map { it.name })
        assertEquals(1, next.allFolders.size)
    }

    @Test
    fun legacySingleFolderJsonStillReadable() {
        val legacy = PdfLibrary(
            treeUri = "content://tree/old",
            folderName = "old",
            folderPath = "内部存储\\old\\",
            items = listOf(item("a.md", "old")),
        )
        assertEquals(1, legacy.allFolders.size)
        assertEquals("内部存储\\old\\", legacy.folderLabel)
        assertFalse(legacy.visibleItems.isEmpty())
    }
}
