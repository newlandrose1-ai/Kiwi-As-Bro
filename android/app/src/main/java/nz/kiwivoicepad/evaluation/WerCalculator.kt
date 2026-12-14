package nz.kiwivoicepad.evaluation

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class AlignmentResult(
    val substitutions: Int,
    val deletions: Int,
    val insertions: Int,
    val referenceWordCount: Int,
    val werPercent: Float?,
    val referenceWordOccurrences: Map<String, Int>,
    val referenceWordErrors: Map<String, Int>,
    val substitutionPairs: List<Pair<String, String>>,
) {
    val totalErrors: Int
        get() = substitutions + deletions + insertions
}

object WerCalculator {

    private val NZ_LOCALE: Locale = Locale("en", "NZ")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val EDGE_PUNCTUATION = setOf(
        '.', ',', '!', '?', ';', ':', '"', '\'', '(', ')', '[', ']', '{', '}',
        '«', '»', '—', '–', '-', '…', '“', '”', '‘', '’', '/', '\\',
    )

    fun tokenize(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return text
            .trim()
            .split(WHITESPACE_REGEX)
            .mapNotNull { rawToken ->
                val normalizedQuotes = rawToken
                    .replace('\u2019', '\'')
                    .replace('\u2018', '\'')
                    .replace('\u201C', '"')
                    .replace('\u201D', '"')
                val trimmed = normalizedQuotes.trim { ch -> ch in EDGE_PUNCTUATION }
                val lower = trimmed.lowercase(NZ_LOCALE)
                lower.takeIf { token -> token.any { it.isLetterOrDigit() } }
            }
    }

    fun align(referenceText: String, hypothesisText: String): AlignmentResult {
        val refTokens = tokenize(referenceText)
        val hypTokens = tokenize(hypothesisText)
        val n = refTokens.size
        val m = hypTokens.size

        if (n == 0) {
            return AlignmentResult(
                substitutions = 0,
                deletions = 0,
                insertions = m,
                referenceWordCount = 0,
                werPercent = null,
                referenceWordOccurrences = emptyMap(),
                referenceWordErrors = emptyMap(),
                substitutionPairs = emptyList(),
            )
        }

        // dp[i][j] = minimum (S + D + I) aligning refTokens[0 until i] with hypTokens[0 until j]
        val dp = Array(n + 1) { IntArray(m + 1) }
        // op[i][j]: 0 = match, 1 = substitution, 2 = deletion (skip ref[i-1]), 3 = insertion (skip hyp[j-1])
        val op = Array(n + 1) { IntArray(m + 1) }

        for (i in 1..n) {
            dp[i][0] = i
            op[i][0] = OP_DELETE
        }
        for (j in 1..m) {
            dp[0][j] = j
            op[0][j] = OP_INSERT
        }

        for (i in 1..n) {
            val refWord = refTokens[i - 1]
            for (j in 1..m) {
                val hypWord = hypTokens[j - 1]
                if (refWord == hypWord) {
                    dp[i][j] = dp[i - 1][j - 1]
                    op[i][j] = OP_MATCH
                } else {
                    val subCost = dp[i - 1][j - 1] + 1
                    val delCost = dp[i - 1][j] + 1
                    val insCost = dp[i][j - 1] + 1

                    when {
                        subCost <= delCost && subCost <= insCost -> {
                            dp[i][j] = subCost
                            op[i][j] = OP_SUBSTITUTE
                        }
                        delCost <= insCost -> {
                            dp[i][j] = delCost
                            op[i][j] = OP_DELETE
                        }
                        else -> {
                            dp[i][j] = insCost
                            op[i][j] = OP_INSERT
                        }
                    }
                }
            }
        }

        var i = n
        var j = m
        var substitutions = 0
        var deletions = 0
        var insertions = 0
        val occurrences = LinkedHashMap<String, Int>()
        val errorsByRefWord = LinkedHashMap<String, Int>()
        val subPairsReversed = mutableListOf<Pair<String, String>>()

        refTokens.forEach { token ->
            occurrences[token] = (occurrences[token] ?: 0) + 1
        }

        while (i > 0 || j > 0) {
            when (op[i][j]) {
                OP_MATCH -> {
                    i--
                    j--
                }
                OP_SUBSTITUTE -> {
                    val refWord = refTokens[i - 1]
                    val hypWord = hypTokens[j - 1]
                    substitutions++
                    errorsByRefWord[refWord] = (errorsByRefWord[refWord] ?: 0) + 1
                    subPairsReversed.add(refWord to hypWord)
                    i--
                    j--
                }
                OP_DELETE -> {
                    val refWord = refTokens[i - 1]
                    deletions++
                    errorsByRefWord[refWord] = (errorsByRefWord[refWord] ?: 0) + 1
                    i--
                }
                OP_INSERT -> {
                    insertions++
                    j--
                }
                else -> break
            }
        }

        val totalErrors = substitutions + deletions + insertions
        val werPercent = (totalErrors.toFloat() / n.toFloat()) * 100f

        return AlignmentResult(
            substitutions = substitutions,
            deletions = deletions,
            insertions = insertions,
            referenceWordCount = n,
            werPercent = werPercent,
            referenceWordOccurrences = occurrences,
            referenceWordErrors = errorsByRefWord,
            substitutionPairs = subPairsReversed.asReversed(),
        )
    }

