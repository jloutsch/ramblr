package com.trevornk.ramblr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A focused field that hides its caret: [readText] blanks it, exactly as [resolveRealText] does. */
private class HiddenCaretDestination(
    var raw: String,
    private val ime: Boolean = true,
    private val imeLands: Boolean = true,
    private val paste: Boolean = true,
    private val caretAppears: Boolean = false,
    private val placeholder: Boolean = false,
) : TextDestination {
    val calls = mutableListOf<String>()
    private var caret = -1

    private fun insert(text: String) {
        raw = if (placeholder) text else raw + text
        if (caretAppears) caret = raw.length
    }

    override fun acceptsDirectWrite() = true
    override fun refresh() = true
    override fun readText() = if (caret < 0) "" else raw
    override fun readRawText() = raw
    override fun selectionStart() = caret
    override fun selectionEnd() = caret
    override fun prepareForWrite() {}
    override fun wholeFieldWriteIsLossy() = false
    override fun replaceAllText(text: String): Boolean { calls += "replace"; raw = text; return true }
    override fun commitViaInputConnection(text: String): Boolean {
        calls += "ime"
        if (ime && imeLands) insert(text)
        return ime
    }
    override fun pasteFromClipboard(payload: String): Boolean {
        calls += "paste"
        if (paste) insert(payload)
        return paste
    }
    override fun placeCaret(position: Int) { calls += "caret" }
}

class UnreadableCaretDeliveryTest {
    private fun deliver(field: HiddenCaretDestination, text: String = "hello") = DictationTextWriter.commit(
        field, text, refreshMergeSnapshot = { MergeSnapshot.CARET_UNREADABLE }, pause = { },
    )

    @Test fun `inserts once into a draft whose caret stays hidden`() {
        val field = HiddenCaretDestination("draft ")
        val result = deliver(field)

        assertEquals("draft hello", field.raw)
        assertEquals(listOf("ime"), field.calls)
        assertEquals(InjectMethod.DIRECT, result.method)
        assertNull("The prior draft is unknown, so undo must not rewrite the field", result.priorText)
    }

    @Test fun `dictating the placeholder's own words is not inserted twice`() {
        val field = HiddenCaretDestination("Message", placeholder = true, caretAppears = true)

        assertEquals(InjectMethod.DIRECT, deliver(field, "Message").method)
        assertEquals("Message", field.raw)
        assertEquals(listOf("ime"), field.calls)
    }

    @Test fun `pastes when there is no input connection or it swallowed the insert`() {
        for (field in listOf(HiddenCaretDestination("draft ", ime = false), HiddenCaretDestination("draft ", imeLands = false))) {
            assertEquals(InjectMethod.FROM_CLIPBOARD, deliver(field).method)
            assertEquals("draft hello", field.raw)
            assertEquals(listOf("ime", "paste"), field.calls)
        }
    }

    @Test fun `reports failure without a whole-field write or a sibling field`() {
        val field = HiddenCaretDestination("draft", ime = false, paste = false)
        val result = deliver(field)

        assertEquals(InjectMethod.NONE, result.method)
        assertEquals("draft", field.raw)
        assertTrue("replace" !in field.calls)
        assertTrue(!shouldTryNextCandidate(result))
    }

    @Test fun `an unavailable snapshot still writes nothing`() {
        val field = HiddenCaretDestination("draft")
        val result = DictationTextWriter.commit(
            field, "hello", refreshMergeSnapshot = { MergeSnapshot.UNAVAILABLE }, pause = { },
        )

        assertEquals(InjectMethod.NONE, result.method)
        assertTrue(field.calls.isEmpty())
    }
}
