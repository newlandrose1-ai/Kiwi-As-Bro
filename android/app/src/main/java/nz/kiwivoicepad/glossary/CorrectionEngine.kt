package nz.kiwivoicepad.glossary

import nz.kiwivoicepad.domain.model.AccentProfile
import nz.kiwivoicepad.domain.model.UncertainSpan
import java.util.Locale

enum class CorrectionSource {
    GLOSSARY,
    PERSONAL_DICTIONARY,
}

data class AppliedCorrection(
    val originalText: String,
    val replacementText: String,
    val source: CorrectionSource,
    val matchedTrigger: String,
)

data class CorrectionResult(
    val rawText: String,
    val correctedText: String,
    val adjustedUncertainSpans: List<UncertainSpan>,
    val appliedCorrections: List<AppliedCorrection>,
) {
    val glossaryApplied: Boolean
        get() = appliedCorrections.any { it.source == CorrectionSource.GLOSSARY }

    val personalDictionaryApplied: Boolean
        get() = appliedCorrections.any { it.source == CorrectionSource.PERSONAL_DICTIONARY }
}

private data class ReplacementRule(
    val trigger: String,
    val replacement: String,
    val source: CorrectionSource,
)

class CorrectionEngine {

    fun applyCorrections(
        text: String,
        glossaryEntries: List<GlossaryEntry>,
        personalDictionaryEntries: List<PersonalDictionaryEntry>,
        accentProfile: AccentProfile = AccentProfile.GENERAL_NZ,
        uncertainSpans: List<UncertainSpan> = emptyList(),
    ): CorrectionResult {
        if (text.isBlank()) {
            return CorrectionResult(
                rawText = text,
                correctedText = text,
                adjustedUncertainSpans = uncertainSpans,
                appliedCorrections = emptyList(),
            )
        }

        val glossaryRules = buildGlossaryRules(glossaryEntries)
        val afterGlossary = applyRuleStage(
            input = text,
            rules = glossaryRules,
            accentProfile = accentProfile,
            spans = uncertainSpans,
        )

        val dictionaryRules = buildDictionaryRules(personalDictionaryEntries)
        val afterDictionary = applyRuleStage(
            input = afterGlossary.text,
            rules = dictionaryRules,
            accentProfile = accentProfile,
            spans = afterGlossary.spans,
        )

        return CorrectionResult(
            rawText = text,
            correctedText = afterDictionary.text,
            adjustedUncertainSpans = afterDictionary.spans,
            appliedCorrections = afterGlossary.corrections + afterDictionary.corrections,
        )
    }

    private fun buildGlossaryRules(entries: List<GlossaryEntry>): List<ReplacementRule> {
        val rulesByLowerTrigger = LinkedHashMap<String, ReplacementRule>()
        val candidates = mutableListOf<ReplacementRule>()

        entries.filter { it.enabled && it.term.isNotBlank() }.forEach { entry ->
            val target = entry.term.trim()
            val triggers = buildList {
                add(target)
                addAll(entry.variants)
                entry.soundsLike
                    ?.split(',', ';')
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.let(::addAll)
            }

            triggers.forEach { trigger ->
                val cleanTrigger = trigger.trim()
                if (cleanTrigger.isNotEmpty()) {
                    candidates.add(
                        ReplacementRule(
                            trigger = cleanTrigger,
                            replacement = target,
                            source = CorrectionSource.GLOSSARY,
                        )
                    )
                }
            }
        }

        candidates.sortedByDescending { it.trigger.length }.forEach { rule ->
            val key = rule.trigger.lowercase(NZ_LOCALE)
            rulesByLowerTrigger.putIfAbsent(key, rule)
        }
        return rulesByLowerTrigger.values.toList()
    }

    private fun buildDictionaryRules(entries: List<PersonalDictionaryEntry>): List<ReplacementRule> {
        val rulesByLowerTrigger = LinkedHashMap<String, ReplacementRule>()
        val candidates = mutableListOf<ReplacementRule>()

        entries.filter { it.enabled && it.replacement.isNotBlank() }.forEach { entry ->
            val target = entry.replacement.trim()
            val triggers = buildList {
                val exact = entry.misheard.trim()
                if (exact.isNotEmpty()) add(exact)
                entry.soundsLike
                    ?.split(',', ';')
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.let(::addAll)
            }

            triggers.forEach { trigger ->
                candidates.add(
                    ReplacementRule(
                        trigger = trigger,
                        replacement = target,
                        source = CorrectionSource.PERSONAL_DICTIONARY,
                    )
                )
            }
        }

        candidates.sortedByDescending { it.trigger.length }.forEach { rule ->
            val key = rule.trigger.lowercase(NZ_LOCALE)
            rulesByLowerTrigger.putIfAbsent(key, rule)
        }
        return rulesByLowerTrigger.values.toList()
    }

