package nz.kiwivoicepad.glossary

import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.UncertainSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrectionEngineTest {

    private val engine = CorrectionEngine()

    private val sampleGlossary = listOf(
        GlossaryEntry(
            id = "place_otautahi",
            term = "Ōtautahi",
            category = GlossaryCategory.PLACES_AND_REGIONS,
            variants = listOf("Otautahi", "Oh tah tahi"),
        ),
        GlossaryEntry(
            id = "iwi_ngai_tahu",
            term = "Ngāi Tahu",
            category = GlossaryCategory.IWI_AND_HAPU,
            variants = listOf("Ngai Tahu", "Nigh Tahu"),
        ),
        GlossaryEntry(
            id = "maori_whanau",
            term = "whānau",
            category = GlossaryCategory.MAORI_LOANWORDS,
            variants = listOf("whanau", "farno"),
        ),
        GlossaryEntry(
            id = "brand_paknsave",
            term = "PAK'nSAVE",
            category = GlossaryCategory.BRANDS_AND_ABBREVIATIONS,
            variants = listOf("Pak and Save"),
        ),
    )

    @Test
    fun appliesGlossaryBeforePersonalDictionaryAndPreservesPunctuationAndMacrons() {
        val personal = listOf(
            PersonalDictionaryEntry(
                id = "pd_1",
                misheard = "fush",
                replacement = "fish",
                soundsLike = "foosh",
            ),
            PersonalDictionaryEntry(
                id = "pd_2",
                misheard = "Ngāi Tahu",
                replacement = "Ngāi Tahu ki Murihiku",
            ),
        )

        val result = engine.applyCorrections(
            text = "Kia ora, heading to otautahi with Nigh Tahu whanau after Pak and Save for foosh and chips!",
            glossaryEntries = sampleGlossary,
            personalDictionaryEntries = personal,
        )

        assertEquals(
            "Kia ora, heading to Ōtautahi with Ngāi Tahu ki Murihiku whānau after PAK'nSAVE for fish and chips!",
            result.correctedText,
        )
        assertTrue(result.glossaryApplied)
        assertTrue(result.personalDictionaryApplied)
    }

    @Test
    fun preservesSentenceStartCapitalisationForLowercaseLoanwords() {
        val result = engine.applyCorrections(
            text = "Whanau are meeting in Otautahi.",
            glossaryEntries = sampleGlossary,
            personalDictionaryEntries = emptyList(),
        )

        assertEquals("Whānau are meeting in Ōtautahi.", result.correctedText)
    }

    @Test
    fun preventsDuplicateAdjacentWordsAndDuplicatePunctuation() {
        val glossary = listOf(
            GlossaryEntry(
                id = "place_te_whanganui",
                term = "Te Whanganui-a-Tara",
                category = GlossaryCategory.PLACES_AND_REGIONS,
                variants = listOf("Whanganui a Tara"),
            ),
        )
        val personal = listOf(
            PersonalDictionaryEntry(
                id = "pd_punct",
                misheard = "done",
                replacement = "done.",
            ),
        )

        val duplicatePrefix = engine.applyCorrections(
            text = "Te Whanganui a Tara is windy.",
            glossaryEntries = glossary,
            personalDictionaryEntries = emptyList(),
        )
        assertEquals("Te Whanganui a Tara is windy.", duplicatePrefix.correctedText)
        assertFalse(duplicatePrefix.glossaryApplied)

        val duplicatePunct = engine.applyCorrections(
            text = "All done.",
            glossaryEntries = emptyList(),
            personalDictionaryEntries = personal,
        )
        assertEquals("All done.", duplicatePunct.correctedText)
    }

    @Test
    fun respectsWordBoundariesAndAdjustsUncertainSpans() {
        val input = "Meeting farno in otautahi."
        val otautahiStart = input.indexOf("otautahi")
        val result = engine.applyCorrections(
            text = input,
            glossaryEntries = sampleGlossary,
            personalDictionaryEntries = emptyList(),
            uncertainSpans = listOf(UncertainSpan(otautahiStart, otautahiStart + "otautahi".length)),
        )

        assertEquals("Meeting whānau in Ōtautahi.", result.correctedText)
        assertEquals(1, result.adjustedUncertainSpans.size)
        val span = result.adjustedUncertainSpans.first()
        assertEquals("Ōtautahi", result.correctedText.substring(span.start, span.endExclusive))
    }

    @Test
    fun southlandOtagoProfilePreservesPostvocalicRInNurseWords() {
        val personal = listOf(
            PersonalDictionaryEntry(
                id = "pd_nurse",
                misheard = "nurse",
                replacement = "nuss",
            ),
        )

        val result = engine.applyCorrections(
            text = "The nurse works on Tuesday.",
            glossaryEntries = emptyList(),
            personalDictionaryEntries = personal,
            accentProfile = AccentProfile.SOUTHLAND_OTAGO,
        )

        assertEquals("The nurse works on Tuesday.", result.correctedText)
    }

    @Test
    fun neverAltersUnrelatedOccurrencesOfSameSubstring() {
        val personal = listOf(
            PersonalDictionaryEntry(
                id = "pd_cat",
                misheard = "cat",
                replacement = "kākā",
            ),
            PersonalDictionaryEntry(
                id = "pd_in",
                misheard = "in",
                replacement = "into",
            ),
        )

        val result = engine.applyCorrections(
            text = "The category scatter inside there has a cat in town.",
            glossaryEntries = emptyList(),
            personalDictionaryEntries = personal,
        )

        assertEquals(
            "The category scatter inside there has a kākā into town.",
            result.correctedText,
        )
    }
}
