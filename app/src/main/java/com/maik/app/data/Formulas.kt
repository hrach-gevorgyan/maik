package com.maik.app.data

/**
 * Formulas, which models write as LaTeX, turned into ordinary characters:
 * `$\text{N}_2$` becomes N₂ and `$1/\lambda^4$` becomes 1/λ⁴.
 *
 * Not a typesetter. What has no plain-text form is written the way it would be typed,
 * so a fraction becomes a/b, and an unknown command is left as its name.
 */
fun readableFormulas(source: String): String {
    if ('$' !in source && "\\(" !in source && "\\[" !in source) return source
    val out = StringBuilder()
    var i = 0
    while (i < source.length) {
        // A dollar sign inside code is code.
        if (source[i] == '`') {
            val close = source.indexOf('`', i + 1)
            if (close > 0) {
                out.append(source, i, close + 1)
                i = close + 1
                continue
            }
        }
        val formula = formulaAt(source, i)
        if (formula == null) {
            out.append(source[i++])
        } else {
            out.append(formula.text)
            i = formula.end
        }
    }
    return out.toString()
}

/** A formula's readable [text], and where in the source it [end]s. */
class Formula(val text: String, val end: Int)

/** The formula starting exactly at [start], or null if there isn't one. */
fun formulaAt(source: String, start: Int): Formula? {
    val (open, close) = DELIMITERS.firstOrNull { source.startsWith(it.first, start) } ?: return null
    val from = start + open.length
    val to = source.indexOf(close, from)
    if (to <= from) return null
    val inner = source.substring(from, to)
    val end = to + close.length
    if (open == "$") {
        // "$5 and $10" is money. A formula hugs its dollar signs and looks like one.
        if (inner.first().isWhitespace() || inner.last().isWhitespace() || '\n' in inner) return null
        if (source.getOrNull(end)?.isDigit() == true) return null
        if (!LOOKS_LIKE_MATH.containsMatchIn(inner)) return null
    }
    return Formula(LatexReader(inner).read().trim(), end)
}

private val DELIMITERS = listOf("$$" to "$$", "$" to "$", "\\(" to "\\)", "\\[" to "\\]")

private val LOOKS_LIKE_MATH = Regex("""[\\^_={}<>+]|^[A-Za-z]{1,3}$|^[A-Za-z]\(.*\)$|^[\d.,]+$""")

private class LatexReader(private val src: String) {
    private var i = 0

    fun read(): String {
        val out = StringBuilder()
        while (i < src.length) out.append(next())
        return out.toString().replace(Regex("[ \\t]{2,}"), " ")
    }

    /** One item: a group, a command, a raised or lowered part, or a single character. */
    private fun next(): String = when (val c = src[i]) {
        '{' -> LatexReader(group()).read()
        '\\' -> command()
        '^' -> { i++; raised(argument()) }
        '_' -> { i++; script(argument(), SUBSCRIPTS, '_') }
        '&', '}' -> { i++; "" }
        '~' -> { i++; " " }
        else -> { i++; c.toString() }
    }

    /** The inside of the braces at [i]; a missing closing brace ends at the end. */
    private fun group(): String {
        val from = ++i
        var depth = 1
        while (i < src.length) {
            when (src[i]) {
                '\\' -> i++
                '{' -> depth++
                '}' -> if (--depth == 0) return src.substring(from, i++)
            }
            i++
        }
        i = src.length
        return src.substring(from.coerceAtMost(src.length))
    }

    private fun argument(): String {
        while (i < src.length && src[i] == ' ') i++
        return if (i < src.length) next() else ""
    }

    private fun command(): String {
        i++
        if (i >= src.length) return "\\"
        if (!src[i].isAsciiLetter()) {
            return when (val c = src[i++]) {
                '\\' -> "\n"
                ',', ';', ':', ' ' -> " "
                '!' -> ""
                else -> c.toString()
            }
        }
        val from = i
        while (i < src.length && src[i].isAsciiLetter()) i++
        return when (val name = src.substring(from, i)) {
            "frac", "dfrac", "tfrac" -> {
                val top = argument()
                bracketed(top) + "/" + bracketed(argument())
            }
            "sqrt" -> {
                var degree = ""
                if (src.getOrNull(i) == '[') {
                    val close = src.indexOf(']', i)
                    if (close > 0) {
                        degree = script(src.substring(i + 1, close), SUPERSCRIPTS, '^')
                        i = close + 1
                    }
                }
                degree + "√" + bracketed(argument())
            }
            "left", "right" -> {
                // "\left." is an invisible bracket.
                if (src.getOrNull(i) == '.') i++
                ""
            }
            "begin", "end" -> { argument(); "" }
            in WRAPPERS -> argument()
            else -> SYMBOLS[name] ?: name
        }
    }

