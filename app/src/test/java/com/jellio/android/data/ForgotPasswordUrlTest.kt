package com.jellio.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForgotPasswordUrlTest {
    @Test
    fun parsesBothCasings() {
        val url = "https://auth.example.com/recovery/"
        assertEquals(url, parseForgotPasswordUrl("""{"forgotPasswordUrl":"$url"}"""))
        assertEquals(url, parseForgotPasswordUrl("""{"ForgotPasswordUrl":"$url"}"""))
        assertEquals(url, parseForgotPasswordUrl("""{"FORGOTPASSWORDURL":"$url"}"""))
    }

    @Test
    fun trimsAndAcceptsHttp() {
        assertEquals("http://10.0.0.2:9000/r", parseForgotPasswordUrl("""{"forgotPasswordUrl":"  http://10.0.0.2:9000/r  "}"""))
        assertEquals("HTTPS://a.example", cleanForgotPasswordUrl("HTTPS://a.example"))
    }

    @Test
    fun unsetValuesGiveNull() {
        assertNull(parseForgotPasswordUrl(null))
        assertNull(parseForgotPasswordUrl(""))
        assertNull(parseForgotPasswordUrl("{}"))
        assertNull(parseForgotPasswordUrl("""{"forgotPasswordUrl":null}"""))
        assertNull(parseForgotPasswordUrl("""{"forgotPasswordUrl":"   "}"""))
        assertNull(parseForgotPasswordUrl("""{"forgotPasswordUrl":42}"""))
        assertNull(parseForgotPasswordUrl("not json"))
        assertNull(parseForgotPasswordUrl("[]"))
    }

    @Test
    fun rejectsNonHttpValues() {
        assertNull(cleanForgotPasswordUrl("javascript:alert(1)"))
        assertNull(cleanForgotPasswordUrl("ftp://example.com"))
        assertNull(cleanForgotPasswordUrl("//example.com/x"))
        assertNull(cleanForgotPasswordUrl("/relative/path"))
        assertNull(cleanForgotPasswordUrl("example.com"))
        assertNull(cleanForgotPasswordUrl("https://"))
        assertNull(cleanForgotPasswordUrl("https:///path"))
        assertNull(cleanForgotPasswordUrl("https://exa mple.com"))
    }

    @Test
    fun parsesModeInBothCasings() {
        assertEquals(ForgotPasswordMode.EMAIL, parseForgotPasswordConfig("""{"forgotPasswordMode":"email"}""").mode)
        assertEquals(ForgotPasswordMode.EMAIL, parseForgotPasswordConfig("""{"ForgotPasswordMode":"EMAIL"}""").mode)
        assertEquals(ForgotPasswordMode.EMAIL, parseForgotPasswordConfig("""{"forgotPasswordMode":" Email "}""").mode)
        assertEquals(ForgotPasswordMode.CODE, parseForgotPasswordConfig("""{"ForgotPasswordMode":"code"}""").mode)
    }

    @Test
    fun missingOrUnknownModeMeansCode() {
        assertEquals(ForgotPasswordConfig.DEFAULT, parseForgotPasswordConfig(null))
        assertEquals(ForgotPasswordConfig.DEFAULT, parseForgotPasswordConfig("not json"))
        assertEquals(ForgotPasswordMode.CODE, parseForgotPasswordConfig("{}").mode)
        assertEquals(ForgotPasswordMode.CODE, parseForgotPasswordConfig("""{"forgotPasswordMode":""}""").mode)
        assertEquals(ForgotPasswordMode.CODE, parseForgotPasswordConfig("""{"forgotPasswordMode":"sms"}""").mode)
        assertEquals(ForgotPasswordMode.CODE, parseForgotPasswordConfig("""{"forgotPasswordMode":null}""").mode)
        assertEquals(ForgotPasswordMode.CODE, parseForgotPasswordConfig("""{"forgotPasswordMode":1}""").mode)
    }

    @Test
    fun carriesUrlAndModeTogether() {
        val config = parseForgotPasswordConfig("""{"forgotPasswordUrl":"https://a.example/r","forgotPasswordMode":"email"}""")
        assertEquals("https://a.example/r", config.url)
        assertEquals(ForgotPasswordMode.EMAIL, config.mode)
        assertNull(parseForgotPasswordConfig("""{"forgotPasswordUrl":null,"forgotPasswordMode":"email"}""").url)
    }
}