    fun analyze(samples: List<AccuracyLabSample>): AccuracyLabAnalytics {
        val sampleMetricsById = LinkedHashMap<String, SampleWerMetrics>(samples.size)
        val rawAlignmentsById = LinkedHashMap<String, AlignmentResult>(samples.size)
        val correctedAlignmentsById = LinkedHashMap<String, AlignmentResult>(samples.size)

        val wordTotals = LinkedHashMap<String, Int>()
        val wordErrors = LinkedHashMap<String, Int>()
        val substitutionCounts = LinkedHashMap<Pair<String, String>, Int>()

        samples.forEach { sample ->
            val rawAlignment = align(sample.referenceText, sample.rawTranscript)
            val correctedAlignment = align(sample.referenceText, sample.correctedTranscript)

            rawAlignmentsById[sample.id] = rawAlignment
            correctedAlignmentsById[sample.id] = correctedAlignment

            sampleMetricsById[sample.id] = SampleWerMetrics(
                rawWerPercent = rawAlignment.werPercent,
                correctedWerPercent = correctedAlignment.werPercent,
                rawSubstitutions = rawAlignment.substitutions,
                rawDeletions = rawAlignment.deletions,
                rawInsertions = rawAlignment.insertions,
                substitutions = correctedAlignment.substitutions,
                deletions = correctedAlignment.deletions,
                insertions = correctedAlignment.insertions,
                referenceWordCount = correctedAlignment.referenceWordCount,
            )

            if (correctedAlignment.referenceWordCount > 0) {
                correctedAlignment.referenceWordOccurrences.forEach { (word, count) ->
                    wordTotals[word] = (wordTotals[word] ?: 0) + count
                }
                correctedAlignment.referenceWordErrors.forEach { (word, count) ->
                    wordErrors[word] = (wordErrors[word] ?: 0) + count
                }
                correctedAlignment.substitutionPairs.forEach { pair ->
                    substitutionCounts[pair] = (substitutionCounts[pair] ?: 0) + 1
                }
            }
        }

        // Report each accent subgroup strictly separately — never compute a single aggregate WER score.
        val subgroupSummaries = AccuracySubgroup.entries.map { subgroup ->
            val subgroupSamples = samples.filter { it.subgroup == subgroup }
            var evaluatedCount = 0
            var totalRefWords = 0
            var rawErrors = 0
            var correctedErrors = 0

            subgroupSamples.forEach { sample ->
                val raw = rawAlignmentsById[sample.id]
                val corrected = correctedAlignmentsById[sample.id]
                if (raw != null && corrected != null && corrected.referenceWordCount > 0) {
                    evaluatedCount++
                    totalRefWords += corrected.referenceWordCount
                    rawErrors += raw.totalErrors
                    correctedErrors += corrected.totalErrors
                }
            }

            val rawWer = if (totalRefWords > 0) {
                (rawErrors.toFloat() / totalRefWords.toFloat()) * 100f
            } else {
                null
            }
            val correctedWer = if (totalRefWords > 0) {
                (correctedErrors.toFloat() / totalRefWords.toFloat()) * 100f
            } else {
                null
            }

            SubgroupEvaluationSummary(
                subgroup = subgroup,
                sampleCount = subgroupSamples.size,
                wordErrorRatePercent = correctedWer,
                rawWerPercent = rawWer,
                evaluatedSampleCount = evaluatedCount,
                totalReferenceWords = totalRefWords,
                rawErrors = rawErrors,
                correctedErrors = correctedErrors,
            )
        }

        val worstWords = wordErrors.entries
            .filter { it.value > 0 }
            .map { (word, errCount) ->
                val totalCount = (wordTotals[word] ?: errCount).coerceAtLeast(errCount)
                WordErrorStat(
                    referenceWord = word,
                    errorCount = errCount,
                    totalCount = totalCount,
                    errorRatePercent = (errCount.toFloat() / totalCount.toFloat()) * 100f,
                )
            }
            .sortedWith(
                compareByDescending<WordErrorStat> { it.errorCount }
                    .thenByDescending { it.errorRatePercent }
                    .thenBy { it.referenceWord }
            )
            .take(MAX_REPORTED_PATTERNS)

        val frequentSubstitutions = substitutionCounts.entries
            .map { (pair, count) ->
                SubstitutionPattern(
                    expectedWord = pair.first,
                    actualWord = pair.second,
                    count = count,
                )
            }
            .sortedWith(
                compareByDescending<SubstitutionPattern> { it.count }
                    .thenBy { it.expectedWord }
                    .thenBy { it.actualWord }
            )
            .take(MAX_REPORTED_PATTERNS)

        return AccuracyLabAnalytics(
            subgroupSummaries = subgroupSummaries,
            worstWords = worstWords,
            frequentSubstitutions = frequentSubstitutions,
            sampleMetricsById = sampleMetricsById,
        )
    }

