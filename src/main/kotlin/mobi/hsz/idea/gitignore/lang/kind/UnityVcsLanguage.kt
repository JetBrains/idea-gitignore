// Copyright 2000-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package mobi.hsz.idea.gitignore.lang.kind

import mobi.hsz.idea.gitignore.file.type.kind.UnityVcsFileType
import mobi.hsz.idea.gitignore.lang.IgnoreLanguage

/**
 * Unity VCS [IgnoreLanguage] definition.
 */
class UnityVcsLanguage private constructor() : IgnoreLanguage("Unity VCS", "ignore.conf") {

    companion object {
        val INSTANCE = UnityVcsLanguage()
    }

    override val fileType
        get() = UnityVcsFileType.INSTANCE

    override val filename
        get() = extension

    override val isVCS
        get() = true
}
