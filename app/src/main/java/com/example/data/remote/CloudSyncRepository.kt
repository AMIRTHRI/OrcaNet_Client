package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.model.Profile
import com.example.model.Subscription
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class CloudSnapshot<T>(
    val items: List<T>,
    val isFromCache: Boolean
)

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in with Google before accessing Firestore." }
        return uid
    }

    suspend fun checkIsAdmin(email: String?): Boolean {
        val normalized = email?.trim()?.lowercase().orEmpty()
        if (normalized == PRIMARY_ADMIN_EMAIL) return true
        val uid = auth.currentUser?.uid ?: return false
        val byUid = try {
            db.collection("admins").document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (byUid) return true
        if (normalized.isNotBlank() && ADMIN_EMAIL_REGEX.matches(normalized)) {
            return try {
                db.collection("admin_emails").document(normalized).get().await().exists()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
        return false
    }

    fun observeAdminEmails(): Flow<List<AdminEmailRecord>> = flow {
        val path = "admin_emails"
        emitAll(
            db.collection("admin_emails")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AdminEmailRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, shouldLog = auth.currentUser != null)
                    throw error
                }
        )
    }

    suspend fun adminAddAdminEmail(targetEmail: String, role: String = "ADMIN"): Result<Unit> {
        val normalized = targetEmail.trim().lowercase()
        if (!ADMIN_EMAIL_REGEX.matches(normalized) || normalized.length > 200) {
            return Result.failure(IllegalArgumentException("ایمیل جیمیل معتبر وارد کنید"))
        }
        val docRef = db.collection("admin_emails").document(normalized)
        val docPath = docRef.path
        return try {
            val uid = requireUserId()
            val myEmail = (auth.currentUser?.email ?: "").trim().lowercase().take(200)
            val safeRole = role.trim().ifBlank { "ADMIN" }.take(40)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "role" to safeRole,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "email" to normalized,
                        "role" to safeRole,
                        "addedByUid" to uid,
                        "addedByEmail" to myEmail,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminRemoveAdminEmail(targetEmail: String): Result<Unit> {
        val normalized = targetEmail.trim().lowercase()
        if (normalized == PRIMARY_ADMIN_EMAIL) {
            return Result.failure(IllegalStateException("ادمین اصلی قابل حذف نیست"))
        }
        if (!ADMIN_EMAIL_REGEX.matches(normalized)) {
            return Result.failure(IllegalArgumentException("ایمیل نامعتبر است"))
        }
        val docRef = db.collection("admin_emails").document(normalized)
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeUserAccount(userId: String): Flow<UserAccount?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserAccount::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, shouldLog = auth.currentUser?.uid == userId)
                    throw error
                }
        )
    }

    fun observeCloudProfilesWithMeta(userId: String): Flow<CloudSnapshot<CloudProfile>> = flow {
        val path = "users/$userId/synced_profiles"
        emitAll(
            db.collection("users").document(userId).collection("synced_profiles")
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    CloudSnapshot(
                        items = snapshot.toObjects(
                            CloudProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ),
                        isFromCache = snapshot.metadata.isFromCache
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, shouldLog = auth.currentUser?.uid == userId)
                    throw error
                }
        )
    }

    fun observeCloudProfiles(userId: String): Flow<List<CloudProfile>> =
        observeCloudProfilesWithMeta(userId).map { it.items }

    fun observeCloudSubscriptionsWithMeta(userId: String): Flow<CloudSnapshot<CloudSubscription>> = flow {
        val path = "users/$userId/synced_subscriptions"
        emitAll(
            db.collection("users").document(userId).collection("synced_subscriptions")
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    CloudSnapshot(
                        items = snapshot.toObjects(
                            CloudSubscription::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ),
                        isFromCache = snapshot.metadata.isFromCache
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, shouldLog = auth.currentUser?.uid == userId)
                    throw error
                }
        )
    }

    fun observeCloudSubscriptions(userId: String): Flow<List<CloudSubscription>> =
        observeCloudSubscriptionsWithMeta(userId).map { it.items }

    suspend fun fetchCloudProfilesServerFirst(userId: String): Result<List<CloudProfile>> {
        val colPath = "users/$userId/synced_profiles"
        return try {
            requireUserId()
            val snap = db.collection("users").document(userId)
                .collection("synced_profiles")
                .get(Source.SERVER)
                .await()
            val list = snap.toObjects(
                CloudProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, colPath)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudSubscriptionsServerFirst(userId: String): Result<List<CloudSubscription>> {
        val colPath = "users/$userId/synced_subscriptions"
        return try {
            requireUserId()
            val snap = db.collection("users").document(userId)
                .collection("synced_subscriptions")
                .get(Source.SERVER)
                .await()
            val list = snap.toObjects(
                CloudSubscription::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, colPath)
            Result.failure(e)
        }
    }

    fun observeMyEmailGrants(email: String): Flow<List<EmailGrant>> = flow {
        val normalized = email.trim().lowercase()
        val path = "email_grants"
        emitAll(
            db.collection("email_grants")
                .whereEqualTo("targetEmail", normalized)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EmailGrant::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, shouldLog = auth.currentUser != null)
                    throw error
                }
        )
    }

    fun observeAllUsers(): Flow<List<UserAccount>> = flow {
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UserAccount::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, shouldLog = auth.currentUser != null)
                    throw error
                }
        )
    }

    fun observeAllEmailGrants(): Flow<List<EmailGrant>> = flow {
        val path = "email_grants"
        emitAll(
            db.collection("email_grants")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EmailGrant::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, shouldLog = auth.currentUser != null)
                    throw error
                }
        )
    }

    suspend fun findUserByEmail(email: String): UserAccount? {
        val normalized = email.trim().lowercase()
        if (normalized.isEmpty()) return null
        return try {
            val snap = db.collection("users")
                .whereEqualTo("email", normalized)
                .limit(1)
                .get()
                .await()
            snap.documents.firstOrNull()?.toObject(
                UserAccount::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users")
            null
        }
    }

    suspend fun fetchAllUsersServerFirst(): Result<List<UserAccount>> {
        return try {
            requireUserId()
            val snap = db.collection("users").get(Source.SERVER).await()
            val users = snap.toObjects(
                UserAccount::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
            Result.success(users)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users")
            Result.failure(e)
        }
    }

    suspend fun ensureUserAccount(displayName: String, email: String?): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val safeName = displayName.trim().ifBlank { "OrcaNet User" }.take(120)
            val safeEmail = email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.take(200)

            val existingSnapshot = docRef.get().await()
            if (existingSnapshot.exists()) {
                @Suppress("UNCHECKED_CAST")
                val updatePayload = mapOf(
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updatePayload).await()
            } else {
                @Suppress("UNCHECKED_CAST")
                val createPayload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertProfile(profile: Profile): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("User must be signed in."))
        return upsertProfileForUser(targetUserId = uid, profile = profile)
    }

    suspend fun adminAssignProfileToUser(targetUserId: String, profile: Profile): Result<Unit> {
        requireUserId()
        return upsertProfileForUser(targetUserId = targetUserId, profile = profile)
    }

    private suspend fun upsertProfileForUser(targetUserId: String, profile: Profile): Result<Unit> {
        val safeUserId = sanitizeFirestoreId(targetUserId)
        val docId = sanitizeFirestoreId(profile.id)
        val docRef = db.collection("users").document(safeUserId)
            .collection("synced_profiles").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(profile.toFirestoreUpdateMap()).await()
            } else {
                docRef.set(profile.toFirestoreCreateMap(safeUserId)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudProfile(profileId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("User must be signed in."))
        return deleteProfileForUser(targetUserId = uid, profileId = profileId)
    }

    suspend fun adminDeleteUserProfile(targetUserId: String, profileId: String): Result<Unit> {
        requireUserId()
        return deleteProfileForUser(targetUserId = targetUserId, profileId = profileId)
    }

    private suspend fun deleteProfileForUser(targetUserId: String, profileId: String): Result<Unit> {
        val safeUserId = sanitizeFirestoreId(targetUserId)
        val docId = sanitizeFirestoreId(profileId)
        val docRef = db.collection("users").document(safeUserId)
            .collection("synced_profiles").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertSubscription(subscription: Subscription): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("User must be signed in."))
        return upsertSubscriptionForUser(targetUserId = uid, subscription = subscription)
    }

    suspend fun adminAssignSubscriptionToUser(targetUserId: String, subscription: Subscription): Result<Unit> {
        requireUserId()
        return upsertSubscriptionForUser(targetUserId = targetUserId, subscription = subscription)
    }

    private suspend fun upsertSubscriptionForUser(targetUserId: String, subscription: Subscription): Result<Unit> {
        val safeUserId = sanitizeFirestoreId(targetUserId)
        val docId = sanitizeFirestoreId(subscription.id)
        val docRef = db.collection("users").document(safeUserId)
            .collection("synced_subscriptions").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(subscription.toFirestoreUpdateMap()).await()
            } else {
                docRef.set(subscription.toFirestoreCreateMap(safeUserId)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudSubscription(subscriptionId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("User must be signed in."))
        return deleteSubscriptionForUser(targetUserId = uid, subscriptionId = subscriptionId)
    }

    suspend fun adminDeleteUserSubscription(targetUserId: String, subscriptionId: String): Result<Unit> {
        requireUserId()
        return deleteSubscriptionForUser(targetUserId = targetUserId, subscriptionId = subscriptionId)
    }

    private suspend fun deleteSubscriptionForUser(targetUserId: String, subscriptionId: String): Result<Unit> {
        val safeUserId = sanitizeFirestoreId(targetUserId)
        val docId = sanitizeFirestoreId(subscriptionId)
        val docRef = db.collection("users").document(safeUserId)
            .collection("synced_subscriptions").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminCreateEmailGrant(
        targetEmail: String,
        grantType: String,
        title: String,
        payload: String
    ): Result<Unit> {
        val grantId = sanitizeFirestoreId(UUID.randomUUID().toString())
        val docRef = db.collection("email_grants").document(grantId)
        val docPath = docRef.path
        return try {
            val adminUid = requireUserId()
            val adminEmail = (auth.currentUser?.email ?: "").trim().lowercase().take(200)
            val safeTargetEmail = targetEmail.trim().lowercase().take(200)
            val safeTitle = title.trim().ifBlank { "OrcaNet Config" }.take(120)
            val safePayload = payload.trim().take(8192)
            val safeType = if (grantType == EmailGrant.GRANT_TYPE_PROFILE) {
                EmailGrant.GRANT_TYPE_PROFILE
            } else {
                EmailGrant.GRANT_TYPE_SUBSCRIPTION
            }

            docRef.set(
                mapOf(
                    "targetEmail" to safeTargetEmail,
                    "grantType" to safeType,
                    "title" to safeTitle,
                    "payload" to safePayload,
                    "createdByUid" to adminUid,
                    "createdByEmail" to adminEmail,
                    "claimed" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteEmailGrant(grantId: String): Result<Unit> {
        val docId = sanitizeFirestoreId(grantId)
        val docRef = db.collection("email_grants").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteEmailGrantAndMaterialized(
        grantId: String,
        targetEmail: String?
    ): Result<Unit> {
        val docId = sanitizeFirestoreId(grantId)
        val docRef = db.collection("email_grants").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.delete().await()
            val normalizedEmail = targetEmail?.trim()?.lowercase().orEmpty()
            if (normalizedEmail.isNotBlank()) {
                val targetUser = findUserByEmail(normalizedEmail)
                if (targetUser != null && targetUser.userId.isNotBlank()) {
                    val safeUid = sanitizeFirestoreId(targetUser.userId)
                    val userRef = db.collection("users").document(safeUid)
                    runCatching {
                        userRef.collection("synced_subscriptions").document("grant_$docId").delete().await()
                    }
                    val profilesSnap = runCatching {
                        userRef.collection("synced_profiles").get(Source.SERVER).await()
                    }.getOrNull()
                    profilesSnap?.documents?.forEach { pDoc ->
                        if (pDoc.id == "grant_$docId" || pDoc.id.startsWith("grant_${docId}_")) {
                            runCatching { pDoc.reference.delete().await() }
                        }
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminCleanupAssociatedGrantForCloudItem(cloudItemId: String) {
        val raw = cloudItemId.trim()
        if (!raw.startsWith("grant_")) return
        val afterPrefix = raw.removePrefix("grant_")
        val baseGrantId = afterPrefix.substringBeforeLast('_', missingDelimiterValue = afterPrefix)
            .ifBlank { afterPrefix }
        if (baseGrantId.isNotBlank()) {
            runCatching { adminDeleteEmailGrant(baseGrantId) }
        }
    }

    suspend fun adminClearAllUserConfigs(
        targetUserId: String,
        targetEmail: String? = null
    ): Result<Int> {
        val safeUserId = sanitizeFirestoreId(targetUserId)
        val userDoc = db.collection("users").document(safeUserId)
        return try {
            requireUserId()
            var deletedCount = 0

            val profileDocs = userDoc.collection("synced_profiles").get(Source.SERVER).await()
            for (doc in profileDocs.documents) {
                doc.reference.delete().await()
                deletedCount++
            }

            val subDocs = userDoc.collection("synced_subscriptions").get(Source.SERVER).await()
            for (doc in subDocs.documents) {
                doc.reference.delete().await()
                deletedCount++
            }

            val resolvedEmail = targetEmail?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
                ?: runCatching { userDoc.get(Source.SERVER).await().getString("email")?.trim()?.lowercase() }.getOrNull()
            if (!resolvedEmail.isNullOrBlank()) {
                val grantsSnap = db.collection("email_grants")
                    .whereEqualTo("targetEmail", resolvedEmail)
                    .get(Source.SERVER)
                    .await()
                for (doc in grantsSnap.documents) {
                    doc.reference.delete().await()
                    deletedCount++
                }
            }
            Result.success(deletedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, userDoc.path)
            Result.failure(e)
        }
    }

    suspend fun claimEmailGrant(grantId: String): Result<Unit> {
        val docId = sanitizeFirestoreId(grantId)
        val docRef = db.collection("email_grants").document(docId)
        val docPath = docRef.path
        return try {
            val uid = requireUserId()
            docRef.update(
                mapOf(
                    "claimed" to true,
                    "claimedByUid" to uid,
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

    suspend fun markSynced(): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "lastSyncedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- Admin Licenses & Multi-Panel Cloud Persistence ---

    fun observeAllLicenses(): Flow<List<com.example.data.license.CloudLicenseRecord>> = flow {
        val path = "licenses"
        emitAll(
            db.collection("licenses")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        com.example.data.license.CloudLicenseRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, shouldLog = auth.currentUser != null)
                    throw error
                }
        )
    }

    suspend fun adminCreateLicense(record: com.example.data.license.CloudLicenseRecord): Result<Unit> {
        val docId = sanitizeFirestoreId(record.code)
        val docRef = db.collection("licenses").document(docId)
        val docPath = docRef.path
        return try {
            val adminUid = requireUserId()
            val adminEmail = (auth.currentUser?.email ?: "").trim().lowercase()
            docRef.set(record.toCreateMap(adminUid, adminEmail)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminSetLicenseRevoked(code: String, revoked: Boolean): Result<Unit> {
        val docId = sanitizeFirestoreId(code)
        val docRef = db.collection("licenses").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.update(
                mapOf(
                    "revoked" to revoked,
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

    suspend fun adminDeleteLicense(code: String): Result<Unit> {
        val docId = sanitizeFirestoreId(code)
        val docRef = db.collection("licenses").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun redeemLicenseByCode(
        code: String,
        deviceId: String
    ): Result<com.example.data.license.CloudLicenseRecord> {
        val docId = sanitizeFirestoreId(code.trim().uppercase())
        val docRef = db.collection("licenses").document(docId)
        val docPath = docRef.path
        return try {
            val uid = requireUserId()
            val updatedRecord = db.runTransaction { tx ->
                val snap = tx.get(docRef)
                if (!snap.exists()) {
                    throw IllegalStateException("کد لایسنس یافت نشد یا حذف شده است")
                }
                val record = snap.toObject(
                    com.example.data.license.CloudLicenseRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: throw IllegalStateException("خطا در خواندن اطلاعات لایسنس")

                if (record.revoked) {
                    throw IllegalStateException("این لایسنس توسط ادمین مسدود (Revoke) شده است")
                }
                if (record.expireAtMs > 0L && System.currentTimeMillis() > record.expireAtMs) {
                    throw IllegalStateException("تاریخ انقضای این لایسنس به پایان رسیده است")
                }
                val devices = record.boundDeviceIds.toMutableList()
                val uids = record.claimedByUids.toMutableList()
                if (!devices.contains(deviceId)) {
                    if (record.maxDevices > 0 && devices.size >= record.maxDevices) {
                        throw IllegalStateException("ظرفیت تعداد دستگاه (${record.maxDevices}) این لایسنس تکمیل شده است")
                    }
                    devices.add(deviceId)
                }
                if (!uids.contains(uid)) {
                    uids.add(uid)
                }
                tx.update(
                    docRef,
                    mapOf(
                        "boundDeviceIds" to devices,
                        "claimedByUids" to uids,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                record.copy(boundDeviceIds = devices, claimedByUids = uids)
            }.await()
            Result.success(updatedRecord)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun redeemLicenseIfExists(code: String, deviceId: String) {
        val docId = sanitizeFirestoreId(code.trim().uppercase())
        runCatching {
            val doc = db.collection("licenses").document(docId).get().await()
            if (doc.exists()) {
                redeemLicenseByCode(code, deviceId)
            }
        }
    }

    suspend fun adminSavePanelConfig(panel: com.example.data.panel.PanelAccountEntity): Result<Unit> {
        val docId = sanitizeFirestoreId(panel.id)
        val docRef = db.collection("admin_panels").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            val payload = mapOf(
                "name" to panel.name.trim().ifBlank { "Panel" }.take(120),
                "panelType" to panel.panelType.take(40),
                "baseUrl" to panel.baseUrl.trim().take(512),
                "webBasePath" to panel.webBasePath.trim().take(128),
                "allowInsecureTls" to panel.allowInsecureTls,
                "authMode" to panel.authMode.take(40),
                "username" to panel.username.trim().take(120),
                "secret" to panel.secret.take(1024),
                "notes" to panel.subscriptionBaseUrl.take(512),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminDeletePanelConfig(panelId: String): Result<Unit> {
        val docId = sanitizeFirestoreId(panelId)
        val docRef = db.collection("admin_panels").document(docId)
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminSaveBotSettings(
        botToken: String,
        adminChatIds: String,
        pollingEnabled: Boolean,
        notifyOnProvision: Boolean
    ): Result<Unit> {
        val docRef = db.collection("admin_settings").document("telegram_bot")
        val docPath = docRef.path
        return try {
            requireUserId()
            docRef.set(
                mapOf(
                    "botToken" to botToken.trim().take(256),
                    "adminChatIds" to adminChatIds.trim().take(512),
                    "autoPollingEnabled" to pollingEnabled,
                    "notifyOnProvision" to notifyOnProvision,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun handleFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        shouldLog: Boolean
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && shouldLog) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    companion object {
        const val PRIMARY_ADMIN_EMAIL = "amireztaheri@gmail.com"
        private val ADMIN_EMAIL_REGEX = Regex("^[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}$")
    }
}
