package io.github.beppe2880.opencodemobile.core.data.stt

import java.util.Locale

internal actual fun appLanguage(): String? = Locale.getDefault().toLanguageTag()