    private data class StageOutput(
        val text: String,
        val spans: List<UncertainSpan>,
        val corrections: List<AppliedCorrection>,
    )

    private fun applyRuleStage(
        input: String,
        rules: List<ReplacementRule>,
        accentProfile: AccentProfile,
        spans: List<UncertainSpan>,
    ): StageOutput {
        if (rules.isEmpty() || input.isBlank()) {
            return StageOutput(input, spans, emptyList())
        }

        val ruleLookup = rules.associateBy { it.trigger.lowercase(NZ_LOCALE) }
        val pattern = rules.joinToString(separator = "|") { Regex.escape(it.trigger) }
        val regex = Regex(
            pattern = "(?<![\\p{L}\\p{N}_])(?:$pattern)(?![\\p{L}\\p{N}_])",
            option = RegexOption.IGNORE_CASE,
        )

        val builder = StringBuilder(input.length + 16)
        val corrections = mutableListOf<AppliedCorrection>()
        val workingSpans = spans.map { it.start to it.endExclusive }.toMutableList()
        var lastIndex = 0
        var cumulativeDelta = 0

        for (match in regex.findAll(input)) {
            val matchedText = match.value
            val rule = ruleLookup[matchedText.lowercase(NZ_LOCALE)] ?: continue
            val candidateReplacement = resolveReplacementCase(
                matched = matchedText,
                canonicalReplacement = rule.replacement,
            )

            if (
                matchedText == candidateReplacement ||
                !isSafeReplacement(
                    fullText = input,
                    matchRange = match.range,
                    matched = matchedText,
                    replacement = candidateReplacement,
                    accentProfile = accentProfile,
                )
            ) {
                continue
            }

            val originalStart = match.range.first
            val originalEndExclusive = match.range.last + 1

            builder.append(input, lastIndex, originalStart)
            builder.append(candidateReplacement)

            val delta = candidateReplacement.length - matchedText.length
            if (delta != 0) {
                val shiftedStart = originalStart + cumulativeDelta
                val shiftedEnd = originalEndExclusive + cumulativeDelta
                for (idx in workingSpans.indices) {
                    val (sStart, sEnd) = workingSpans[idx]
                    val newStart = when {
                        sStart >= shiftedEnd -> sStart + delta
                        else -> sStart
                    }
                    val newEnd = when {
                        sEnd >= shiftedEnd -> sEnd + delta
                        sEnd > shiftedStart -> shiftedStart + candidateReplacement.length
                        else -> sEnd
                    }
                    workingSpans[idx] = newStart.coerceAtLeast(0) to newEnd.coerceAtLeast(newStart)
                }
                cumulativeDelta += delta
            }

            lastIndex = originalEndExclusive
            corrections.add(
                AppliedCorrection(
                    originalText = matchedText,
                    replacementText = candidateReplacement,
                    source = rule.source,
                    matchedTrigger = rule.trigger,
                )
            )
        }

        if (corrections.isEmpty()) {
            return StageOutput(input, spans, emptyList())
        }

        builder.append(input, lastIndex, input.length)
        val finalText = builder.toString()
        val clampedSpans = workingSpans.mapNotNull { (start, end) ->
            val safeStart = start.coerceIn(0, finalText.length)
            val safeEnd = end.coerceIn(safeStart, finalText.length)
            if (safeStart < safeEnd) UncertainSpan(safeStart, safeEnd) else null
        }

        return StageOutput(
            text = finalText,
            spans = clampedSpans,
            corrections = corrections,
        )
    }

    private fun resolveReplacementCase(
        matched: String,
        canonicalReplacement: String,
    ): String {
        val lettersInMatched = matched.filter { it.isLetter() }
        val isAllCapsMatch = lettersInMatched.length > 1 &&
            lettersInMatched == lettersInMatched.uppercase(NZ_LOCALE)

        val hasCanonicalUppercase = canonicalReplacement.any { it.isUpperCase() }
        if (hasCanonicalUppercase) {
            // Preserve mixed-case brands like PAK'nSAVE, KiwiSaver, 2degrees
            val hasMixedInternalCase = canonicalReplacement.drop(1).any { it.isUpperCase() } &&
                canonicalReplacement.any { it.isLowerCase() }
            if (isAllCapsMatch && !hasMixedInternalCase) {
                return canonicalReplacement.uppercase(NZ_LOCALE)
            }
            return canonicalReplacement
        }

        if (isAllCapsMatch) {
            return canonicalReplacement.uppercase(NZ_LOCALE)
        }

        val firstLetterMatched = matched.firstOrNull { it.isLetter() }
        if (firstLetterMatched != null && firstLetterMatched.isUpperCase()) {
            return canonicalReplacement.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(NZ_LOCALE) else ch.toString()
            }
        }

