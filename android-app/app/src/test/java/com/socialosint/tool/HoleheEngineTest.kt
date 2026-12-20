package com.socialosint.tool

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HoleheEngineTest {
    @Test
    fun substringBetweenExtractsSafely() {
        val raw = """{"config":{"csrf_token":"abc123","other":"x"}}"""
        assertEquals("abc123", HoleheHttp.substringBetween(raw, "\"csrf_token\":\"", "\""))
        assertNull(HoleheHttp.substringBetween(raw, "missing", "\""))
    }

    @Test
    fun registryHasAll123Modules() {
        assertEquals(123, HoleheEngine.modules.size)
    }

    @Test
    fun passwordRecoveryFilterSkips4Modules() = runBlocking {
        assertEquals(4, HoleheEngine.passwordRecoveryNames.size)
        val filtered = HoleheEngine.modules.filter {
            it.name.lowercase() !in HoleheEngine.passwordRecoveryNames
        }
        assertEquals(119, filtered.size)
    }
}
