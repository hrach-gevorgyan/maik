package com.maik.app

import com.maik.app.data.Conversation
import com.maik.app.data.Message
import com.maik.app.data.filterConversations
import com.maik.app.data.findInMessages
import com.maik.app.data.speakableText
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationFilterTest {

    private val trip = Conversation("a", "Trip", listOf(Message("paris is nice", fromUser = true)))
    private val code = Conversation("b", "Kotlin help", pinned = true)
    private val food = Conversation("c", "Dinner")

    @Test
    fun `pinned chats come first and the rest keep their order`() {
        assertEquals(listOf("b", "a", "c"), filterConversations(listOf(trip, code, food), "").map { it.id })
    }

    @Test
    fun `search matches message text as well as titles, ignoring case and spaces`() {
        assertEquals(listOf("a"), filterConversations(listOf(trip, code, food), "  PARIS ").map { it.id })
        assertEquals(listOf("b"), filterConversations(listOf(trip, code, food), "kotlin").map { it.id })
    }

    @Test
    fun `no match is an empty list, not an error`() {
        assertEquals(emptyList<Conversation>(), filterConversations(listOf(trip, code, food), "zzz"))
    }

    @Test
    fun `find in chat returns every matching message, oldest first`() {
        val messages = listOf(
            Message("Where is the train station?", fromUser = true),
            Message("The station is north of the square.", fromUser = false),
            Message("Thanks", fromUser = true)
        )
        assertEquals(listOf(0, 1), findInMessages(messages, " STATION "))
        assertEquals(emptyList<Int>(), findInMessages(messages, ""))
        assertEquals(emptyList<Int>(), findInMessages(messages, "airport"))
    }

    @Test
    fun `message keys stay unique even within one millisecond`() {
        val messages = listOf(
            Message("first", fromUser = true, at = 1000L),
            Message("same instant", fromUser = false, at = 1000L),
            Message("also same instant", fromUser = false, at = 1000L),
            Message("later", fromUser = true, at = 1001L)
        )
        val keys = com.maik.app.data.messageKeys(messages)
        assertEquals(messages.size, keys.distinct().size)
        // The first of a timestamp keeps the plain value, so nothing re-keys when a
        // later message happens to land in the same millisecond.
        assertEquals("1000", keys.first())
    }

    @Test
    fun `deleting a message leaves the other keys as they were`() {
        val messages = listOf(
            Message("question", fromUser = true, at = 1000L),
            Message("answer", fromUser = false, at = 2000L),
            Message("next question", fromUser = true, at = 3000L),
            Message("next answer", fromUser = false, at = 4000L)
        )
        val before = com.maik.app.data.messageKeys(messages)
        val after = com.maik.app.data.messageKeys(messages.filterIndexed { i, _ -> i != 1 })
        // Keys follow the message, not its position, so the list keeps each row's state.
        assertEquals(before.filterIndexed { i, _ -> i != 1 }, after)
    }

    @Test
    fun `read aloud says the words, not the markdown`() {
        val reply = "## Route\n\n- Take the **U2** to `Alexanderplatz`\n- Walk *five* minutes"
        assertEquals("Route Take the U2 to Alexanderplatz Walk five minutes", speakableText(reply))
    }
}