    fun exportCsv(
        samples: List<AccuracyLabSample>,
        analytics: AccuracyLabAnalytics = analyze(samples),
    ): String {
        val sb = StringBuilder()
        sb.appendLine(
            "record_type,sample_id,created_at_iso,subgroup,engine,accent_profile,duration_seconds," +
                "reference_text,raw_transcript,corrected_transcript,raw_wer_percent,corrected_wer_percent," +
                "substitutions,deletions,insertions,reference_words"
        )

        samples.forEach { sample ->
            val metrics = analytics.sampleMetricsById[sample.id] ?: SampleWerMetrics()
            val isoTime = DateTimeFormatter.ISO_INSTANT.format(
                Instant.ofEpochMilli(sample.createdAtEpochMs).atOffset(ZoneOffset.UTC)
            )
            sb.appendLine(
                listOf(
                    "sample",
                    sample.id,
                    isoTime,
                    sample.subgroup.name,
                    sample.engineName,
                    sample.accentProfileName,
                    String.format(Locale.US, "%.2f", sample.durationSeconds),
                    sample.referenceText,
                    sample.rawTranscript,
                    sample.correctedTranscript,
                    metrics.rawWerPercent?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                    metrics.correctedWerPercent?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                    metrics.substitutions.toString(),
                    metrics.deletions.toString(),
                    metrics.insertions.toString(),
                    metrics.referenceWordCount.toString(),
                ).joinToString(",") { escapeCsvField(it) }
            )
        }

        // Export subgroup summaries independently; never emit a combined aggregate WER row.
        analytics.subgroupSummaries.forEach { summary ->
            sb.appendLine(
                listOf(
                    "subgroup_summary",
                    summary.subgroup.name,
                    "",
                    summary.subgroup.name,
                    "",
                    "",
                    "",
                    "samples=${summary.sampleCount};evaluated=${summary.evaluatedSampleCount}",
                    "",
                    "",
                    summary.rawWerPercent?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                    summary.wordErrorRatePercent?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                    "",
                    "",
                    "",
                    summary.totalReferenceWords.toString(),
                ).joinToString(",") { escapeCsvField(it) }
            )
        }

        return sb.toString()
    }

    private fun escapeCsvField(value: String): String {
        val needsQuoting = value.contains(',') ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        if (!needsQuoting) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }

    private const val OP_MATCH = 0
    private const val OP_SUBSTITUTE = 1
    private const val OP_DELETE = 2
    private const val OP_INSERT = 3
    private const val MAX_REPORTED_PATTERNS = 10
}
