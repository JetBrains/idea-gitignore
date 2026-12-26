// Copyright 2000-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package mobi.hsz.idea.gitignore

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.components.service
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.events.VFileCopyEvent
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import mobi.hsz.idea.gitignore.file.type.kind.UnityVcsFileType
import mobi.hsz.idea.gitignore.lang.kind.UnityVcsLanguage
import mobi.hsz.idea.gitignore.psi.IgnoreEntry
import mobi.hsz.idea.gitignore.psi.IgnoreFile
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit

class UnityVcsTest : BasePlatformTestCase() {

    fun testExactFilename() {
        val manager = FileTypeManager.getInstance()
        val type = UnityVcsFileType.INSTANCE
        assertSame(type, manager.getFileTypeByFileName("ignore.conf"))
        for (name in listOf("other.conf", ".ignore.conf", "project.ignore.conf")) {
            assertNotSame(name, type, manager.getFileTypeByFileName(name))
        }
    }

    fun testCreateRulesAfterNegativeLookup() {
        val cache = myFixture.addFileToProject("Library/ArtifactDB", "").virtualFile
        val scene = myFixture.addFileToProject("Assets/Main.unity", "").virtualFile
        assertFalse(isIgnored(cache))

        myFixture.addFileToProject("ignore.conf", "Library/\n*.csproj\n")
        assertTrue(isIgnored(cache))
        assertTrue(isIgnored(myFixture.addFileToProject("Assembly-CSharp.csproj", "").virtualFile))
        assertFalse(isIgnored(scene))
    }

    fun testRenameOrdinaryFile() {
        myFixture.addFileToProject("ignore.conf", "*.log\n")
        val file = myFixture.addFileToProject("output.log", "").virtualFile
        assertTrue(isIgnored(file))
        runWriteAction {
            file.parent.createChildDirectory(this, "Unrelated")
            file.rename(this, "output.txt")
        }
        assertFalse(isIgnored(file))
        runWriteAction { file.rename(this, "output.log") }
        assertTrue(isIgnored(file))
    }

    fun testMoveOrdinaryFileAcrossRuleBoundary() {
        val game = myFixture.addFileToProject("Game/ignore.conf", "*.log\n").virtualFile.parent
        val file = myFixture.addFileToProject("output.log", "").virtualFile
        val root = file.parent
        assertFalse(isIgnored(file))
        runWriteAction { file.move(this, game) }
        assertTrue(isIgnored(file))
        runWriteAction { file.move(this, root) }
        assertFalse(isIgnored(file))
    }

    fun testUnrelatedDirectoryCopy() {
        val rules = myFixture.addFileToProject("Game/ignore.conf", "Library/\n").virtualFile
        val game = rules.parent
        val root = game.parent
        val manager = project.service<IgnoreManager>()
        val outside = VFileCopyEvent(this, game, root.parent, "${root.name}-other")
        val inside = VFileCopyEvent(this, game, root, "Copy")
        assertNull(manager.prepareUnityChange(listOf(outside)))
        assertNotNull(manager.prepareUnityChange(listOf(inside)))
        assertFalse(isIgnored(myFixture.addFileToProject("Library/cache", "").virtualFile))
        runWriteAction { VfsUtil.copyDirectory(this, game, root.createChildDirectory(this, "Copy"), null) }
        assertTrue(isIgnored(myFixture.addFileToProject("Copy/Library/cache", "").virtualFile))
    }

    fun testUnityGeneratedFilesAndDirectoryPatterns() {
        myFixture.addFileToProject("ignore.conf", "Library/\n*.csproj\n")
        assertTrue(isIgnored(myFixture.addFileToProject("Library/ArtifactDB", "").virtualFile))
        assertTrue(isIgnored(myFixture.addFileToProject("Build/Game.csproj", "").virtualFile))
        assertFalse(isIgnored(myFixture.addFileToProject("Assets/Library", "").virtualFile))
        assertFalse(isIgnored(myFixture.addFileToProject("Game.csproj.meta", "").virtualFile))
    }