    private fun raised(text: String) =
        if (text == "°" || text == "∘") "°" else script(text, SUPERSCRIPTS, '^')

    /** [text] in small characters if every one of them exists, or typed out if not. */
    private fun script(text: String, small: Map<Char, Char>, mark: Char): String {
        val tight = text.filterNot { it == ' ' }
        return when {
            tight.all { it in small } -> tight.map { small.getValue(it) }.joinToString("")
            tight.length == 1 -> "$mark$tight"
            else -> "$mark(${text.trim()})"
        }
    }

    private fun bracketed(text: String): String =
        if (text.trim().all { it.isLetterOrDigit() || it == '.' }) text.trim() else "(${text.trim()})"

    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'
}

private val SUPERSCRIPTS: Map<Char, Char> =
    "0123456789+-−=()abcdefghijklmnoprstuvwxyz".zip("⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁻⁼⁽⁾ᵃᵇᶜᵈᵉᶠᵍʰⁱʲᵏˡᵐⁿᵒᵖʳˢᵗᵘᵛʷˣʸᶻ").toMap() + ('′' to '′')

private val SUBSCRIPTS: Map<Char, Char> =
    "0123456789+-−=()aehijklmnoprstuvx".zip("₀₁₂₃₄₅₆₇₈₉₊₋₋₌₍₎ₐₑₕᵢⱼₖₗₘₙₒₚᵣₛₜᵤᵥₓ").toMap()

/** Commands that only change how their contents look. */
private val WRAPPERS = setOf(
    "text", "textbf", "textit", "textrm", "mathrm", "mathbf", "mathit", "mathsf", "mathbb",
    "mathcal", "boldsymbol", "operatorname", "boxed", "ce", "vec", "hat", "bar", "overline"
)

private val SYMBOLS = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
    "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "iota" to "ι",
    "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ", "pi" to "π",
    "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "phi" to "φ", "varphi" to "φ", "chi" to "χ",
    "psi" to "ψ", "omega" to "ω", "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ",
    "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ",
    "Omega" to "Ω", "hbar" to "ħ", "ell" to "ℓ",
    "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓", "ast" to "∗",
    "circ" to "∘", "degree" to "°", "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥",
    "neq" to "≠", "ne" to "≠", "approx" to "≈", "sim" to "∼", "equiv" to "≡", "propto" to "∝",
    "ll" to "≪", "gg" to "≫", "lt" to "<", "gt" to ">",
    "to" to "→", "rightarrow" to "→", "longrightarrow" to "→", "leftarrow" to "←",
    "leftrightarrow" to "↔", "rightleftharpoons" to "⇌", "Rightarrow" to "⇒",
    "implies" to "⇒", "Leftrightarrow" to "⇔", "iff" to "⇔", "uparrow" to "↑", "downarrow" to "↓",
    "sum" to "∑", "prod" to "∏", "int" to "∫", "oint" to "∮", "partial" to "∂", "nabla" to "∇",
    "infty" to "∞", "in" to "∈", "notin" to "∉", "subset" to "⊂", "subseteq" to "⊆",
    "cup" to "∪", "cap" to "∩", "emptyset" to "∅", "forall" to "∀", "exists" to "∃",
    "neg" to "¬", "land" to "∧", "wedge" to "∧", "lor" to "∨", "vee" to "∨",
    "therefore" to "∴", "because" to "∵", "angle" to "∠", "perp" to "⊥", "parallel" to "∥",
    "triangle" to "△", "prime" to "′", "ldots" to "…", "dots" to "…", "cdots" to "⋯",
    "langle" to "⟨", "rangle" to "⟩", "mid" to "|", "vert" to "|", "lvert" to "|", "rvert" to "|",
    "quad" to " ", "qquad" to " ", "displaystyle" to "", "textstyle" to "", "limits" to "",
    "big" to "", "Big" to "", "bigl" to "", "bigr" to "", "Bigl" to "", "Bigr" to ""
)
