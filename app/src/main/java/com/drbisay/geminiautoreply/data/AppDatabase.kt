package com.drbisay.geminiautoreply.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.drbisay.geminiautoreply.model.CategoryRule
import com.drbisay.geminiautoreply.model.ChatMessage
import com.drbisay.geminiautoreply.model.ContactCategory
import com.drbisay.geminiautoreply.model.ContactItem
import com.drbisay.geminiautoreply.model.DailySummary
import com.drbisay.geminiautoreply.model.DetectedAppointment
import com.drbisay.geminiautoreply.model.KnowledgeDoc
import com.drbisay.geminiautoreply.model.PendingDraft
import com.drbisay.geminiautoreply.model.ReplyMode
import com.drbisay.geminiautoreply.model.StyleProfile
import com.drbisay.geminiautoreply.model.StyleSample
import com.drbisay.geminiautoreply.model.UrgencyLevel

class AppDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "gemini_autoreply_pro.db", null, 2) {

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: AppDatabase(context).also { instance = it }
            }
        }

        fun normalizeKey(raw: String): String {
            return raw.lowercase()
                .replace(Regex("""[\s\-().]+"""), "")
                .trim()
        }

        fun normalizePhoneDigits(raw: String): String {
            return raw.replace(Regex("""\D"""), "")
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE contacts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                phone TEXT NOT NULL DEFAULT '',
                normalized_key TEXT NOT NULL,
                category TEXT NOT NULL,
                custom_note TEXT NOT NULL DEFAULT '',
                auto_reply_enabled INTEGER NOT NULL DEFAULT 1
            )
        """)
        db.execSQL("CREATE INDEX idx_contacts_key ON contacts(normalized_key)")

        db.execSQL("""
            CREATE TABLE category_rules (
                category TEXT PRIMARY KEY,
                enabled INTEGER NOT NULL DEFAULT 1,
                mode TEXT NOT NULL,
                custom_tone_prompt TEXT NOT NULL,
                allow_urgency_holding INTEGER NOT NULL DEFAULT 1
            )
        """)

        db.execSQL("""
            CREATE TABLE chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                contact_name TEXT NOT NULL,
                category TEXT NOT NULL,
                incoming_text TEXT NOT NULL,
                reply_text TEXT NOT NULL DEFAULT '',
                urgency TEXT NOT NULL DEFAULT 'LOW',
                urgency_reason TEXT NOT NULL DEFAULT '',
                was_auto_sent INTEGER NOT NULL DEFAULT 0,
                source_package TEXT NOT NULL DEFAULT 'com.whatsapp',
                timestamp INTEGER NOT NULL
            )
        """)
        db.execSQL("CREATE INDEX idx_messages_ts ON chat_messages(timestamp DESC)")

        db.execSQL("""
            CREATE TABLE style_samples (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                category TEXT NOT NULL,
                incoming_context TEXT NOT NULL,
                user_reply TEXT NOT NULL,
                source_file TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
        """)

        db.execSQL("""
            CREATE TABLE style_profiles (
                category TEXT PRIMARY KEY,
                dna_summary TEXT NOT NULL,
                sample_count INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
        """)

        db.execSQL("""
            CREATE TABLE knowledge_docs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                content TEXT NOT NULL,
                category_scope TEXT NOT NULL DEFAULT 'ALL',
                imported_at INTEGER NOT NULL
            )
        """)

        db.execSQL("""
            CREATE TABLE pending_drafts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                contact_name TEXT NOT NULL,
                category TEXT NOT NULL,
                incoming_text TEXT NOT NULL,
                suggested_reply TEXT NOT NULL,
                urgency TEXT NOT NULL DEFAULT 'LOW',
                urgency_reason TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
        """)

        db.execSQL("""
            CREATE TABLE daily_summaries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                content TEXT NOT NULL,
                message_count INTEGER NOT NULL DEFAULT 0,
                urgency_count INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
        """)


        db.execSQL("""
            CREATE TABLE IF NOT EXISTS detected_appointments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                contact_name TEXT NOT NULL,
                title TEXT NOT NULL,
                date_iso TEXT NOT NULL DEFAULT '',
                location TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
        """)

        // Seed default rules for all 8 categories
        ContactCategory.entries.forEach { cat ->
            val cv = ContentValues().apply {
                put("category", cat.name)
                put("enabled", 1)
                put("mode", cat.defaultMode.name)
                put("custom_tone_prompt", cat.defaultTonePrompt)
                put("allow_urgency_holding", 1)
            }
            db.insert("category_rules", null, cv)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS detected_appointments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                contact_name TEXT NOT NULL,
                title TEXT NOT NULL,
                date_iso TEXT NOT NULL DEFAULT '',
                location TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
        """)

    }

    // --- CONTACTS ---

    fun upsertContact(contact: ContactItem): Long {
        val db = writableDatabase
        val key = normalizeKey(contact.phone.ifBlank { contact.name })
        val cv = ContentValues().apply {
            put("name", contact.name.trim())
            put("phone", contact.phone.trim())
            put("normalized_key", key)
            put("category", contact.category.name)
            put("custom_note", contact.customNote.trim())
            put("auto_reply_enabled", if (contact.autoReplyEnabled) 1 else 0)
        }
        return if (contact.id > 0) {
            db.update("contacts", cv, "id = ?", arrayOf(contact.id.toString()))
            contact.id
        } else {
            val existing = findContactByNameOrPhone(contact.name, contact.phone)
            if (existing != null) {
                db.update("contacts", cv, "id = ?", arrayOf(existing.id.toString()))
                existing.id
            } else {
                db.insert("contacts", null, cv)
            }
        }
    }

    fun deleteContact(id: Long) {
        writableDatabase.delete("contacts", "id = ?", arrayOf(id.toString()))
    }

    fun getAllContacts(): List<ContactItem> {
        val list = mutableListOf<ContactItem>()
        readableDatabase.rawQuery(
            "SELECT id, name, phone, category, custom_note, auto_reply_enabled FROM contacts ORDER BY name COLLATE NOCASE ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ContactItem(
                        id = c.getLong(0),
                        name = c.getString(1),
                        phone = c.getString(2),
                        category = ContactCategory.fromName(c.getString(3)),
                        customNote = c.getString(4),
                        autoReplyEnabled = c.getInt(5) == 1
                    )
                )
            }
        }
        return list
    }

    fun findContactByNameOrPhone(name: String, phone: String = ""): ContactItem? {
        val normName = normalizeKey(name)
        val normPhone = normalizeKey(phone)
        val db = readableDatabase

        // 1. Fast indexed lookup on normalized_key
        val candidateKeys = listOf(normPhone, normName).filter { it.isNotEmpty() }.distinct()
        for (key in candidateKeys) {
            db.rawQuery(
                "SELECT id, name, phone, category, custom_note, auto_reply_enabled FROM contacts WHERE normalized_key = ? LIMIT 1",
                arrayOf(key)
            ).use { c ->
                if (c.moveToFirst()) return readContactCursor(c)
            }
        }

        // 2. Indexed/exact case-insensitive lookup on name (covers contacts saved with a phone number as key)
        if (name.isNotBlank()) {
            db.rawQuery(
                "SELECT id, name, phone, category, custom_note, auto_reply_enabled FROM contacts WHERE lower(trim(name)) = lower(trim(?)) LIMIT 1",
                arrayOf(name)
            ).use { c ->
                if (c.moveToFirst()) return readContactCursor(c)
            }
        }

        // 3. Safe suffix match ONLY when query contains >= 8 actual phone digits
        val queryDigits = normalizePhoneDigits(phone.ifBlank { name })
        if (queryDigits.length >= 8) {
            val suffix = queryDigits.takeLast(8)
            db.rawQuery(
                "SELECT id, name, phone, category, custom_note, auto_reply_enabled FROM contacts WHERE phone != '' AND normalized_key LIKE ?",
                arrayOf("%$suffix")
            ).use { c ->
                while (c.moveToNext()) {
                    val item = readContactCursor(c)
                    val itemDigits = normalizePhoneDigits(item.phone)
                    if (itemDigits.length >= 8 && itemDigits.endsWith(suffix)) {
                        return item
                    }
                }
            }
        }
        return null
    }

    private fun readContactCursor(c: android.database.Cursor): ContactItem {
        return ContactItem(
            id = c.getLong(0),
            name = c.getString(1),
            phone = c.getString(2),
            category = ContactCategory.fromName(c.getString(3)),
            customNote = c.getString(4),
            autoReplyEnabled = c.getInt(5) == 1
        )
    }

    // --- CATEGORY RULES ---

    fun getCategoryRules(): List<CategoryRule> {
        val map = mutableMapOf<ContactCategory, CategoryRule>()
        readableDatabase.rawQuery(
            "SELECT category, enabled, mode, custom_tone_prompt, allow_urgency_holding FROM category_rules",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val cat = ContactCategory.fromName(c.getString(0))
                map[cat] = CategoryRule(
                    category = cat,
                    enabled = c.getInt(1) == 1,
                    mode = ReplyMode.fromName(c.getString(2)),
                    customTonePrompt = c.getString(3),
                    allowUrgencyHoldingReply = c.getInt(4) == 1
                )
            }
        }
        return ContactCategory.entries.map { cat ->
            map[cat] ?: CategoryRule(category = cat)
        }
    }

    fun getRuleForCategory(category: ContactCategory): CategoryRule {
        return getCategoryRules().firstOrNull { it.category == category } ?: CategoryRule(category = category)
    }

    fun saveCategoryRule(rule: CategoryRule) {
        val cv = ContentValues().apply {
            put("category", rule.category.name)
            put("enabled", if (rule.enabled) 1 else 0)
            put("mode", rule.mode.name)
            put("custom_tone_prompt", rule.customTonePrompt)
            put("allow_urgency_holding", if (rule.allowUrgencyHoldingReply) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("category_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // --- CHAT MESSAGES ---

    fun insertMessage(msg: ChatMessage): Long {
        val cv = ContentValues().apply {
            put("contact_name", msg.contactName)
            put("category", msg.category.name)
            put("incoming_text", msg.incomingText)
            put("reply_text", msg.replyText)
            put("urgency", msg.urgency.name)
            put("urgency_reason", msg.urgencyReason)
            put("was_auto_sent", if (msg.wasAutoSent) 1 else 0)
            put("source_package", msg.sourcePackage)
            put("timestamp", msg.timestamp)
        }
        return writableDatabase.insert("chat_messages", null, cv)
    }

    fun getRecentMessages(limit: Int = 100): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, contact_name, category, incoming_text, reply_text, urgency, urgency_reason, was_auto_sent, source_package, timestamp FROM chat_messages ORDER BY timestamp DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(readMessageCursor(c))
            }
        }
        return list
    }

    fun getRecentMessagesForContact(contactName: String, limit: Int = 8): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, contact_name, category, incoming_text, reply_text, urgency, urgency_reason, was_auto_sent, source_package, timestamp FROM chat_messages WHERE lower(contact_name) = lower(?) ORDER BY timestamp DESC LIMIT ?",
            arrayOf(contactName, limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(readMessageCursor(c))
            }
        }
        return list.reversed()
    }

    fun getMessagesSince(sinceMillis: Long): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, contact_name, category, incoming_text, reply_text, urgency, urgency_reason, was_auto_sent, source_package, timestamp FROM chat_messages WHERE timestamp >= ? ORDER BY timestamp ASC",
            arrayOf(sinceMillis.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(readMessageCursor(c))
            }
        }
        return list
    }

    private fun readMessageCursor(c: android.database.Cursor): ChatMessage {
        return ChatMessage(
            id = c.getLong(0),
            contactName = c.getString(1),
            category = ContactCategory.fromName(c.getString(2)),
            incomingText = c.getString(3),
            replyText = c.getString(4),
            urgency = UrgencyLevel.fromName(c.getString(5)),
            urgencyReason = c.getString(6),
            wasAutoSent = c.getInt(7) == 1,
            sourcePackage = c.getString(8),
            timestamp = c.getLong(9)
        )
    }

    // --- STYLE SAMPLES & PROFILES ---

    fun insertStyleSamples(samples: List<StyleSample>): Int {
        val db = writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            samples.forEach { sample ->
                val cv = ContentValues().apply {
                    put("category", sample.category.name)
                    put("incoming_context", sample.incomingContext)
                    put("user_reply", sample.userReply)
                    put("source_file", sample.sourceFile)
                    put("created_at", sample.createdAt)
                }
                if (db.insert("style_samples", null, cv) != -1L) inserted++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return inserted
    }

    fun getStyleSamples(category: ContactCategory, limit: Int = 30): List<StyleSample> {
        val list = mutableListOf<StyleSample>()
        val sql = if (category == ContactCategory.ALL) {
            "SELECT id, category, incoming_context, user_reply, source_file, created_at FROM style_samples ORDER BY created_at DESC LIMIT ?"
        } else {
            "SELECT id, category, incoming_context, user_reply, source_file, created_at FROM style_samples WHERE category = ? OR category = 'ALL' ORDER BY CASE WHEN category = ? THEN 0 ELSE 1 END, created_at DESC LIMIT ?"
        }
        val args = if (category == ContactCategory.ALL) {
            arrayOf(limit.toString())
        } else {
            arrayOf(category.name, category.name, limit.toString())
        }
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list.add(
                    StyleSample(
                        id = c.getLong(0),
                        category = ContactCategory.fromName(c.getString(1)),
                        incomingContext = c.getString(2),
                        userReply = c.getString(3),
                        sourceFile = c.getString(4),
                        createdAt = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    fun getStyleSampleCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM style_samples", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun clearStyleSamples(category: ContactCategory? = null) {
        if (category == null || category == ContactCategory.ALL) {
            writableDatabase.delete("style_samples", null, null)
        } else {
            writableDatabase.delete("style_samples", "category = ?", arrayOf(category.name))
        }
    }

    fun saveStyleProfile(profile: StyleProfile) {
        val cv = ContentValues().apply {
            put("category", profile.category.name)
            put("dna_summary", profile.dnaSummary)
            put("sample_count", profile.sampleCount)
            put("updated_at", profile.updatedAt)
        }
        writableDatabase.insertWithOnConflict("style_profiles", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getStyleProfile(category: ContactCategory): StyleProfile? {
        readableDatabase.rawQuery(
            "SELECT category, dna_summary, sample_count, updated_at FROM style_profiles WHERE category = ?",
            arrayOf(category.name)
        ).use { c ->
            if (c.moveToFirst()) {
                return StyleProfile(
                    category = ContactCategory.fromName(c.getString(0)),
                    dnaSummary = c.getString(1),
                    sampleCount = c.getInt(2),
                    updatedAt = c.getLong(3)
                )
            }
        }
        return null
    }

    fun getAllStyleProfiles(): List<StyleProfile> {
        val list = mutableListOf<StyleProfile>()
        readableDatabase.rawQuery(
            "SELECT category, dna_summary, sample_count, updated_at FROM style_profiles ORDER BY updated_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    StyleProfile(
                        category = ContactCategory.fromName(c.getString(0)),
                        dnaSummary = c.getString(1),
                        sampleCount = c.getInt(2),
                        updatedAt = c.getLong(3)
                    )
                )
            }
        }
        return list
    }

    // --- KNOWLEDGE BASE DOCS ---

    fun insertKnowledgeDoc(doc: KnowledgeDoc): Long {
        val cv = ContentValues().apply {
            put("title", doc.title)
            put("content", doc.content)
            put("category_scope", doc.categoryScope.name)
            put("imported_at", doc.importedAt)
        }
        return writableDatabase.insert("knowledge_docs", null, cv)
    }

    fun getKnowledgeDocs(category: ContactCategory = ContactCategory.ALL): List<KnowledgeDoc> {
        val list = mutableListOf<KnowledgeDoc>()
        val sql = if (category == ContactCategory.ALL) {
            "SELECT id, title, content, category_scope, imported_at FROM knowledge_docs ORDER BY imported_at DESC"
        } else {
            "SELECT id, title, content, category_scope, imported_at FROM knowledge_docs WHERE category_scope = 'ALL' OR category_scope = ? ORDER BY imported_at DESC"
        }
        val args = if (category == ContactCategory.ALL) null else arrayOf(category.name)
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list.add(
                    KnowledgeDoc(
                        id = c.getLong(0),
                        title = c.getString(1),
                        content = c.getString(2),
                        categoryScope = ContactCategory.fromName(c.getString(3)),
                        importedAt = c.getLong(4)
                    )
                )
            }
        }
        return list
    }

    fun deleteKnowledgeDoc(id: Long) {
        writableDatabase.delete("knowledge_docs", "id = ?", arrayOf(id.toString()))
    }

    // --- PENDING DRAFTS (COPILOT MODE) ---

    fun insertPendingDraft(draft: PendingDraft): Long {
        val cv = ContentValues().apply {
            put("contact_name", draft.contactName)
            put("category", draft.category.name)
            put("incoming_text", draft.incomingText)
            put("suggested_reply", draft.suggestedReply)
            put("urgency", draft.urgency.name)
            put("urgency_reason", draft.urgencyReason)
            put("created_at", draft.createdAt)
        }
        return writableDatabase.insert("pending_drafts", null, cv)
    }

    fun getPendingDrafts(): List<PendingDraft> {
        val list = mutableListOf<PendingDraft>()
        readableDatabase.rawQuery(
            "SELECT id, contact_name, category, incoming_text, suggested_reply, urgency, urgency_reason, created_at FROM pending_drafts ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    PendingDraft(
                        id = c.getLong(0),
                        contactName = c.getString(1),
                        category = ContactCategory.fromName(c.getString(2)),
                        incomingText = c.getString(3),
                        suggestedReply = c.getString(4),
                        urgency = UrgencyLevel.fromName(c.getString(5)),
                        urgencyReason = c.getString(6),
                        createdAt = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    fun deletePendingDraft(id: Long) {
        writableDatabase.delete("pending_drafts", "id = ?", arrayOf(id.toString()))
    }

    // --- DAILY SUMMARIES ---

    fun insertSummary(summary: DailySummary): Long {
        val cv = ContentValues().apply {
            put("title", summary.title)
            put("content", summary.content)
            put("message_count", summary.messageCount)
            put("urgency_count", summary.urgencyCount)
            put("created_at", summary.createdAt)
        }
        return writableDatabase.insert("daily_summaries", null, cv)
    }

    fun getSummaries(limit: Int = 30): List<DailySummary> {
        val list = mutableListOf<DailySummary>()
        readableDatabase.rawQuery(
            "SELECT id, title, content, message_count, urgency_count, created_at FROM daily_summaries ORDER BY created_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    DailySummary(
                        id = c.getLong(0),
                        title = c.getString(1),
                        content = c.getString(2),
                        message_count = c.getInt(3),
                        urgency_count = c.getInt(4),
                        created_at = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    // --- DETECTED APPOINTMENTS (GOOGLE AGENDA) ---

    fun insertAppointment(appt: DetectedAppointment): Long {
        val cv = ContentValues().apply {
            put("contact_name", appt.contactName)
            put("title", appt.title)
            put("date_iso", appt.dateIso)
            put("location", appt.location)
            put("notes", appt.notes)
            put("created_at", appt.createdAt)
        }
        return writableDatabase.insert("detected_appointments", null, cv)
    }

    fun getAppointments(limit: Int = 20): List<DetectedAppointment> {
        val list = mutableListOf<DetectedAppointment>()
        readableDatabase.rawQuery(
            "SELECT id, contact_name, title, date_iso, location, notes, created_at FROM detected_appointments ORDER BY created_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    DetectedAppointment(
                        id = c.getLong(0),
                        contact_name = c.getString(1),
                        title = c.getString(2),
                        date_iso = c.getString(3),
                        location = c.getString(4),
                        notes = c.getString(5),
                        created_at = c.getLong(6)
                    )
                )
            }
        }
        return list
    }

    fun deleteAppointment(id: Long) {
        writableDatabase.delete("detected_appointments", "id = ?", arrayOf(id.toString()))
    }
}
