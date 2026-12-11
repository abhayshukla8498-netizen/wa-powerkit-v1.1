package com.example.tools

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

enum class ShayariCategory(val label: String) {
    ALL("All"),
    MORNING("Good Morning"),
    FESTIVAL("Festival"),
    ATTITUDE("Attitude"),
    LOVE("Love"),
    SAD("Sad & Life"),
    MOTIVATION("Motivation")
}

data class ShayariItem(
    val id: String,
    val category: ShayariCategory,
    val text: String
)

object ShayariCatalog {

    private const val ASSET_FILE = "shayari_pack.txt"

    @Volatile
    private var cachedItems: List<ShayariItem>? = null

    fun getAll(context: Context): List<ShayariItem> {
        cachedItems?.let { return it }
        synchronized(this) {
            cachedItems?.let { return it }
            val loaded = loadFromAsset(context.applicationContext)
            val result = if (loaded.isNotEmpty()) loaded else fallbackItems
            cachedItems = result
            return result
        }
    }

    fun filter(context: Context, category: ShayariCategory, query: String): List<ShayariItem> {
        val all = getAll(context)
        val trimmed = query.trim().lowercase()
        return all.filter { item ->
            val matchesCat = category == ShayariCategory.ALL || item.category == category
            val matchesQuery = trimmed.isEmpty() ||
                item.text.lowercase().contains(trimmed) ||
                item.category.label.lowercase().contains(trimmed)
            matchesCat && matchesQuery
        }
    }

    private fun loadFromAsset(context: Context): List<ShayariItem> {
        return try {
            val items = ArrayList<ShayariItem>(550)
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
                        val category = ShayariCategory.entries.firstOrNull {
                            it != ShayariCategory.ALL && it.name.equals(catKey, ignoreCase = true)
                        } ?: continue
                        items.add(
                            ShayariItem(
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

    private val fallbackItems: List<ShayariItem> = listOf(
        ShayariItem("fb_1", ShayariCategory.MORNING, "नई सुबह, नई उम्मीद और नया जोश — आपका दिन मंगलमय हो! ☀️✨ Good Morning"),
        ShayariItem("fb_2", ShayariCategory.FESTIVAL, "दीपक की रोशनी से हर अँधेरा दूर हो, आपके जीवन में सुख-समृद्धि भरपूर हो! 🪔✨ शुभ दीपावली!"),
        ShayariItem("fb_3", ShayariCategory.ATTITUDE, "हमारी खामोशी को हमारी कमज़ोरी मत समझना, तूफ़ान आने से पहले अक्सर सन्नाटा होता है। ⚡🦁"),
        ShayariItem("fb_4", ShayariCategory.LOVE, "तुम्हारी मुस्कान ही मेरी सबसे बड़ी ख़ुशी है, बस यूँ ही हर दिन मुस्कुराते रहना। ❤️✨"),
        ShayariItem("fb_5", ShayariCategory.SAD, "ज़िंदगी ने एक बात सिखा दी — हर मुस्कुराता चेहरा अंदर से खुश नहीं होता। 🥀🌙"),
        ShayariItem("fb_6", ShayariCategory.MOTIVATION, "मेहनत इतनी खामोशी से करो कि कामयाबी शोर मचा दे! 🔥🏆")
    )
}