        return canonicalReplacement
    }

    private fun isSafeReplacement(
        fullText: String,
        matchRange: IntRange,
        matched: String,
        replacement: String,
        accentProfile: AccentProfile,
    ): Boolean {
        if (replacement.isBlank()) return false
        if (replacement != replacement.trim()) return false
        if (DOUBLE_PUNCTUATION_REGEX.containsMatchIn(replacement)) return false
        if (DOUBLE_SPACE_REGEX.containsMatchIn(replacement)) return false

        // Reject unbalanced parentheses or quotes introduced by replacement
        if (replacement.count { it == '(' } != replacement.count { it == ')' }) return false
        if (replacement.count { it == '"' } % 2 != 0) return false

        // Prevent duplicate punctuation at boundaries (e.g., replacement ending with '.' before '.')
        val nextChar = fullText.getOrNull(matchRange.last + 1)
        val prevChar = fullText.getOrNull(matchRange.first - 1)
        if (nextChar != null && nextChar in SENTENCE_PUNCTUATION && replacement.last() in SENTENCE_PUNCTUATION) {
            return false
        }
        if (prevChar != null && prevChar in SENTENCE_PUNCTUATION && replacement.first() in SENTENCE_PUNCTUATION) {
            return false
        }

        // Prevent adjacent duplicate words (e.g., "Te Te Whanganui-a-Tara")
        val replacementWords = replacement.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (replacementWords.isEmpty()) return false

        val beforeWord = extractAdjacentWordBefore(fullText, matchRange.first)
        if (beforeWord != null && beforeWord.equals(replacementWords.first(), ignoreCase = true)) {
            return false
        }

        val afterWord = extractAdjacentWordAfter(fullText, matchRange.last + 1)
        if (afterWord != null && afterWord.equals(replacementWords.last(), ignoreCase = true)) {
            return false
        }

        // Preserve Southland/Otago postvocalic /r/ in NURSE words
        if (accentProfile == AccentProfile.SOUTHLAND_OTAGO) {
            val lowerMatched = matched.lowercase(NZ_LOCALE)
            val lowerReplacement = replacement.lowercase(NZ_LOCALE)
            if (lowerMatched in SOUTHLAND_NURSE_WORDS && !lowerReplacement.contains('r')) {
                return false
            }
        }

        return true
    }

    private fun extractAdjacentWordBefore(text: String, matchStart: Int): String? {
        var i = matchStart - 1
        while (i >= 0 && text[i].isWhitespace()) {
            i--
        }
        if (i < 0 || !isWordChar(text[i])) return null
        val end = i + 1
        while (i >= 0 && isWordChar(text[i])) {
            i--
        }
        return text.substring(i + 1, end)
    }

    private fun extractAdjacentWordAfter(text: String, matchEndExclusive: Int): String? {
        var i = matchEndExclusive
        while (i < text.length && text[i].isWhitespace()) {
            i++
        }
        if (i >= text.length || !isWordChar(text[i])) return null
        val start = i
        while (i < text.length && isWordChar(text[i])) {
            i++
        }
        return text.substring(start, i)
    }

    private fun isWordChar(ch: Char): Boolean {
        return ch.isLetterOrDigit() || ch == '-' || ch == '\''
    }

    private companion object {
        val NZ_LOCALE: Locale = Locale("en", "NZ")
        val WHITESPACE_REGEX = Regex("\\s+")
        val DOUBLE_SPACE_REGEX = Regex("\\s{2,}")
        val DOUBLE_PUNCTUATION_REGEX = Regex("[.,!?;:]{2,}")
        val SENTENCE_PUNCTUATION = setOf('.', ',', '!', '?', ';', ':')
        val SOUTHLAND_NURSE_WORDS = setOf(
            "nurse", "work", "third", "bird", "first", "word", "world",
            "church", "turn", "girl", "shirt", "surf", "burn", "fern",
            "heard", "learn", "her", "hurt", "purple", "curtain",
        )
    }
}
