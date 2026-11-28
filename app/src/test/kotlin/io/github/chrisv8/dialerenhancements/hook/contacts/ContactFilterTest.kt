// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Chris (chris-v8)

package io.github.chrisv8.dialerenhancements.hook.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactFilterTest {
    private val viewOnly = setOf("com.whatsapp", "org.thoughtcrime.securesms")
    private val google = AccountKey("com.google", "me@example.com", null)
    private val whatsApp = AccountKey("com.whatsapp", "WhatsApp", null)

    @Test
    fun `nothing chosen and nothing hidden adds no condition`() {
        assertNull(ContactFilter().selection())
        assertNull(ContactFilter().selection(emptySet()))
    }

    @Test
    fun `all contacts hides view-only ones`() {
        val (sql, args) = ContactFilter().selection(viewOnly)!!
        assertTrue(sql.contains("account_type IS NULL OR account_type NOT IN (?,?)"))
        assertEquals(viewOnly.toList(), args)
    }

    @Test
    fun `a normal account keeps hiding, with arguments in order`() {
        val (sql, args) = ContactFilter(account = google).selection(viewOnly)!!
        assertEquals(2, sql.split(" AND _id IN").size)
        assertEquals(viewOnly.toList() + listOf("com.google", "me@example.com"), args)
    }

    @Test
    fun `a chosen view-only account shows all its contacts`() {
        val filter = ContactFilter(account = whatsApp)
        assertFalse(filter.hidesViewOnly(viewOnly))
        val (sql, args) = filter.selection(viewOnly)!!
        assertFalse(sql.contains("NOT IN"))
        assertEquals(listOf("com.whatsapp", "WhatsApp"), args)
    }

    @Test
    fun `a label keeps hiding`() {
        val label = LabelKey(7, "Family", AccountKey.DEVICE)
        val (sql, args) = ContactFilter(label = label).selection(viewOnly)!!
        assertTrue(sql.contains("NOT IN"))
        assertEquals(viewOnly.toList() + "7", args)
    }
}
