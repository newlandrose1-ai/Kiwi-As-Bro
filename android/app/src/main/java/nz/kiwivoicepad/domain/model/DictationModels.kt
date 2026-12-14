package nz.kiwivoicepad.domain.model

enum class AccentProfile {
    GENERAL_NZ,
    SOUTHLAND_OTAGO,
}

enum class DictationMicState {
    IDLE,
    LISTENING,
    PROCESSING,
}

data class UncertainSpan(
    val start: Int,
    val endExclusive: Int,
)