    fun testMoveDirectoryAcrossNestedRuleBoundary() {
        myFixture.addFileToProject("Game/ignore.conf", "*.csproj\n")
        myFixture.addFileToProject("Game/Build/Editor/ignore.conf", "*.log\n")
        val generated = myFixture.addFileToProject("Game/Build/Game.csproj", "").virtualFile
        val log = myFixture.addFileToProject("Game/Build/Editor/output.log", "").virtualFile
        val build = generated.parent
        val game = build.parent
        assertTrue(isIgnored(generated))
        assertTrue(isIgnored(log))

        runWriteAction { build.move(this, game.parent) }
        assertFalse(isIgnored(generated))
        assertTrue(isIgnored(log))
        runWriteAction { build.move(this, game) }
        assertTrue(isIgnored(generated))
        assertTrue(isIgnored(log))
    }

    fun testDeleteDirectoryContainingNestedRules() {
        myFixture.addFileToProject("Game/Editor/ignore.conf", "*.log\n")
        val log = myFixture.addFileToProject("Game/Editor/output.log", "").virtualFile
        assertTrue(isIgnored(log))

        runWriteAction { log.parent.parent.delete(this) }
        val replacement = myFixture.addFileToProject("Game/Editor/output.log", "").virtualFile
        assertFalse(isIgnored(replacement))
    }

    fun testIgnoredStatusChangesAfterRuleEdit() {
        val rules = myFixture.addFileToProject("ignore.conf", "*.log\n").virtualFile
        val log = myFixture.addFileToProject("output.log", "").virtualFile
        val txt = myFixture.addFileToProject("output.txt", "").virtualFile
        assertTrue(isIgnored(log))
        assertFalse(isIgnored(txt))
        runWriteAction { VfsUtil.saveText(rules, "*.txt\n") }
        assertFalse(isIgnored(log))
        assertTrue(isIgnored(txt))
    }

    fun testIgnoredStatusAfterRenameAndRestore() {
        val rules = myFixture.addFileToProject("ignore.conf", "*.log\n").virtualFile
        val log = myFixture.addFileToProject("output.log", "").virtualFile

        assertTrue(isIgnored(log))
        runWriteAction { rules.rename(this, "other.conf") }
        assertFalse(isIgnored(log))
        runWriteAction { rules.rename(this, "ignore.conf") }
        assertTrue(isIgnored(log))
    }

    fun testIgnoredStatusAfterDelete() {
        val rules = myFixture.addFileToProject("ignore.conf", "*.log\n").virtualFile
        val log = myFixture.addFileToProject("output.log", "").virtualFile

        assertTrue(isIgnored(log))
        runWriteAction { rules.delete(this) }
        assertFalse(isIgnored(log))
    }

    private fun isIgnored(file: VirtualFile): Boolean {
        val manager = project.service<IgnoreManager>()
        return ApplicationManager.getApplication().executeOnPooledThread(
            Callable { runReadAction { manager.isFileIgnored(file) } }
        ).get(10, TimeUnit.SECONDS)
    }

    fun testUnityVcsEntries() {
        val file = myFixture.configureByText("ignore.conf", "Library\n*.log\n")
        val language = UnityVcsLanguage.INSTANCE
        assertTrue(file is IgnoreFile)
        assertSame(language, file.language)
        assertSame(language, IgnoreBundle.obtainLanguage(file.virtualFile))
        assertSame(language, IgnoreBundle.VCS_LANGUAGES["Unity VCS"])

        val entries = file.children.filterIsInstance<IgnoreEntry>()
        assertEquals(listOf("Library", "*.log"), entries.map { it.value })
        assertTrue(entries.all { it.syntax == IgnoreBundle.Syntax.GLOB })
    }
}
