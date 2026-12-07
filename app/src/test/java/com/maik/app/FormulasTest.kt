package com.maik.app

import androidx.compose.ui.graphics.Color
import com.maik.app.data.readableFormulas
import com.maik.app.data.speakableText
import com.maik.app.ui.chat.inlineMarkdown
import org.junit.Assert.assertEquals
import org.junit.Test

class FormulasTest {

    private fun check(expected: String, source: String) = assertEquals(expected, readableFormulas(source))

    @Test
    fun `the formulas from a real reply read as text`() {
        val shown = inlineMarkdown("nitrogen (\$\\text{N}_2\$) and oxygen (\$\\text{O}_2\$), with", Color.Red)
        assertEquals("nitrogen (N₂) and oxygen (O₂), with", shown.text)
        assertEquals(0, shown.spanStyles.size)
        check("(Intensity ∝ 1/λ⁴).", "(\$\\text{Intensity} \\propto 1/\\lambda^4\$).")
    }

    @Test
    fun `common notation`() {
        check("E = mc²", "\$E = mc^2\$")
        check("x = (-b ± √(b² - 4ac))/2a", "$\$x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}$$")
        check("aⁿ⁺¹", "\\(a^{n + 1}\\)")
        check("25°C", "\$25^\\circ\\text{C}\$")
        check("³√x", "\$\\sqrt[3]{x}\$")
        check("(a/b)", "\$\\left(\\frac{a}{b}\\right)\$")
        check("x", "\\[\nx\n\\]")
        check("50%", "\$50\\%\$")
    }

    @Test
    fun `money and code are left alone`() {
        for (text in listOf("costs \$5 and \$10", "\$5-\$10", "`\$a_b\$`", "only \$20", "\$5 (US\$)", "$$", "\$x_")) {
            check(text, text)
        }
    }

    @Test
    fun `formulas inside bold are read too`() {
        assertEquals("H₂O wins", inlineMarkdown("**\$H_2O\$** wins", Color.Red).text)
        assertEquals("a `\$x_1\$`".replace("`", ""), inlineMarkdown("a `\$x_1\$`", Color.Red).text)
    }

    @Test
    fun `broken formulas never throw`() {
        for (inner in listOf("\\", "{", "}", "^", "_", "\\frac", "\\frac{", "\\sqrt[", "{\\", "a^{b", "\\left", "\\begin{")) {
            readableFormulas("\$\$" + inner + "\$\$")
            readableFormulas("\\(" + inner + "\\)")
        }
    }

    @Test
    fun `read aloud speaks the readable form`() {
        assertEquals("E = mc²", speakableText("\$E = mc^2\$"))
    }
}
