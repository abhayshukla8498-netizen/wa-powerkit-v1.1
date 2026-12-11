package com.example.tools

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

enum class CaptionCategory(val label: String) {
    ALL("All"),
    ATTITUDE("Attitude"),
    MOTIVATIONAL("Motivation"),
    LOVE("Love"),
    FUNNY("Funny"),
    BIO("Profile Bio")
}

data class CaptionItem(
    val id: String,
    val category: CaptionCategory,
    val text: String
)

object CaptionCatalog {

    private const val ASSET_FILE = "captions_pack.txt"

    @Volatile
    private var cachedItems: List<CaptionItem>? = null

    fun getAll(context: Context): List<CaptionItem> {
        cachedItems?.let { return it }
        synchronized(this) {
            cachedItems?.let { return it }
            val loaded = loadFromAsset(context.applicationContext)
            val result = if (loaded.isNotEmpty()) loaded else fallbackItems
            cachedItems = result
            return result
        }
    }

    fun filter(context: Context, category: CaptionCategory, query: String): List<CaptionItem> {
        val all = getAll(context)
        val trimmed = query.trim().lowercase()
        return all.filter { item ->
            val matchesCat = category == CaptionCategory.ALL || item.category == category
            val matchesQuery = trimmed.isEmpty() ||
                item.text.lowercase().contains(trimmed) ||
                item.category.label.lowercase().contains(trimmed)
            matchesCat && matchesQuery
        }
    }

    private fun loadFromAsset(context: Context): List<CaptionItem> {
        return try {
            val items = ArrayList<CaptionItem>(560)
            val seenTexts = HashSet<String>(600)
            context.assets.open(ASSET_FILE).use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).useLines { lines ->
                    var index = 1
                    for (rawLine in lines) {
                        val line = rawLine.trim()
                        if (line.isEmpty()) continue
                        val sep = line.indexOf('|')
                        if (sep <= 0 || sep >= line.lastIndex) continue
                        val catKey = line.substring(0, sep).trim()
                        val text = line.substring(sep + 1).trim()
                        if (text.isEmpty() || !seenTexts.add(text)) continue
                        val category = CaptionCategory.entries.firstOrNull {
                            it != CaptionCategory.ALL && it.name.equals(catKey, ignoreCase = true)
                        } ?: continue
                        items.add(
                            CaptionItem(
                                id = "${category.name.lowercase()}_$index",
                                category = category,
                                text = text
                            )
                        )
                        index++
                    }
                }
            }
            items
        } catch (_: Exception) {
            emptyList()
        }
    }

    private val fallbackItems: List<CaptionItem> = listOf(
        CaptionItem("att_1", CaptionCategory.ATTITUDE, "Silent moves, loud results. ⚡"),
        CaptionItem("mot_1", CaptionCategory.MOTIVATIONAL, "Small daily progress adds up to massive success. 🌱"),
        CaptionItem("lov_1", CaptionCategory.LOVE, "You’re my favorite notification every single day. ❤️"),
        CaptionItem("fun_1", CaptionCategory.FUNNY, "I need a 6-month vacation, twice a year. 😂✈️"),
        CaptionItem("bio_1", CaptionCategory.BIO, "✨ Creating my own sunshine | Offline & Unstoppable ⚡")
    )
}
