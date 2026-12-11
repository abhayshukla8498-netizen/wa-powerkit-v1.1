package com.example.stylish

data class StylishFontItem(
    val id: String,
    val styleName: String,
    val styledText: String
)

object UnicodeFontEngine {

    const val BRAILLE_BLANK = "\u2800"

    fun generateBlankMessage(lines: Int): String {
        val safeLines = lines.coerceIn(1, 500)
        val sb = StringBuilder(safeLines * 2)
        for (i in 0 until safeLines) {
            if (i > 0) sb.append('\n')
            sb.append(BRAILLE_BLANK)
        }
        return sb.toString()
    }

    fun generateAllStyles(rawInput: String): List<StylishFontItem> {
        val source = rawInput.ifBlank { "WA PowerKit" }
        val boldScript = toBoldScript(source)
        val boldSans = toMathBlock(source, 0x1D5D4, 0x1D5EE, 0x1D7EC)

        return listOf(
            StylishFontItem("bold_script", "Bold Script", boldScript),
            StylishFontItem("bubble", "Bubble Circles", toBubble(source)),
            StylishFontItem("gothic", "Gothic Fraktur", toMathBlock(source, 0x1D56C, 0x1D586, null)),
            StylishFontItem("double_struck", "Double-Struck", toDoubleStruck(source)),
            StylishFontItem("bold_sans", "Bold Sans", boldSans),
            StylishFontItem("italic_sans", "Italic Sans", toMathBlock(source, 0x1D608, 0x1D622, null)),
            StylishFontItem("bold_italic", "Bold Italic", toMathBlock(source, 0x1D63C, 0x1D656, null)),
            StylishFontItem("filled_bubble", "Filled Bubble", toRegionalAlpha(source, 0x1F150)),
            StylishFontItem("squared", "Squared Box", toRegionalAlpha(source, 0x1F130)),
            StylishFontItem("monospace", "Monospace Tech", toMathBlock(source, 0x1D670, 0x1D68A, 0x1D7F6)),
            StylishFontItem("small_caps", "Small Caps", toSmallCaps(source)),
            StylishFontItem("stars", "Aesthetic Stars", "★彡 $boldScript 彡★"),
            StylishFontItem("hearts", "Hearts & Sparkles", "꧁♡ ✨ $boldSans ✨ ♡꧂"),
            StylishFontItem("vaporwave", "Vaporwave Wide", toFullWidth(source))
        )
    }

    private fun toBoldScript(input: String): String {
        return toMathBlock(input, 0x1D4D0, 0x1D4EA, null)
    }

