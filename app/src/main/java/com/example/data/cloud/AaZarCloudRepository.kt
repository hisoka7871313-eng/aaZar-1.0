package com.example.data.cloud

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Authenticated Firestore repository for aaZar's persistent personalization profile,
 * long-term memory facts, and full cloud chat history.
 * Always connects to the custom database ID from R.string.firestore_database_id.
 */
class AaZarCloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(resolveDatabaseId(context))
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Bitte zuerst mit Google anmelden.")
    }

    fun observeProfile(userId: String): Flow<UserPersonalizationProfile?> {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val docPath = "users/$userId/profile/$PREFERENCES_DOC_ID"
        return db.collection("users")
            .document(userId)
            .collection("profile")
            .document(PREFERENCES_DOC_ID)
            .snapshots()
            .map { snapshot ->
                snapshot.toObject(
                    UserPersonalizationProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, docPath)
                }
                throw error
            }
    }

    suspend fun saveOrUpdateProfile(profile: UserPersonalizationProfile): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/profile/$PREFERENCES_DOC_ID"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users")
                .document(uid)
                .collection("profile")
                .document(PREFERENCES_DOC_ID)
            docPath = ref.path
            val existingSnap = ref.get().await()
            if (existingSnap.exists()) {
                ref.update(profile.toUpdateMap()).await()
            } else {
                ref.set(profile.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeMemories(userId: String): Flow<List<MemoryFact>> {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val colPath = "users/$userId/memories"
        return db.collection("users")
            .document(userId)
            .collection("memories")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(80)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    MemoryFact::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, colPath)
                }
                throw error
            }
    }

    suspend fun addMemoryFact(
        content: String,
        category: MemoryCategory = MemoryCategory.KONTEXT,
        importance: Int = 3,
        pinned: Boolean = false
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/memories"
        return try {
            val uid = requireUserId()
            val cleaned = content.trim().take(500)
            require(cleaned.isNotEmpty()) { "Erinnerung darf nicht leer sein." }
            val ref = db.collection("users").document(uid).collection("memories").document()
            docPath = ref.path
            val fact = MemoryFact(
                userId = uid,
                content = cleaned,
                category = category.name,
                importance = importance.coerceIn(1, 5),
                pinned = pinned
            )
            ref.set(fact.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleMemoryPinned(memoryId: String, pinned: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/memories/$memoryId"
        return try {
            val uid = requireUserId()
            require(memoryId.isNotBlank()) { "memoryId darf nicht leer sein." }
            val ref = db.collection("users").document(uid).collection("memories").document(memoryId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMemoryFact(memoryId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/memories/$memoryId"
        return try {
            val uid = requireUserId()
            require(memoryId.isNotBlank()) { "memoryId darf nicht leer sein." }
            val ref = db.collection("users").document(uid).collection("memories").document(memoryId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeChatMessages(userId: String): Flow<List<CloudChatMessage>> {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val colPath = "users/$userId/chatMessages"
        return db.collection("users")
            .document(userId)
            .collection("chatMessages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limitToLast(100)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CloudChatMessage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, colPath)
                }
                throw error
            }
    }

    suspend fun saveChatMessage(
        isUser: Boolean,
        text: String,
        thoughtSummary: String? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chatMessages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(12000)
            require(cleanText.isNotEmpty()) { "Nachricht darf nicht leer sein." }
            val ref = db.collection("users").document(uid).collection("chatMessages").document()
            docPath = ref.path
            val msg = CloudChatMessage(
                userId = uid,
                role = if (isUser) "user" else "model",
                text = cleanText,
                thoughtSummary = thoughtSummary
            )
            ref.set(msg.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearChatMessages(): Result<Unit> {
        var colPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chatMessages"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("chatMessages")
            colPath = colRef.path
            val docs = colRef.get().await().documents
            if (docs.isNotEmpty()) {
                docs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserCloudData(): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            val memories = userRef.collection("memories").get().await().documents
            val messages = userRef.collection("chatMessages").get().await().documents
            val allDocs = memories + messages
            allDocs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val PREFERENCES_DOC_ID = "preferences"
        private const val DEFAULT_DATABASE_ID = "ai-studio-android-aazar-5003bd2f-3bce-41cf-a583-23cd14ba58b7"

        private fun resolveDatabaseId(context: Context): String {
            val appCtx = context.applicationContext
            val resId = appCtx.resources.getIdentifier("firestore_database_id", "string", appCtx.packageName)
                .takeIf { it != 0 }
                ?: appCtx.resources.getIdentifier("firestore_database_id", "string", "com.example")
            if (resId != 0) {
                val fromRes = runCatching { appCtx.getString(resId) }.getOrNull()?.trim()
                if (!fromRes.isNullOrEmpty()) return fromRes
            }
            return DEFAULT_DATABASE_ID
        }
    }
}
