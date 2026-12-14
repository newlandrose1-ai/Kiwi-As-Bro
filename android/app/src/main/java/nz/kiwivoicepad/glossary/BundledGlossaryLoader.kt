package nz.kiwivoicepad.glossary

import android.content.Context
import org.json.JSONArray

object BundledGlossaryLoader {
    private const val ASSET_FILE_NAME = "nz_glossary.json"

    fun load(context: Context): List<GlossaryEntry> {
        val rawJson = context.assets.open(ASSET_FILE_NAME)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return parseJson(rawJson)
    }

    fun parseJson(rawJson: String): List<GlossaryEntry> {
        val array = JSONArray(rawJson)
        val entries = ArrayList<GlossaryEntry>(array.length())

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val term = obj.optString("term").trim()
            val categoryName = obj.optString("category").trim()
            if (id.isEmpty() || term.isEmpty()) continue

            val category = runCatching { GlossaryCategory.valueOf(categoryName) }
                .getOrElse { GlossaryCategory.MAORI_LOANWORDS }

            val variantsArray = obj.optJSONArray("variants")
            val variants = buildList {
                if (variantsArray != null) {
                    for (j in 0 until variantsArray.length()) {
                        val variant = variantsArray.optString(j).trim()
                        if (variant.isNotEmpty()) add(variant)
                    }
                }
            }

            entries.add(
                GlossaryEntry(
                    id = id,
                    term = term,
                    category = category,
                    variants = variants,
                    soundsLike = obj.optString("soundsLike").trim().takeIf { it.isNotEmpty() },
                    enabled = true,
                    isBuiltIn = true,
                )
            )
        }

        return entries
    }
}
