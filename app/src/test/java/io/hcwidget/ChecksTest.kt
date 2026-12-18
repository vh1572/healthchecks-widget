package io.hcwidget

import org.junit.Assert.*
import org.junit.Test

class ChecksTest {
    private fun snapshot(vararg states: State) = Snapshot(states.mapIndexed { i, state ->
        Check(i.toString(), "Check $i", state)
    }.sortedBy { it.state }, 100)

    @Test fun mixed() {
        val data = snapshot(State.UP, State.GRACE, State.DOWN, State.UP, State.UP, State.UP, State.PAUSED)
        assertEquals("4 of 6 checks are OK", data.title)
        assertEquals("1 down · 1 in grace · 1 paused", data.breakdown)
        assertEquals(RED, data.color)
        assertEquals(data, parse(data.encode()))
    }

    @Test fun inactiveAndHealthy() {
        assertEquals("No checks", snapshot().title)
        assertEquals("All checks paused", snapshot(State.PAUSED).title)
        assertEquals("All active checks are OK", snapshot(State.UP, State.UP, State.PAUSED).title)
        assertEquals(GREEN, snapshot(State.UP).color)
        assertEquals(AMBER, snapshot(State.NEW).color)
    }

    @Test fun api() {
        val json = """{"checks":[
            {"unique_key":"a","name":"Beta","status":"up","started":true},
            {"unique_key":"b","name":"","slug":"Job","status":"future"},
            {"unique_key":"c","name":"Alpha","status":"up"}]}"""
        val data = parse(json, 123)
        assertEquals(listOf("Job", "Alpha", "Beta"), data.checks.map { it.name })
        assertEquals(AMBER, data.color)
        assertEquals("2 of 3 checks are OK", data.title)
        assertThrows(BadKey::class.java) { parse("""{"checks":[{"uuid":"write"}]}""", 1) }
        assertThrows(Exception::class.java) { parse("""{"error":"offline"}""", 1) }
    }

    @Test fun escalation() {
        val grace = snapshot(State.GRACE)
        val down = snapshot(State.DOWN)
        assertEquals(Alert.RING, decide(null, grace))
        assertEquals(Alert.KEEP, decide(grace, grace.copy(time = 123)))
        assertEquals(Alert.RING, decide(grace, down))
        assertEquals(Alert.RING, decide(snapshot(State.NEW), grace))
        assertEquals(Alert.UPDATE, decide(down, grace))
        assertEquals(Alert.CLEAR, decide(down, snapshot(State.UP)))
        assertEquals(Alert.CLEAR, decide(down, snapshot(State.PAUSED)))
        assertEquals(Alert.CLEAR, decide(down, snapshot()))
    }

    @Test fun compareByIdentity() {
        val both = snapshot(State.DOWN, State.DOWN)
        val first = snapshot(State.DOWN, State.UP)
        val second = snapshot(State.UP, State.DOWN)
        assertEquals(Alert.RING, decide(first, second))
        assertEquals(Alert.RING, decide(first, both))
        assertEquals(Alert.UPDATE, decide(both, second))
    }

    @Test fun input() {
        assertEquals("test-key", keyInput("  test-key\n"))
        listOf("", null, "key\nother", "https://hc-ping.com/example", "data:test", "key value")
            .forEach { assertNull(keyInput(it)) }
    }
}
