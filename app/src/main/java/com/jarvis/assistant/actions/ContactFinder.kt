package com.jarvis.assistant.actions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/** One phone number of one contact. */
data class PhoneContact(val name: String, val number: String)

/** Finds contacts by name or nickname ("mummy" also finds "Mom", "Maa"). */
class ContactFinder(private val context: Context) {

    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Reads all contacts with a phone number (one entry per contact). */
    private fun allContacts(): List<PhoneContact> {
        val list = ArrayList<PhoneContact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null,
            ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                list.add(PhoneContact(name, number))
            }
        }
        // Same person with several numbers: keep the first (primary) one.
        return list.distinctBy { it.name.trim().lowercase() }
    }

    /** Best matching contacts (more than one = ambiguous). Empty if none. */
    fun find(spokenName: String): List<PhoneContact> {
        if (!hasPermission()) return emptyList()
        return Matching.bestMatches(spokenName, allContacts()) { it.name }
    }
}
