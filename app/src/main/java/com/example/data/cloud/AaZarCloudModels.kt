package com.example.data.cloud

import androidx.annotation.Keep
import com.example.data.ai.GeminiChatService
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AssistantTone(
    val germanTitle: String,
    val promptGuidance: String
) {
    FREUNDLICH_SCHLAU(
        germanTitle = "Freundlich & Schlau",
        promptGuidance = "Sei herzlich, aufmerksam, proaktiv und gedankenstark. Erkläre Zusammenhänge kurz und clever."
    ),
    DIREKT_EFFIZIENT(
        germanTitle = "Direkt & Effizient",
        promptGuidance = "Komm sofort auf den Punkt. Kurze, glasklare Sätze ohne Floskeln; handle schnell und zielstrebig."
    ),
    HUMORVOLL(
        germanTitle = "Locker & Humorvoll",
        promptGuidance = "Antworte natürlich, locker, charmant und mit feinem Humor – bleibe dabei trotzdem präzise und hilfreich."
    ),
    AUSFUEHRLICH(
        germanTitle = "Ausführlich & Erklärend",
        promptGuidance = "Gib strukturierte, tiefgehende Antworten mit Hintergrundinfos, Alternativen und praktischen Tipps."
    );

    companion object {
        fun fromRaw(raw: String?): AssistantTone =
            entries.firstOrNull { it.name == raw } ?: FREUNDLICH_SCHLAU
    }
}

enum class MemoryCategory(val germanTitle: String) {
    FAKT("Fakt"),
    VORLIEBE("Vorliebe"),
    AUFGABE("Aufgabe"),
    KONTEXT("Kontext");

    companion object {
        fun fromRaw(raw: String?): MemoryCategory =
            entries.firstOrNull { it.name == raw } ?: KONTEXT
    }
}

@Keep
@IgnoreExtraProperties
data class UserPersonalizationProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val assistantTone: String = AssistantTone.FREUNDLICH_SCHLAU.name,
    val customInstructions: String = "",
    val noiseFilterLevel: Int = 2,
    val preferredModel: String = GeminiChatService.PRIMARY_MODEL,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedTone: AssistantTone
        get() = AssistantTone.fromRaw(assistantTone)

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "displayName" to displayName.trim().take(60),
        "assistantTone" to AssistantTone.fromRaw(assistantTone).name,
        "customInstructions" to customInstructions.trim().take(1000),
        "noiseFilterLevel" to noiseFilterLevel.coerceIn(1, 3),
        "preferredModel" to preferredModel.trim().ifBlank { GeminiChatService.PRIMARY_MODEL }.take(80),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "displayName" to displayName.trim().take(60),
        "assistantTone" to AssistantTone.fromRaw(assistantTone).name,
        "customInstructions" to customInstructions.trim().take(1000),
        "noiseFilterLevel" to noiseFilterLevel.coerceIn(1, 3),
        "preferredModel" to preferredModel.trim().ifBlank { GeminiChatService.PRIMARY_MODEL }.take(80),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class MemoryFact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val content: String = "",
    val category: String = MemoryCategory.KONTEXT.name,
    val importance: Int = 3,
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedCategory: MemoryCategory
        get() = MemoryCategory.fromRaw(category)

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "content" to content.trim().take(500),
        "category" to MemoryCategory.fromRaw(category).name,
        "importance" to importance.coerceIn(1, 5),
        "pinned" to pinned,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class CloudChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val text: String = "",
    val thoughtSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val isUserTurn: Boolean
        get() = role == "user"

    fun toCreateMap(uid: String): Map<String, Any> {
        val safeRole = if (role == "model") "model" else "user"
        val cleanThought = thoughtSummary?.trim()?.take(1500)?.takeIf { it.isNotBlank() }
        @Suppress("UNCHECKED_CAST")
        return mapOf(
            "userId" to uid,
            "role" to safeRole,
            "text" to text.trim().take(12000),
            "thoughtSummary" to cleanThought,
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>
    }
}
