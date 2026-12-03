package io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session

import io.github.supermonster003.autojs6.plugin.three.macaw.speech.core.session.AppYield.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The state machine and the debounce of yielding to other apps (roadmap P15.4.4, D278).
 * zh-CN: 让出给其他应用的状态机与防抖 (路线图 P15.4.4, D278).
 */
class AppYieldTest {

    private val yield = AppYield()

    @Test
    fun `another app's recording holds at once and the hold lifts 2000 ms after it is gone`() {
        assertEquals(Step.HOLD, yield.observe(true, 1000))
        assertTrue(yield.held)
        assertNull(yield.liftAt())
        assertEquals(Step.NONE, yield.due(10_000))
        assertEquals(Step.NONE, yield.observe(false, 5000))
        assertEquals(7000L, yield.liftAt())
        assertEquals(Step.NONE, yield.due(6999))
        assertTrue(yield.held)
        assertEquals(Step.LIFT, yield.due(7000))
        assertFalse(yield.held)
        assertNull(yield.liftAt())
        assertEquals(Step.NONE, yield.due(20_000))
    }

    @Test
    fun `a recording that starts again within the debounce keeps the hold and restarts the wait`() {
        yield.observe(true, 0)
        yield.observe(false, 1000)
        assertEquals(Step.NONE, yield.observe(true, 2500))
        assertTrue(yield.held)
        assertNull(yield.liftAt())
        assertEquals(Step.NONE, yield.due(3000))
        yield.observe(false, 4000)
        assertEquals(Step.NONE, yield.due(5999))
        assertEquals(Step.LIFT, yield.due(6000))
    }

    @Test
    fun `repeated reports of the same state change nothing`() {
        assertEquals(Step.HOLD, yield.observe(true, 0))
        assertEquals(Step.NONE, yield.observe(true, 100))
        yield.observe(false, 1000)
        // A second "gone" does not push the lift back.
        yield.observe(false, 1900)
        assertEquals(3000L, yield.liftAt())
        assertEquals(Step.LIFT, yield.due(3000))
        assertFalse(yield.held)
        assertEquals(Step.NONE, yield.observe(false, 4000))
        assertNull(yield.liftAt())
    }

    @Test
    fun `a session in a round holds only once the round ended`() {
        assertEquals(Step.NONE, yield.observe(true, 0, canHold = false))
        assertFalse(yield.held)
        assertTrue(yield.foreign)
        assertEquals(Step.HOLD, yield.retry(500))
        assertTrue(yield.held)
    }

    @Test
    fun `a round that ends after the other app stopped does not hold`() {
        yield.observe(true, 0, canHold = false)
        yield.observe(false, 300, canHold = false)
        assertEquals(Step.NONE, yield.retry(500))
        assertFalse(yield.held)
        assertNull(yield.liftAt())
    }

    @Test
    fun `the debounce is configurable for the device tests`() {
        val quick = AppYield(quietMillis = 100)
        quick.observe(true, 0)
        quick.observe(false, 50)
        assertEquals(Step.LIFT, quick.due(150))
        assertEquals(2000L, AppYield.QUIET_MILLIS)
    }
}
