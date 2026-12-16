package com.sneakyutils.secrets

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CredentialsTest {
    @Test
    fun parsesCommentsBlanksTrimmingAndEqualsInValue() {
        val text = """
            # a comment

              INFISICAL_CLIENT_ID =  id-1
            INFISICAL_CLIENT_SECRET=se=cr=et
            INFISICAL_PROJECT_ID=proj  
        """.trimIndent()
        val c = Credentials.parse(text).credentials
        assertNotNull(c)
        assertEquals("id-1", c!!.clientId)
        assertEquals("se=cr=et", c.clientSecret)
        assertEquals("proj", c.projectId)
    }

    @Test
    fun reportsMissingKeysByName() {
        val r = Credentials.parse("INFISICAL_CLIENT_ID=a\nINFISICAL_PROJECT_ID=\n")
        assertNull(r.credentials)
        assertEquals(listOf("INFISICAL_CLIENT_SECRET", "INFISICAL_PROJECT_ID"), r.missingKeys)
    }
}
