package nz.kiwivoicepad.glossary

enum class GlossaryCategory {
    PLACES_AND_REGIONS,
    IWI_AND_HAPU,
    MAORI_LOANWORDS,
    GOVERNMENT_AND_LOCAL,
    BRANDS_AND_ABBREVIATIONS,
}

data class GlossaryEntry(
    val id: String,
    val term: String,
    val category: GlossaryCategory,
    val variants: List<String> = emptyList(),
    val soundsLike: String? = null,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = true,
)

data class PersonalDictionaryEntry(
    val id: String,
    val misheard: String,
    val replacement: String,
    val soundsLike: String? = null,
    val enabled: Boolean = true,
)
