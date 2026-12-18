package app.goodboy13.bignotes.core.math.normalizer

import java.util.Locale

/**
 * Normalizes raw handwritten OCR text into a clean mathematical expression string
 * ready for the parser/evaluator.
 */
object MathNormalizer {

    /**
     * Normalizes recognized handwritten text.
     * Handles common OCR substitutions, operators, implicit multiplication, and trailing '='.
     */
    fun normalize(rawText: String): String {
        if (rawText.isBlank()) return ""

        var text = rawText.trim()

        // 1. Remove trailing '=' or question mark if present (even if multiple or separated by spaces)
        text = text.replace(Regex("[\\s=\\?]+$"), "").trim()

        // 2. Normalize unicode operator symbols
        text = text
            .replace('×', '*')
            .replace('✕', '*')
            .replace('✖', '*')
            .replace('·', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace('–', '-')
            .replace('—', '-')
            .replace('＋', '+')
            .replace('﹢', '+')
            .replace('➕', '+')
            .replace('†', '+')
            .replace('‡', '+')
            .replace('十', '+')
            .replace("π", "pi")

        // Normalize verbal math operators
        text = text.replace(Regex("(?<=[0-9\\)])\\s*plus\\s*(?=[0-9\\(])", RegexOption.IGNORE_CASE), " + ")
        text = text.replace(Regex("(?<=[0-9\\)])\\s*minus\\s*(?=[0-9\\(])", RegexOption.IGNORE_CASE), " - ")
        text = text.replace(Regex("(?<=[0-9\\)])\\s*times\\s*(?=[0-9\\(])", RegexOption.IGNORE_CASE), " * ")

        // 3. Normalize commas BEFORE %, sqrt, and implicit multiplication so "√1,000", "√3,5", "1,000%", "3,5%" parse cleanly.
        // Policy: US thousands grouping (1,000 / 1,000,000 / 1,234.56) is stripped; remaining digit-flanked commas (3,5 / 3,14) become decimal points.
        var prev: String
        do {
            prev = text
            text = text.replace(Regex("(?<=[0-9]),(?=[0-9]{3}(?:[,.]|[^0-9]|$))"), "")
        } while (text != prev)
        text = text.replace(Regex("(?<=[0-9]),(?=[0-9])"), ".")

        // 4. Expand percentage BEFORE sqrt wrapping and implicit multiplication (e.g. "√50%" -> "√(50/100)", "50%2" -> "(50/100)*2")
        text = text.replace(Regex("([0-9]+(?:\\.[0-9]+)?)\\s*%")) { match ->
            "(${match.groupValues[1]}/100)"
        }

        // 5. Resolve 'x' or 'X' as multiplication operator when surrounded by digits/spaces
        text = text.replace(Regex("(?<=[0-9\\)])\\s+[xX]\\s+(?=[0-9\\(]|pi|e|sqrt|√)"), " * ")
        text = text.replace(Regex("(?<=[0-9\\)])\\s*[xX]\\s*(?=[0-9\\(]|pi|e|sqrt|√)"), "*")

        // 5b. Resolve 't' or 'T' misrecognized as '+' when flanked by digits/spaces (e.g. "12 t 4" -> "12 + 4")
        text = text.replace(Regex("(?<=[0-9\\)])\\s*[tT]\\s*(?=[0-9\\(]|pi|e|sqrt|√)"), " + ")
        text = text.replace(Regex("^[tT]\\s*(?=[0-9\\(])"), "+ ")

        // 6. Normalize square root: √16, √3.5, √(50/100) -> sqrt(16), sqrt(3.5), sqrt(50/100)
        text = text.replace("√", "sqrt")
        text = text.replace(Regex("sqrt\\s*([0-9]+(?:\\.[0-9]+)?)")) { match ->
            "sqrt(${match.groupValues[1]})"
        }

        // 7. Implicit multiplication LAST (excludes scientific notation like 1e+5, 1.5e-3, 1E5, and function name log10(...))
        text = text.replace(
            Regex("(?<=[0-9\\)])\\s*(?=(?:pi|e(?![+-]?[0-9])|sqrt|cbrt|sin|cos|tan|asin|acos|atan|ln|log10|log|abs|exp|floor|ceil|round)\\b)"),
            "*"
        )
        text = text.replace(Regex("(?<=[0-9])(?<!log10)\\s*\\("), "*(")
        text = text.replace(Regex("\\)\\s*\\("), ")*(")
        text = text.replace(Regex("\\)\\s*(?=[0-9])"), ")*")

        // 8. Clean up redundant whitespace
        text = text.replace(Regex("\\s+"), " ").trim()

        return text
    }

    /**
     * Checks if the text looks like an evaluatable mathematical expression.
     */
    fun isPotentialMath(rawText: String): Boolean {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return false

        // Check for presence of numbers and common math operators
        val hasDigits = trimmed.any { it.isDigit() }
        val hasOperators = trimmed.any { it in "+-*/^%=÷×" } ||
                trimmed.contains("sqrt", ignoreCase = true) ||
                trimmed.contains("sin", ignoreCase = true) ||
                trimmed.contains("cos", ignoreCase = true) ||
                trimmed.contains("tan", ignoreCase = true) ||
                trimmed.contains("log", ignoreCase = true) ||
                trimmed.contains("ln", ignoreCase = true)

        return hasDigits && (hasOperators || trimmed.endsWith("="))
    }
}
