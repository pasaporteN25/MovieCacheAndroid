package io.github.pasaporten25.movieinbox.instance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstanceAddressTest {
    private fun valid(raw: String): InstanceAddress =
        (InstanceAddress.parse(raw) as AddressResult.Valid).address

    private fun problem(raw: String): AddressProblem =
        (InstanceAddress.parse(raw) as AddressResult.Invalid).problem

    @Test
    fun `normalizes like the server's public origin`() {
        assertEquals("http://192.168.0.34:8090", valid(" http://192.168.0.34:8090/ ").origin)
        assertEquals("https://casa.local", valid("HTTPS://Casa.Local:443").origin)
        assertEquals("http://casa.local", valid("http://casa.local:80").origin)
        assertEquals("https://[::1]:8765", valid("https://[::1]:8765").origin)
        assertEquals("http://192.168.0.34:8090/", valid("http://192.168.0.34:8090").startUrl)
    }

    @Test
    fun `knows when the connection is not encrypted`() {
        assertTrue(valid("http://192.168.0.34:8090").isCleartext)
        assertFalse(valid("https://192.168.0.34:8765").isCleartext)
    }

    @Test
    fun `rejects what is not a bare origin`() {
        assertEquals(AddressProblem.EMPTY, problem("  "))
        assertEquals(AddressProblem.MISSING_SCHEME, problem("192.168.0.34:8090"))
        assertEquals(AddressProblem.MISSING_SCHEME, problem("casa.local:8090"))
        assertEquals(AddressProblem.UNSUPPORTED_SCHEME, problem("ftp://casa.local"))
        assertEquals(AddressProblem.CREDENTIALS, problem("http://lucas:x@casa.local"))
        assertEquals(AddressProblem.PATH, problem("http://casa.local/login"))
        assertEquals(AddressProblem.PATH, problem("http://casa.local/?view=home"))
        assertEquals(AddressProblem.MALFORMED, problem("http://"))
    }

    @Test
    fun `owns only its own scheme, host and port`() {
        val instance = valid("http://192.168.0.34:8090")
        assertTrue(instance.owns("http://192.168.0.34:8090/?view=catalog&movie=12"))
        assertTrue(instance.owns("HTTP://192.168.0.34:8090/login"))
        assertFalse(instance.owns("https://192.168.0.34:8090/"))
        assertFalse(instance.owns("http://192.168.0.34:8091/"))
        assertFalse(instance.owns("http://192.168.0.35:8090/"))
        assertFalse(instance.owns("https://www.imdb.com/title/tt0111161/"))
        assertFalse(instance.owns("mailto:lucas@example.com"))
        assertFalse(instance.owns("blob:http://192.168.0.34:8090/abc"))
        assertFalse(instance.owns("not a url"))

        val defaultPort = valid("https://casa.local")
        assertTrue(defaultPort.owns("https://casa.local:443/"))
        assertTrue(defaultPort.owns("https://CASA.local/static/app.js"))
    }
}
