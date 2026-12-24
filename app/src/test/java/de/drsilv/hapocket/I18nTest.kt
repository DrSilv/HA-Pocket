package de.drsilv.hapocket

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class I18nTest {
    @Test fun deutschNurAufDeutschenGeraeten() {
        val before = Locale.getDefault()
        try {
            for ((tag, want) in listOf("de-DE" to "de", "de-AT" to "de", "en-US" to "en", "uk-UA" to "en", "fr-FR" to "en")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertEquals(tag, want, tr("de", "en"))
            }
        } finally { Locale.setDefault(before) }
    }
}
