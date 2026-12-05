package com.drbisay.geminiautoreply.parser

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.ContactItem
import com.drbisay.geminiautoreply.model.PhoneContactCandidate
import java.io.BufferedReader
import java.io.InputStreamReader

object ContactImportParser {

    fun loadPhoneContacts(context: Context, existingNamesOrPhones: Set<String>): List<PhoneContactCandidate> {
        val results = LinkedHashMap<String, PhoneContactCandidate>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val phoneIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIdx)?.trim().orEmpty()
                val phone = cursor.getString(phoneIdx)?.trim().orEmpty()
                if (name.isBlank()) continue
                val key = name.lowercase()
                if (!results.containsKey(key)) {
                    val normPhone = phone.replace(Regex("""[\s\-().]+"""), "")
                    val imported = existingNamesOrPhones.contains(key) ||
                        (normPhone.isNotEmpty() && existingNamesOrPhones.contains(normPhone))
                    results[key] = PhoneContactCandidate(
                        name = name,
                        phone = phone,
                        alreadyImported = imported
                    )
                }
            }
        }
        return results.values.toList()
    }

    fun parseContactsFile(
        context: Context,
        uri: Uri,
        defaultCategory: ContactCategory
    ): Result<List<ContactItem>> {
        return try {
            val fileName = WhatsAppExportParser.queryFileName(context, uri).lowercase()
            val text = readPlainText(context, uri)
            val contacts = if (fileName.endsWith(".vcf") || text.contains("BEGIN:VCARD", ignoreCase = true)) {
                parseVcf(text, defaultCategory)
            } else {
                parseCsv(text, defaultCategory)
            }
            Result.success(contacts)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun readPlainText(context: Context, uri: Uri): String {
        context.contentResolver.openInputStream(uri)?.use { input ->
            return BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
        } ?: throw IllegalStateException("Impossible de lire le fichier.")
    }

    private fun parseVcf(text: String, defaultCategory: ContactCategory): List<ContactItem> {
        val contacts = mutableListOf<ContactItem>()
        var currentName = ""
        var currentPhone = ""
        var currentNote = ""

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.equals("BEGIN:VCARD", ignoreCase = true) -> {
                    currentName = ""
                    currentPhone = ""
                    currentNote = ""
                }
                line.startsWith("FN:", ignoreCase = true) -> {
                    currentName = line.substringAfter(":").trim()
                }
                line.startsWith("TEL", ignoreCase = true) && line.contains(":") -> {
                    if (currentPhone.isBlank()) {
                        currentPhone = line.substringAfter(":").trim()
                    }
                }
                line.startsWith("NOTE:", ignoreCase = true) -> {
                    currentNote = line.substringAfter(":").trim()
                }
                line.equals("END:VCARD", ignoreCase = true) -> {
                    if (currentName.isNotBlank()) {
                        contacts.add(
                            ContactItem(
                                name = currentName,
                                phone = currentPhone,
                                category = defaultCategory,
                                customNote = currentNote
                            )
                        )
                    }
                }
            }
        }
        return contacts
    }

    private fun parseCsv(text: String, defaultCategory: ContactCategory): List<ContactItem> {
        val contacts = mutableListOf<ContactItem>()
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        lines.forEachIndexed { index, line ->
            val sep = if (line.count { it == ';' } >= line.count { it == ',' }) ';' else ','
            val cols = line.split(sep).map { it.trim().trim('"') }
            if (cols.isEmpty()) return@forEachIndexed
            val firstCol = cols[0]
            if (index == 0 && (firstCol.equals("nom", true) || firstCol.equals("name", true))) {
                return@forEachIndexed
            }
            if (firstCol.isBlank()) return@forEachIndexed
            val phone = cols.getOrNull(1).orEmpty()
            val catRaw = cols.getOrNull(2).orEmpty()
            val note = cols.getOrNull(3).orEmpty()
            val cat = if (catRaw.isNotBlank()) ContactCategory.fromName(catRaw) else defaultCategory
            contacts.add(
                ContactItem(
                    name = firstCol,
                    phone = phone,
                    category = if (cat == ContactCategory.ALL) defaultCategory else cat,
                    customNote = note
                )
            )
        }
        return contacts
    }
}
