package com.example

import com.example.util.CodeHighlighter
import com.example.util.CodeTokenSpan
import com.example.util.CodeTokenType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeHighlighterTest {

    private fun assertValidSpans(code: String, spans: List<CodeTokenSpan>) {
        var prevEnd = 0
        for (span in spans) {
            assertTrue("Span start must be >= prevEnd ($prevEnd), got ${span.start}", span.start >= prevEnd)
            assertTrue("Span end (${span.endExclusive}) must be > start (${span.start})", span.endExclusive > span.start)
            assertTrue("Span end (${span.endExclusive}) must be <= code.length (${code.length})", span.endExclusive <= code.length)
            prevEnd = span.endExclusive
        }
        val highlighted = CodeHighlighter.highlight(code)
        assertEquals(code.length, highlighted.text.length)
    }

    private fun tokenAt(code: String, spans: List<CodeTokenSpan>, tokenText: String): CodeTokenType? {
        val idx = code.indexOf(tokenText)
        assertTrue("Token '$tokenText' not found in code", idx >= 0)
        return spans.firstOrNull { it.start <= idx && it.endExclusive >= idx + tokenText.length }?.type
    }

    @Test
    fun kotlinDistinguishesKeywordsControlFlowTypesFunctionsInterpolationAndAnnotations() {
        val code = """
            /** Doc comment */
            @Composable
            fun greet(name: String): Int {
                if (name.isEmpty()) return 0
                println("Hello ${'$'}name\n")
                return 42
            }
        """.trimIndent()

        val spans = CodeHighlighter.tokenize(code, "kotlin")
        assertValidSpans(code, spans)

        assertEquals(CodeTokenType.DOC_COMMENT, tokenAt(code, spans, "/** Doc comment */"))
        assertEquals(CodeTokenType.ANNOTATION, tokenAt(code, spans, "@Composable"))
        assertEquals(CodeTokenType.KEYWORD, tokenAt(code, spans, "fun"))
        assertEquals(CodeTokenType.TYPE, tokenAt(code, spans, "String"))
        assertEquals(CodeTokenType.CONTROL_FLOW, tokenAt(code, spans, "if"))
        assertEquals(CodeTokenType.CONTROL_FLOW, tokenAt(code, spans, "return"))
        assertEquals(CodeTokenType.FUNCTION, tokenAt(code, spans, "println"))
        assertEquals(CodeTokenType.STRING_ESCAPE, tokenAt(code, spans, "\$name"))
        assertEquals(CodeTokenType.STRING_ESCAPE, tokenAt(code, spans, "\\n"))
        assertEquals(CodeTokenType.NUMBER, tokenAt(code, spans, "42"))
    }

    @Test
    fun pythonUsesHashCommentsBooleansSelfAndFStrings() {
        val code = """
            # Python comment
            class User:
                def check(self, active: bool) -> None:
                    if active is True:
                        return f"User: {self}"
        """.trimIndent()

        val spans = CodeHighlighter.tokenize(code, "python")
        assertValidSpans(code, spans)

        assertEquals(CodeTokenType.COMMENT, tokenAt(code, spans, "# Python comment"))
        assertEquals(CodeTokenType.KEYWORD, tokenAt(code, spans, "class"))
        assertEquals(CodeTokenType.KEYWORD, tokenAt(code, spans, "def"))
        assertEquals(CodeTokenType.SELF_VAR, tokenAt(code, spans, "self"))
        assertEquals(CodeTokenType.BOOLEAN, tokenAt(code, spans, "None"))
        assertEquals(CodeTokenType.BOOLEAN, tokenAt(code, spans, "True"))
        assertEquals(CodeTokenType.CONTROL_FLOW, tokenAt(code, spans, "if"))
        assertEquals(CodeTokenType.STRING_ESCAPE, tokenAt(code, spans, "{self}"))
    }

    @Test
    fun cppTreatsHashAsPreprocessorNotComment() {
        val code = """
            #include <vector>
            // C++ comment
            int main() {
                std::vector<int> nums = {1, 2};
                return 0;
            }
        """.trimIndent()

        val spans = CodeHighlighter.tokenize(code, "c++")
        assertValidSpans(code, spans)

        assertEquals(CodeTokenType.ANNOTATION, tokenAt(code, spans, "#include"))
        assertEquals(CodeTokenType.STRING, tokenAt(code, spans, "<vector>"))
        assertEquals(CodeTokenType.COMMENT, tokenAt(code, spans, "// C++ comment"))
        assertEquals(CodeTokenType.TYPE, tokenAt(code, spans, "int"))
        assertEquals(CodeTokenType.CONTROL_FLOW, tokenAt(code, spans, "return"))
    }

    @Test
    fun htmlCssSqlJsonAndRustHaveDistinctLanguageRules() {
        val html = "<!-- tip --><div class=\"card\" data-id=\"1\">Hi</div>"
        val htmlSpans = CodeHighlighter.tokenize(html, "html")
        assertValidSpans(html, htmlSpans)
        assertEquals(CodeTokenType.COMMENT, tokenAt(html, htmlSpans, "<!-- tip -->"))
        assertEquals(CodeTokenType.TYPE, tokenAt(html, htmlSpans, "div"))
        assertEquals(CodeTokenType.ATTRIBUTE, tokenAt(html, htmlSpans, "class"))
        assertEquals(CodeTokenType.STRING, tokenAt(html, htmlSpans, "\"card\""))

        val css = ".btn:hover { background-color: #FF5500; padding: 12px !important; }"
        val cssSpans = CodeHighlighter.tokenize(css, "css")
        assertValidSpans(css, cssSpans)
        assertEquals(CodeTokenType.TYPE, tokenAt(css, cssSpans, ".btn"))
        assertEquals(CodeTokenType.CONTROL_FLOW, tokenAt(css, cssSpans, ":hover"))
        assertEquals(CodeTokenType.ATTRIBUTE, tokenAt(css, cssSpans, "background-color"))
        assertEquals(CodeTokenType.NUMBER, tokenAt(css, cssSpans, "#FF5500"))
        assertEquals(CodeTokenType.NUMBER, tokenAt(css, cssSpans, "12px"))
        assertEquals(CodeTokenType.BOOLEAN, tokenAt(css, cssSpans, "!important"))

        val sql = "-- query\nSELECT COUNT(id) FROM users WHERE active = TRUE;"
        val sqlSpans = CodeHighlighter.tokenize(sql, "sql")
        assertValidSpans(sql, sqlSpans)
        assertEquals(CodeTokenType.COMMENT, tokenAt(sql, sqlSpans, "-- query"))
        assertEquals(CodeTokenType.KEYWORD, tokenAt(sql, sqlSpans, "SELECT"))
        assertEquals(CodeTokenType.FUNCTION, tokenAt(sql, sqlSpans, "COUNT"))
        assertEquals(CodeTokenType.CONTROL_FLOW, tokenAt(sql, sqlSpans, "WHERE"))
        assertEquals(CodeTokenType.BOOLEAN, tokenAt(sql, sqlSpans, "TRUE"))

        val json = """{"name": "Citra", "count": 3, "ok": true}"""
        val jsonSpans = CodeHighlighter.tokenize(json, "json")
        assertValidSpans(json, jsonSpans)
        assertEquals(CodeTokenType.ATTRIBUTE, tokenAt(json, jsonSpans, "\"name\""))
        assertEquals(CodeTokenType.STRING, tokenAt(json, jsonSpans, "\"Citra\""))
        assertEquals(CodeTokenType.NUMBER, tokenAt(json, jsonSpans, "3"))
        assertEquals(CodeTokenType.BOOLEAN, tokenAt(json, jsonSpans, "true"))

        val rust = "#[derive(Debug)]\nfn run<'a>(x: &'a str) { println!(\"{}\", x); }"
        val rustSpans = CodeHighlighter.tokenize(rust, "rust")
        assertValidSpans(rust, rustSpans)
        assertEquals(CodeTokenType.ANNOTATION, tokenAt(rust, rustSpans, "#[derive(Debug)]"))
        assertEquals(CodeTokenType.KEYWORD, tokenAt(rust, rustSpans, "fn"))
        assertEquals(CodeTokenType.ANNOTATION, tokenAt(rust, rustSpans, "'a"))
        assertEquals(CodeTokenType.FUNCTION, tokenAt(rust, rustSpans, "println!"))
    }
}
