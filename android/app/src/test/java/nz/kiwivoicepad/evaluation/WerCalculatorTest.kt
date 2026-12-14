package nz.kiwivoicepad.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WerCalculatorTest {

    @Test
    fun calculatesZeroWerForExactMatchIgnoringPunctuationAndCase() {
        val result = WerCalculator.align(
            referenceText = "Kia ora, Ngāi Tahu whānau in Ōtautahi!",
            hypothesisText = "kia ora ngāi tahu whānau in Ōtautahi",
        )

        assertEquals(7, result.referenceWordCount)
        assertEquals(0, result.substitutions)
        assertEquals(0, result.deletions)
        assertEquals(0, result.insertions)
        assertEquals(0f, result.werPercent!!, 0.01f)
    }

    @Test
    fun treatsMissingMaoriMacronAsSubstitutionError() {
        val result = WerCalculator.align(
            referenceText = "Meeting in Ōtautahi with whānau",
            hypothesisText = "Meeting in Otautahi with whanau",
        )

        assertEquals(5, result.referenceWordCount)
        assertEquals(2, result.substitutions)
        assertEquals(0, result.deletions)
        assertEquals(0, result.insertions)
        assertEquals(40f, result.werPercent!!, 0.01f)
    }

    @Test
    fun computesSubstitutionsDeletionsAndInsertionsCorrectly() {
        // Ref: the nurse works on the third floor (7 words)
        // Hyp: a nuss works on third floor today
        // Sub(the->a), Sub(nurse->nuss), Del(the), Ins(today) => 4 errors / 7 = 57.14%
        val result = WerCalculator.align(
            referenceText = "the nurse works on the third floor",
            hypothesisText = "a nuss works on third floor today",
        )

        assertEquals(7, result.referenceWordCount)
        assertEquals(2, result.substitutions)
        assertEquals(1, result.deletions)
        assertEquals(1, result.insertions)
        assertEquals(400f / 7f, result.werPercent!!, 0.05f)
    }

    @Test
    fun reportsFiveSubgroupsIndependentlyAndSurfacesWorstWordsAndSubstitutions() {
        val samples = listOf(
            AccuracyLabSample(
                id = "s1",
                createdAtEpochMs = 1L,
                subgroup = AccuracySubgroup.GENERAL_NZ,
                referenceText = "I bet the bat bit the net",
                rawTranscript = "I bit the bet bit the net",
                correctedTranscript = "I bit the bet bit the net",
            ),
            AccuracyLabSample(
                id = "s2",
                createdAtEpochMs = 2L,
                subgroup = AccuracySubgroup.SOUTHLAND_OTAGO,
                referenceText = "The nurse works on third",
                rawTranscript = "The nuss works on third",
                correctedTranscript = "The nurse works on third",
            ),
            AccuracyLabSample(
                id = "s3",
                createdAtEpochMs = 3L,
                subgroup = AccuracySubgroup.MAORI_CONTENT,
                referenceText = "Ngāi Tahu in Ōtautahi",
                rawTranscript = "Nigh Tahu in Otautahi",
                correctedTranscript = "Ngāi Tahu in Ōtautahi",
            ),
            AccuracyLabSample(
                id = "s4",
                createdAtEpochMs = 4L,
                subgroup = AccuracySubgroup.NOISY_AUDIO,
                referenceText = "Grab kai from Countdown",
                rawTranscript = "Grab guy from",
                correctedTranscript = "Grab guy from",
            ),
            AccuracyLabSample(
                id = "s5",
                createdAtEpochMs = 5L,
                subgroup = AccuracySubgroup.OLDER_SPEAKERS,
                referenceText = "Send KiwiSaver to Whangārei",
                rawTranscript = "Send KiwiSaver to Whangarei",
                correctedTranscript = "Send KiwiSaver to Whangarei",
            ),
        )

        val analytics = WerCalculator.analyze(samples)
        val bySubgroup = analytics.subgroupSummaries.associateBy { it.subgroup }

        // General NZ: 2 errors / 7 ref words
        assertEquals(1, bySubgroup[AccuracySubgroup.GENERAL_NZ]?.sampleCount)
        assertEquals(200f / 7f, bySubgroup[AccuracySubgroup.GENERAL_NZ]?.wordErrorRatePercent!!, 0.05f)

        // Southland/Otago: Raw 20% -> Corrected 0%
        assertEquals(20f, bySubgroup[AccuracySubgroup.SOUTHLAND_OTAGO]?.rawWerPercent!!, 0.05f)
        assertEquals(0f, bySubgroup[AccuracySubgroup.SOUTHLAND_OTAGO]?.wordErrorRatePercent!!, 0.05f)

        // Maori Content: Raw 50% (nigh, otautahi) -> Corrected 0%
        assertEquals(50f, bySubgroup[AccuracySubgroup.MAORI_CONTENT]?.rawWerPercent!!, 0.05f)
        assertEquals(0f, bySubgroup[AccuracySubgroup.MAORI_CONTENT]?.wordErrorRatePercent!!, 0.05f)

        // Noisy Audio: 1 sub (kai->guy) + 1 del (countdown) = 2/4 = 50%
        assertEquals(50f, bySubgroup[AccuracySubgroup.NOISY_AUDIO]?.wordErrorRatePercent!!, 0.05f)

        // Older Speakers: 1 sub (whangārei -> whangarei) = 1/4 = 25%
        assertEquals(25f, bySubgroup[AccuracySubgroup.OLDER_SPEAKERS]?.wordErrorRatePercent!!, 0.05f)

        assertTrue(analytics.worstWords.any { it.referenceWord == "kai" && it.errorCount == 1 })
        assertTrue(analytics.worstWords.any { it.referenceWord == "whangārei" && it.errorCount == 1 })
        assertTrue(
            analytics.frequentSubstitutions.any {
                it.expectedWord == "whangārei" && it.actualWord == "whangarei" && it.count == 1
            }
        )
    }

    @Test
    fun leavesWerNullWhenReferenceTextIsBlankAndEscapesCsv() {
        val sample = AccuracyLabSample(
            id = "s_blank",
            createdAtEpochMs = 1_700_000_000_000L,
            subgroup = AccuracySubgroup.GENERAL_NZ,
            referenceText = "",
            rawTranscript = "Hello, \"world\"",
            correctedTranscript = "Hello, \"world\"",
            durationSeconds = 1.5f,
        )

        val analytics = WerCalculator.analyze(listOf(sample))
        val generalSummary = analytics.subgroupSummaries.first { it.subgroup == AccuracySubgroup.GENERAL_NZ }
        assertEquals(1, generalSummary.sampleCount)
        assertEquals(0, generalSummary.evaluatedSampleCount)
        assertNull(generalSummary.wordErrorRatePercent)

        val csv = WerCalculator.exportCsv(listOf(sample), analytics)
        assertTrue(csv.contains("\"Hello, \"\"world\"\"\""))
        assertTrue(csv.contains("subgroup_summary,GENERAL_NZ"))
    }
}