    private fun toMathBlock(
        input: String,
        upperStart: Int,
        lowerStart: Int,
        digitStart: Int?
    ): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            when {
                ch in 'A'..'Z' -> sb.appendCodePoint(upperStart + (ch - 'A'))
                ch in 'a'..'z' -> sb.appendCodePoint(lowerStart + (ch - 'a'))
                digitStart != null && ch in '0'..'9' -> sb.appendCodePoint(digitStart + (ch - '0'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toDoubleStruck(input: String): String {
        val upperExceptions = mapOf(
            'C' to 0x2102,
            'H' to 0x210D,
            'N' to 0x2115,
            'P' to 0x2119,
            'Q' to 0x211A,
            'R' to 0x211D,
            'Z' to 0x2124
        )
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            when {
                ch in upperExceptions -> sb.appendCodePoint(upperExceptions.getValue(ch))
                ch in 'A'..'Z' -> sb.appendCodePoint(0x1D538 + (ch - 'A'))
                ch in 'a'..'z' -> sb.appendCodePoint(0x1D552 + (ch - 'a'))
                ch in '0'..'9' -> sb.appendCodePoint(0x1D7D8 + (ch - '0'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toBubble(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in 'A'..'Z' -> sb.appendCodePoint(0x24B6 + (ch - 'A'))
                in 'a'..'z' -> sb.appendCodePoint(0x24D0 + (ch - 'a'))
                '0' -> sb.appendCodePoint(0x24EA)
                in '1'..'9' -> sb.appendCodePoint(0x2460 + (ch - '1'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toRegionalAlpha(input: String, upperStart: Int): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            val upper = ch.uppercaseChar()
            if (upper in 'A'..'Z') {
                sb.appendCodePoint(upperStart + (upper - 'A'))
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun toSmallCaps(input: String): String {
        val map = mapOf(
            'a' to 'ᴀ', 'b' to 'ʙ', 'c' to 'ᴄ', 'd' to 'ᴅ', 'e' to 'ᴇ',
            'f' to 'ꜰ', 'g' to 'ɢ', 'h' to 'ʜ', 'i' to 'ɪ', 'j' to 'ᴊ',
            'k' to 'ᴋ', 'l' to 'ʟ', 'm' to 'ᴍ', 'n' to 'ɴ', 'o' to 'ᴏ',
            'p' to 'ᴘ', 'q' to 'ǫ', 'r' to 'ʀ', 's' to 'ꜱ', 't' to 'ᴛ',
            'u' to 'ᴜ', 'v' to 'ᴠ', 'w' to 'ᴡ', 'x' to 'x', 'y' to 'ʏ',
            'z' to 'ᴢ'
        )
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(map[ch.lowercaseChar()] ?: ch)
        }
        return sb.toString()
    }

    private fun toFullWidth(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch == ' ' -> sb.append('\u3000')
                ch in '!'..'~' -> sb.appendCodePoint(0xFF01 + (ch - '!'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun generateEmojiArt(rawInput: String, emoji: String): String {
        val cleaned = rawInput.uppercase().trim().ifEmpty { "HI" }.take(10)
        val result = StringBuilder()
        val spacer = "\u3000"
        var isFirstRendered = true

        for (ch in cleaned) {
            val glyph = EMOJI_GLYPHS[ch] ?: continue
            if (!isFirstRendered) result.append("\n\n")
            for (row in glyph.indices) {
                if (row == 0 && isFirstRendered) {
                    result.append(BRAILLE_BLANK)
                }
                val pattern = glyph[row]
                for (bit in pattern) {
                    result.append(if (bit == '#') emoji else spacer)
                }
                if (row < glyph.lastIndex) result.append('\n')
            }
            isFirstRendered = false
        }
        return result.toString().ifEmpty { emoji }
    }

    private val EMOJI_GLYPHS: Map<Char, List<String>> = mapOf(
        'A' to listOf("..#..", ".#.#.", "#####", "#...#", "#...#"),
        'B' to listOf("####.", "#...#", "####.", "#...#", "####."),
        'C' to listOf(".####", "#....", "#....", "#....", ".####"),
        'D' to listOf("####.", "#...#", "#...#", "#...#", "####."),
        'E' to listOf("#####", "#....", "####.", "#....", "#####"),
        'F' to listOf("#####", "#....", "####.", "#....", "#...."),
        'G' to listOf(".####", "#....", "#..##", "#...#", ".####"),
        'H' to listOf("#...#", "#...#", "#####", "#...#", "#...#"),
        'I' to listOf("#####", "..#..", "..#..", "..#..", "#####"),
        'J' to listOf("#####", "...#.", "...#.", "#..#.", ".##.."),
        'K' to listOf("#...#", "#..#.", "###..", "#..#.", "#...#"),
        'L' to listOf("#....", "#....", "#....", "#....", "#####"),
        'M' to listOf("#...#", "##.##", "#.#.#", "#...#", "#...#"),
        'N' to listOf("#...#", "##..#", "#.#.#", "#..##", "#...#"),
        'O' to listOf(".###.", "#...#", "#...#", "#...#", ".###."),
        'P' to listOf("####.", "#...#", "####.", "#....", "#...."),
        'Q' to listOf(".###.", "#...#", "#.#.#", "#..#.", ".##.#"),
        'R' to listOf("####.", "#...#", "####.", "#..#.", "#...#"),
        'S' to listOf(".####", "#....", ".###.", "....#", "####."),
        'T' to listOf("#####", "..#..", "..#..", "..#..", "..#.."),
        'U' to listOf("#...#", "#...#", "#...#", "#...#", ".###."),
        'V' to listOf("#...#", "#...#", "#...#", ".#.#.", "..#.."),
        'W' to listOf("#...#", "#...#", "#.#.#", "##.##", "#...#"),
        'X' to listOf("#...#", ".#.#.", "..#..", ".#.#.", "#...#"),
        'Y' to listOf("#...#", ".#.#.", "..#..", "..#..", "..#.."),
        'Z' to listOf("#####", "...#.", "..#..", ".#...", "#####"),
        '0' to listOf(".###.", "#..##", "#.#.#", "##..#", ".###."),
        '1' to listOf("..#..", ".##..", "..#..", "..#..", ".###."),
        '2' to listOf("####.", "....#", ".###.", "#....", "#####"),
        '3' to listOf("####.", "....#", ".###.", "....#", "####."),
        '4' to listOf("#...#", "#...#", "#####", "....#", "....#"),
        '5' to listOf("#####", "#....", "####.", "....#", "####."),
        '6' to listOf(".####", "#....", "####.", "#...#", ".###."),
        '7' to listOf("#####", "....#", "...#.", "..#..", "..#.."),
        '8' to listOf(".###.", "#...#", ".###.", "#...#", ".###."),
        '9' to listOf(".###.", "#...#", ".####", "....#", "####."),
        '!' to listOf("..#..", "..#..", "..#..", ".....", "..#.."),
        '?' to listOf(".###.", "#...#", "..##.", ".....", "..#.."),
        '.' to listOf(".....", ".....", ".....", ".....", "..#.."),
        '-' to listOf(".....", ".....", "#####", ".....", "....."),
        '+' to listOf(".....", "..#..", "#####", "..#..", "....."),
        ':' to listOf(".....", "..#..", ".....", "..#..", "....."),
        ' ' to listOf(".....", ".....", ".....", ".....", ".....")
    )
}
