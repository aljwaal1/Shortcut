package com.explapp.shortcut.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class ToolOutputTransactionTest {
    @Test
    fun writeFinishesBeforeOutputIsPublished() {
        val events = mutableListOf<String>()
        val output = publishToolOutput(
            "output",
            write = { events += "write $it" },
            publish = { events += "publish $it" },
            discard = { events += "discard $it" },
        )

        assertEquals("output", output)
        assertEquals(listOf("write output", "publish output"), events)
    }

    @Test
    fun failedWriteNeverPublishesAndDiscardsIncompleteOutput() {
        val events = mutableListOf<String>()
        val failure = IOException("provider stopped writing")
        val caught = assertThrows(IOException::class.java) {
            publishToolOutput(
                "output",
                write = { events += "write"; throw failure },
                publish = { events += "publish" },
                discard = { events += "discard" },
            )
        }

        assertSame(failure, caught)
        assertEquals(listOf("write", "discard"), events)
    }

    @Test
    fun failedPublishStillDiscardsAndKeepsOriginalCause() {
        val failure = IOException("could not finish saving")
        val cleanup = IOException("could not remove pending output")
        val caught = assertThrows(IOException::class.java) {
            publishToolOutput(
                "output",
                write = {},
                publish = { throw failure },
                discard = { throw cleanup },
            )
        }

        assertSame(failure, caught)
        assertEquals(listOf(cleanup), caught.suppressed.toList())
    }
}
