package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.parser.ShareLinkParser
import com.example.data.preferences.OrcaPreferences
import com.example.data.remote.AdminEmailRecord
import com.example.data.remote.CloudProfile
import com.example.data.remote.CloudSubscription
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.EmailGrant
import com.example.data.remote.UserAccount
import com.example.data.repository.ProfileRepository
import com.example.data.repository.SubscriptionRepository
import com.example.model.Profile
import com.example.model.Subscription
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.UUID

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class ProfileReconcilePlan(
    val idsToDeleteLocally: List<String>,
    val profilesToInsertLocally: List<Profile>,
    val updatedKnownIds: Set<String>
)

data class SubscriptionReconcilePlan(
    val idsToDeleteLocally: List<String>,
    val subscriptionsToInsertLocally: List<Subscription>,
    val updatedKnownIds: Set<String>
)

@OptIn(ExperimentalCoroutinesApi::class)
class CloudSyncViewModel(
    private val cloudRepository: CloudSyncRepository,
    private val profileRepository: ProfileRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val currentUserId: String,
    displayName: String,
    private val userEmail: String?,
    private val preferences: OrcaPreferences? = null
) : ViewModel() {

    private val _isAdmin = MutableStateFlow(
        userEmail?.trim()?.lowercase() == CloudSyncRepository.PRIMARY_ADMIN_EMAIL
    )
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    val userAccount: StateFlow<CloudUiState<UserAccount?>> =
        cloudRepository.observeUserAccount(currentUserId)
            .map<UserAccount?, CloudUiState<UserAccount?>> { CloudUiState.Success(it) }
            .catch { error ->
                emit(CloudUiState.Error(unwrapFirestoreErrorMessage(error, "Error observing user account", "Failed to load cloud account")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val cloudProfiles: StateFlow<CloudUiState<List<CloudProfile>>> =
        cloudRepository.observeCloudProfiles(currentUserId)
            .map<List<CloudProfile>, CloudUiState<List<CloudProfile>>> { CloudUiState.Success(it) }
            .catch { error ->
                emit(CloudUiState.Error(unwrapFirestoreErrorMessage(error, "Error observing cloud profiles", "Failed to sync cloud servers")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val cloudSubscriptions: StateFlow<CloudUiState<List<CloudSubscription>>> =
        cloudRepository.observeCloudSubscriptions(currentUserId)
            .map<List<CloudSubscription>, CloudUiState<List<CloudSubscription>>> { CloudUiState.Success(it) }
            .catch { error ->
                emit(CloudUiState.Error(unwrapFirestoreErrorMessage(error, "Error observing cloud subscriptions", "Failed to sync cloud subscriptions")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val adminUsers: StateFlow<CloudUiState<List<UserAccount>>> =
        isAdmin.flatMapLatest { admin ->
            if (!admin) {
                flowOf(CloudUiState.Success(emptyList()))
            } else {
                cloudRepository.observeAllUsers()
                    .map<List<UserAccount>, CloudUiState<List<UserAccount>>> { CloudUiState.Success(it) }
                    .catch { error ->
                        emit(CloudUiState.Error(unwrapFirestoreErrorMessage(error, "Error loading users", "Failed to load user directory")))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = CloudUiState.Loading
        )

    val adminEmailGrants: StateFlow<CloudUiState<List<EmailGrant>>> =
        isAdmin.flatMapLatest { admin ->
            if (!admin) {
                flowOf(CloudUiState.Success(emptyList()))
            } else {
                cloudRepository.observeAllEmailGrants()
                    .map<List<EmailGrant>, CloudUiState<List<EmailGrant>>> { CloudUiState.Success(it) }
                    .catch { error ->
                        emit(CloudUiState.Error(unwrapFirestoreErrorMessage(error, "Error loading email grants", "Failed to load pending grants")))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = CloudUiState.Loading
        )

    val adminEmails: StateFlow<CloudUiState<List<AdminEmailRecord>>> =
        isAdmin.flatMapLatest { admin ->
            if (!admin) {
                flowOf(CloudUiState.Success(emptyList()))
            } else {
                cloudRepository.observeAdminEmails()
                    .map<List<AdminEmailRecord>, CloudUiState<List<AdminEmailRecord>>> { CloudUiState.Success(it) }
                    .catch { error ->
                        emit(CloudUiState.Error(unwrapFirestoreErrorMessage(error, "Error loading admin emails", "Failed to load admin list")))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = CloudUiState.Loading
        )

    private val _selectedAdminTargetUid = MutableStateFlow<String?>(null)
    val selectedAdminTargetUid: StateFlow<String?> = _selectedAdminTargetUid.asStateFlow()

    val adminSelectedUserProfiles: StateFlow<List<CloudProfile>> =
        combine(isAdmin, _selectedAdminTargetUid) { admin, uid ->
            if (admin) uid else null
        }.flatMapLatest { uid ->
            if (uid.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                cloudRepository.observeCloudProfiles(uid).catch { emit(emptyList()) }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val adminSelectedUserSubscriptions: StateFlow<List<CloudSubscription>> =
        combine(isAdmin, _selectedAdminTargetUid) { admin, uid ->
            if (admin) uid else null
        }.flatMapLatest { uid ->
            if (uid.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                cloudRepository.observeCloudSubscriptions(uid).catch { emit(emptyList()) }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    private val _isAdminBusy = MutableStateFlow(false)
    val isAdminBusy: StateFlow<Boolean> = _isAdminBusy.asStateFlow()

    private val _adminStatusMessage = MutableStateFlow<String?>(null)
    val adminStatusMessage: StateFlow<String?> = _adminStatusMessage.asStateFlow()

    private val _adminStatusIsError = MutableStateFlow(false)
    val adminStatusIsError: StateFlow<Boolean> = _adminStatusIsError.asStateFlow()

    private val knownCloudProfileIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val knownCloudSubIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val locallyDeletedProfileIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val locallyDeletedSubIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val recentlyDeletedSubIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val processingGrantIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val trackingReady = CompletableDeferred<Unit>()

    init {
        viewModelScope.launch {
            try {
                if (preferences != null) {
                    knownCloudProfileIds.addAll(preferences.getKnownCloudProfileIds(currentUserId))
                    knownCloudSubIds.addAll(preferences.getKnownCloudSubIds(currentUserId))
                    locallyDeletedProfileIds.addAll(preferences.getDeletedCloudProfileIds(currentUserId))
                    locallyDeletedSubIds.addAll(preferences.getDeletedCloudSubIds(currentUserId))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to hydrate tracking sets", e)
            } finally {
                trackingReady.complete(Unit)
            }
        }

        viewModelScope.launch {
            cloudRepository.ensureUserAccount(displayName, userEmail)
            _isAdmin.value = cloudRepository.checkIsAdmin(userEmail)
        }

        // Reconcile cloud subscription additions AND server-confirmed deletions automatically
        viewModelScope.launch {
            trackingReady.await()
            cloudRepository.observeCloudSubscriptionsWithMeta(currentUserId)
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Auto-merge cloud subscriptions skipped", error)
                }
                .collect { snapshot ->
                    val localSubs = subscriptionRepository.getAllSubscriptions().first()
                    val remoteIds = snapshot.items.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
                    locallyDeletedSubIds.retainAll(remoteIds)
                    persistDeletedSubIds()

                    val plan = computeSubscriptionReconciliation(
                        localSubs = localSubs,
                        remoteSubs = snapshot.items,
                        knownSubIds = knownCloudSubIds.toSet(),
                        locallyDeletedSubIds = locallyDeletedSubIds.toSet(),
                        isServerConfirmed = !snapshot.isFromCache
                    )

                    if (plan.idsToDeleteLocally.isNotEmpty()) {
                        recentlyDeletedSubIds.addAll(plan.idsToDeleteLocally)
                        plan.idsToDeleteLocally.forEach { subId ->
                            subscriptionRepository.deleteSubscription(subId, deleteNodes = true)
                        }
                    }

                    knownCloudSubIds.clear()
                    knownCloudSubIds.addAll(plan.updatedKnownIds)
                    persistKnownSubIds()

                    plan.subscriptionsToInsertLocally.forEach { sub ->
                        subscriptionRepository.insertSubscription(sub)
                        launch(Dispatchers.IO) {
                            subscriptionRepository.syncSubscription(sub.id)
                        }
                    }
                }
        }

        // Reconcile cloud profile additions AND server-confirmed deletions automatically
        viewModelScope.launch {
            trackingReady.await()
            cloudRepository.observeCloudProfilesWithMeta(currentUserId)
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Auto-merge cloud profiles skipped", error)
                }
                .collect { snapshot ->
                    val localProfiles = profileRepository.getAllProfiles().first()
                    val remoteIds = snapshot.items.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
                    locallyDeletedProfileIds.retainAll(remoteIds)
                    persistDeletedProfileIds()

                    val plan = computeProfileReconciliation(
                        localProfiles = localProfiles,
                        remoteProfiles = snapshot.items,
                        knownProfileIds = knownCloudProfileIds.toSet(),
                        locallyDeletedProfileIds = locallyDeletedProfileIds.toSet(),
                        deletedSubIds = (locallyDeletedSubIds + recentlyDeletedSubIds).toSet(),
                        isServerConfirmed = !snapshot.isFromCache
                    )

                    if (plan.idsToDeleteLocally.isNotEmpty()) {
                        profileRepository.deleteProfiles(plan.idsToDeleteLocally)
                    }

                    knownCloudProfileIds.clear()
                    knownCloudProfileIds.addAll(plan.updatedKnownIds)
                    persistKnownProfileIds()

                    if (plan.profilesToInsertLocally.isNotEmpty()) {
                        profileRepository.insertProfiles(plan.profilesToInsertLocally)
                    }
                }
        }

        // Automatically claim pending email grants created before user signed in
        val normalizedEmail = userEmail?.trim()?.lowercase()
        if (!normalizedEmail.isNullOrBlank()) {
            viewModelScope.launch {
                trackingReady.await()
                cloudRepository.observeMyEmailGrants(normalizedEmail)
                    .catch { error ->
                        if (error is CancellationException) throw error
                        Log.w(TAG, "Email grant observer skipped", error)
                    }
                    .collect { grants ->
                        grants.filter { !it.claimed && it.id.isNotBlank() }.forEach { grant ->
                            if (processingGrantIds.add(grant.id)) {
                                claimGrantInternal(grant)
                            }
                        }
                    }
            }
        }
    }

    private suspend fun claimGrantInternal(grant: EmailGrant) {
        try {
            when (grant.grantType) {
                EmailGrant.GRANT_TYPE_SUBSCRIPTION -> {
                    val subId = "grant_${grant.id}"
                    val sub = Subscription(
                        id = subId,
                        name = grant.title.ifBlank { "Assigned Subscription" },
                        url = grant.payload.trim(),
                        isEnabled = true,
                        isAutoUpdate = true
                    )
                    locallyDeletedSubIds.remove(subId)
                    knownCloudSubIds.add(subId)
                    persistDeletedSubIds()
                    persistKnownSubIds()
                    subscriptionRepository.insertSubscription(sub)
                    cloudRepository.upsertSubscription(sub)
                    cloudRepository.claimEmailGrant(grant.id)
                    viewModelScope.launch(Dispatchers.IO) {
                        subscriptionRepository.syncSubscription(sub.id)
                    }
                }
                else -> {
                    val parsed = ShareLinkParser.parse(grant.payload)
                    if (parsed.isNotEmpty()) {
                        val prepared = parsed.mapIndexed { index, profile ->
                            val deterministicId = "grant_${grant.id}_$index"
                            val resolvedName = if (parsed.size == 1 && grant.title.isNotBlank()) {
                                grant.title.trim()
                            } else {
                                profile.name
                            }
                            profile.copy(id = deterministicId, name = resolvedName)
                        }
                        prepared.forEach {
                            locallyDeletedProfileIds.remove(it.id)
                            knownCloudProfileIds.add(it.id)
                        }
                        persistDeletedProfileIds()
                        persistKnownProfileIds()
                        profileRepository.insertProfiles(prepared)
                        prepared.forEach { cloudRepository.upsertProfile(it) }
                        cloudRepository.claimEmailGrant(grant.id)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            processingGrantIds.remove(grant.id)
            Log.w(TAG, "Failed to claim email grant ${grant.id}", e)
        }
    }

    fun syncBidirectional(isPersian: Boolean) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _syncMessage.value = null
            try {
                trackingReady.await()

                // Step 1: Flush pending local deletions to cloud so they don't resurrect from server
                val pendingDeletedProfiles = locallyDeletedProfileIds.toList()
                pendingDeletedProfiles.forEach { delId ->
                    if (cloudRepository.deleteCloudProfile(delId).isSuccess) {
                        locallyDeletedProfileIds.remove(delId)
                        knownCloudProfileIds.remove(delId)
                    }
                }
                val pendingDeletedSubs = locallyDeletedSubIds.toList()
                pendingDeletedSubs.forEach { delSubId ->
                    if (cloudRepository.deleteCloudSubscription(delSubId).isSuccess) {
                        locallyDeletedSubIds.remove(delSubId)
                        knownCloudSubIds.remove(delSubId)
                        recentlyDeletedSubIds.add(delSubId)
                    }
                }
                persistDeletedProfileIds()
                persistDeletedSubIds()

                // Step 2: Query authoritative live Firestore SERVER lists (never trust offline cache for deletions)
                val remoteSubsRes = cloudRepository.fetchCloudSubscriptionsServerFirst(currentUserId)
                val remoteProfilesRes = cloudRepository.fetchCloudProfilesServerFirst(currentUserId)

                val isServerConfirmed = remoteSubsRes.isSuccess && remoteProfilesRes.isSuccess
                val remoteSubs = remoteSubsRes.getOrElse {
                    (cloudSubscriptions.value as? CloudUiState.Success)?.data ?: emptyList()
                }
                val remoteProfiles = remoteProfilesRes.getOrElse {
                    (cloudProfiles.value as? CloudUiState.Success)?.data ?: emptyList()
                }

                // Step 3: Reconcile server deletions FIRST so deleted assigned servers NEVER re-upload
                var removedCount = 0
                val currentLocalSubs = subscriptionRepository.getAllSubscriptions().first()
                val subPlan = computeSubscriptionReconciliation(
                    localSubs = currentLocalSubs,
                    remoteSubs = remoteSubs,
                    knownSubIds = knownCloudSubIds.toSet(),
                    locallyDeletedSubIds = locallyDeletedSubIds.toSet(),
                    isServerConfirmed = isServerConfirmed
                )
                if (subPlan.idsToDeleteLocally.isNotEmpty()) {
                    recentlyDeletedSubIds.addAll(subPlan.idsToDeleteLocally)
                    subPlan.idsToDeleteLocally.forEach { subId ->
                        subscriptionRepository.deleteSubscription(subId, deleteNodes = true)
                    }
                    removedCount += subPlan.idsToDeleteLocally.size
                }
                knownCloudSubIds.clear()
                knownCloudSubIds.addAll(subPlan.updatedKnownIds)

                val localProfilesAfterSubClean = profileRepository.getAllProfiles().first()
                val profilePlan = computeProfileReconciliation(
                    localProfiles = localProfilesAfterSubClean,
                    remoteProfiles = remoteProfiles,
                    knownProfileIds = knownCloudProfileIds.toSet(),
                    locallyDeletedProfileIds = locallyDeletedProfileIds.toSet(),
                    deletedSubIds = (locallyDeletedSubIds + recentlyDeletedSubIds).toSet(),
                    isServerConfirmed = isServerConfirmed
                )
                if (profilePlan.idsToDeleteLocally.isNotEmpty()) {
                    profileRepository.deleteProfiles(profilePlan.idsToDeleteLocally)
                    removedCount += profilePlan.idsToDeleteLocally.size
                }
                knownCloudProfileIds.clear()
                knownCloudProfileIds.addAll(profilePlan.updatedKnownIds)

                // Step 4: Upload only genuine user-owned local profiles/subs not marked deleted
                val survivingLocalProfiles = profileRepository.getAllProfiles().first()
                    .filter { it.id !in locallyDeletedProfileIds }
                val survivingLocalSubs = subscriptionRepository.getAllSubscriptions().first()
                    .filter { it.id !in locallyDeletedSubIds }

                var pushedCount = 0
                survivingLocalProfiles.forEach { local ->
                    if (cloudRepository.upsertProfile(local).isSuccess) {
                        pushedCount++
                        knownCloudProfileIds.add(local.id)
                    }
                }
                survivingLocalSubs.forEach { sub ->
                    if (cloudRepository.upsertSubscription(sub).isSuccess) {
                        knownCloudSubIds.add(sub.id)
                    }
                }

                // Step 5: Pull newly added cloud profiles & subscriptions locally
                if (profilePlan.profilesToInsertLocally.isNotEmpty()) {
                    profileRepository.insertProfiles(profilePlan.profilesToInsertLocally)
                    profilePlan.profilesToInsertLocally.forEach { knownCloudProfileIds.add(it.id) }
                }
                subPlan.subscriptionsToInsertLocally.forEach { sub ->
                    knownCloudSubIds.add(sub.id)
                    subscriptionRepository.insertSubscription(sub)
                    launch(Dispatchers.IO) { subscriptionRepository.syncSubscription(sub.id) }
                }

                persistKnownProfileIds()
                persistKnownSubIds()
                cloudRepository.markSynced()

                val pulledCount = profilePlan.profilesToInsertLocally.size
                _syncMessage.value = if (isPersian) {
                    buildString {
                        append("همگام‌سازی انجام شد: $pushedCount ارسال • $pulledCount دریافت")
                        if (removedCount > 0) append(" • $removedCount سرور حذف‌شده پاک شد")
                    }
                } else {
                    buildString {
                        append("Synced: $pushedCount uploaded, $pulledCount pulled")
                        if (removedCount > 0) append(", $removedCount removed")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Cloud sync failed", e)
                _syncMessage.value = e.localizedMessage ?: "Sync failed"
            } finally {
                _isSyncing.value = false
            }
        }
    }

    /**
     * Replaces all local profiles and subscriptions with the authoritative Firestore server state.
     * Useful when migrating from older versions or cleanly mirroring admin wipes without uploading local cache.
     */
    fun resetLocalToCloud(isPersian: Boolean) {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            _syncMessage.value = null
            try {
                trackingReady.await()
                val remoteSubs = cloudRepository.fetchCloudSubscriptionsServerFirst(currentUserId).getOrThrow()
                val remoteProfiles = cloudRepository.fetchCloudProfilesServerFirst(currentUserId).getOrThrow()

                val localSubs = subscriptionRepository.getAllSubscriptions().first()
                localSubs.forEach { subscriptionRepository.deleteSubscription(it.id, deleteNodes = true) }
                profileRepository.clearAll()

                locallyDeletedProfileIds.clear()
                locallyDeletedSubIds.clear()
                recentlyDeletedSubIds.clear()

                val domainProfiles = remoteProfiles.filter { it.id.isNotBlank() }.map { it.toDomainProfile() }
                if (domainProfiles.isNotEmpty()) {
                    profileRepository.insertProfiles(domainProfiles)
                }
                knownCloudProfileIds.clear()
                knownCloudProfileIds.addAll(domainProfiles.map { it.id })

                val domainSubs = remoteSubs.filter { it.id.isNotBlank() }.map { it.toDomainSubscription() }
                knownCloudSubIds.clear()
                knownCloudSubIds.addAll(domainSubs.map { it.id })
                domainSubs.forEach { sub ->
                    subscriptionRepository.insertSubscription(sub)
                    launch(Dispatchers.IO) { subscriptionRepository.syncSubscription(sub.id) }
                }

                persistDeletedProfileIds()
                persistDeletedSubIds()
                persistKnownProfileIds()
                persistKnownSubIds()
                cloudRepository.markSynced()

                _syncMessage.value = if (isPersian) {
                    "لیست محلی با ابر جایگزین شد: ${domainProfiles.size} سرور و ${domainSubs.size} اشتراک"
                } else {
                    "Replaced local cache from cloud: ${domainProfiles.size} server(s), ${domainSubs.size} subscription(s)"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Reset local to cloud failed", e)
                _syncMessage.value = e.localizedMessage ?: "Reset failed"
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun backupProfile(profile: Profile) {
        locallyDeletedProfileIds.remove(profile.id)
        knownCloudProfileIds.add(profile.id)
        viewModelScope.launch {
            persistDeletedProfileIds()
            persistKnownProfileIds()
            cloudRepository.upsertProfile(profile)
        }
    }

    fun backupProfiles(profiles: List<Profile>) {
        if (profiles.isEmpty()) return
        profiles.forEach {
            locallyDeletedProfileIds.remove(it.id)
            knownCloudProfileIds.add(it.id)
        }
        viewModelScope.launch {
            persistDeletedProfileIds()
            persistKnownProfileIds()
            profiles.forEach { cloudRepository.upsertProfile(it) }
        }
    }

    fun removeCloudProfile(profileId: String) {
        locallyDeletedProfileIds.add(profileId)
        knownCloudProfileIds.remove(profileId)
        viewModelScope.launch {
            persistDeletedProfileIds()
            persistKnownProfileIds()
            if (cloudRepository.deleteCloudProfile(profileId).isSuccess) {
                locallyDeletedProfileIds.remove(profileId)
                persistDeletedProfileIds()
            }
        }
    }

    fun removeCloudProfiles(profileIds: List<String>) {
        if (profileIds.isEmpty()) return
        locallyDeletedProfileIds.addAll(profileIds)
        knownCloudProfileIds.removeAll(profileIds.toSet())
        viewModelScope.launch {
            persistDeletedProfileIds()
            persistKnownProfileIds()
            profileIds.forEach { id ->
                if (cloudRepository.deleteCloudProfile(id).isSuccess) {
                    locallyDeletedProfileIds.remove(id)
                }
            }
            persistDeletedProfileIds()
        }
    }

    fun backupSubscription(subscription: Subscription) {
        locallyDeletedSubIds.remove(subscription.id)
        recentlyDeletedSubIds.remove(subscription.id)
        knownCloudSubIds.add(subscription.id)
        viewModelScope.launch {
            persistDeletedSubIds()
            persistKnownSubIds()
            cloudRepository.upsertSubscription(subscription)
        }
    }

    fun removeCloudSubscription(subscriptionId: String) {
        locallyDeletedSubIds.add(subscriptionId)
        recentlyDeletedSubIds.add(subscriptionId)
        knownCloudSubIds.remove(subscriptionId)
        viewModelScope.launch {
            persistDeletedSubIds()
            persistKnownSubIds()
            if (cloudRepository.deleteCloudSubscription(subscriptionId).isSuccess) {
                locallyDeletedSubIds.remove(subscriptionId)
                persistDeletedSubIds()
            }
        }
    }

    private suspend fun persistKnownProfileIds() {
        preferences?.setKnownCloudProfileIds(currentUserId, knownCloudProfileIds.toSet())
    }

    private suspend fun persistKnownSubIds() {
        preferences?.setKnownCloudSubIds(currentUserId, knownCloudSubIds.toSet())
    }

    private suspend fun persistDeletedProfileIds() {
        preferences?.setDeletedCloudProfileIds(currentUserId, locallyDeletedProfileIds.toSet())
    }

    private suspend fun persistDeletedSubIds() {
        preferences?.setDeletedCloudSubIds(currentUserId, locallyDeletedSubIds.toSet())
    }

    // --- Admin Controls ---

    fun selectAdminTargetUser(uid: String?) {
        _selectedAdminTargetUid.value = uid
    }

    fun assignToUserByEmail(
        targetEmail: String,
        isSubscription: Boolean,
        title: String,
        rawInput: String,
        isPersian: Boolean
    ) {
        if (_isAdminBusy.value) return
        val normalizedEmail = targetEmail.trim().lowercase()
        val trimmedInput = rawInput.trim()

        if (!normalizedEmail.contains("@") || !normalizedEmail.contains(".")) {
            _adminStatusIsError.value = true
            _adminStatusMessage.value = if (isPersian) {
                "لطفاً ایمیل گوگل معتبر کاربر را وارد کنید."
            } else {
                "Please enter a valid user Google email address."
            }
            return
        }

        if (trimmedInput.isEmpty()) {
            _adminStatusIsError.value = true
            _adminStatusMessage.value = if (isPersian) {
                "لینک اشتراک یا کانفیگ سرور نمی‌تواند خالی باشد."
            } else {
                "Subscription URL or server config cannot be empty."
            }
            return
        }

        if (isSubscription && !trimmedInput.startsWith("http://", ignoreCase = true) &&
            !trimmedInput.startsWith("https://", ignoreCase = true)
        ) {
            _adminStatusIsError.value = true
            _adminStatusMessage.value = if (isPersian) {
                "لینک اشتراک باید با http:// یا https:// شروع شود."
            } else {
                "Subscription URL must start with http:// or https://."
            }
            return
        }

        val parsedProfiles = if (!isSubscription) ShareLinkParser.parse(trimmedInput) else emptyList()
        if (!isSubscription && parsedProfiles.isEmpty()) {
            _adminStatusIsError.value = true
            _adminStatusMessage.value = if (isPersian) {
                "هیچ کانفیگ معتبری (vless, vmess, trojan, ss, ...) شناسایی نشد."
            } else {
                "No valid server config (vless://, vmess://, trojan://, ss://) detected."
            }
            return
        }

        viewModelScope.launch {
            _isAdminBusy.value = true
            _adminStatusMessage.value = null
            _adminStatusIsError.value = false
            try {
                val cachedUsers = (adminUsers.value as? CloudUiState.Success)?.data ?: emptyList()
                val existingUser = cachedUsers.firstOrNull {
                    it.email?.trim()?.lowercase() == normalizedEmail
                } ?: cloudRepository.findUserByEmail(normalizedEmail)

                if (existingUser != null && existingUser.userId.isNotBlank()) {
                    _selectedAdminTargetUid.value = existingUser.userId
                    if (isSubscription) {
                        val sub = Subscription(
                            id = "adm_${UUID.randomUUID()}",
                            name = title.trim().ifBlank { "OrcaNet Subscription" },
                            url = trimmedInput,
                            isEnabled = true,
                            isAutoUpdate = true
                        )
                        val result = cloudRepository.adminAssignSubscriptionToUser(existingUser.userId, sub)
                        if (result.isSuccess) {
                            _adminStatusMessage.value = if (isPersian) {
                                "اشتراک «${sub.name}» مستقیماً به حساب $normalizedEmail اضافه شد."
                            } else {
                                "Subscription '${sub.name}' assigned directly to $normalizedEmail."
                            }
                        } else {
                            _adminStatusIsError.value = true
                            _adminStatusMessage.value = result.exceptionOrNull()?.localizedMessage ?: "Assign failed"
                        }
                    } else {
                        val prepared = parsedProfiles.map { profile ->
                            val resolvedName = if (parsedProfiles.size == 1 && title.isNotBlank()) {
                                title.trim()
                            } else {
                                profile.name
                            }
                            profile.copy(id = "adm_${UUID.randomUUID()}", name = resolvedName)
                        }
                        var okCount = 0
                        var lastError: Throwable? = null
                        prepared.forEach { profile ->
                            val res = cloudRepository.adminAssignProfileToUser(existingUser.userId, profile)
                            if (res.isSuccess) okCount++ else lastError = res.exceptionOrNull()
                        }
                        if (okCount > 0) {
                            _adminStatusMessage.value = if (isPersian) {
                                "$okCount سرور مستقیماً به حساب $normalizedEmail ارسال و فعال شد."
                            } else {
                                "$okCount server(s) pushed directly to $normalizedEmail."
                            }
                        } else {
                            _adminStatusIsError.value = true
                            _adminStatusMessage.value = lastError?.localizedMessage ?: "Assign failed"
                        }
                    }
                } else {
                    val grantType = if (isSubscription) {
                        EmailGrant.GRANT_TYPE_SUBSCRIPTION
                    } else {
                        EmailGrant.GRANT_TYPE_PROFILE
                    }
                    val resolvedTitle = title.trim().ifBlank {
                        if (isSubscription) {
                            "OrcaNet Subscription"
                        } else if (parsedProfiles.size == 1) {
                            parsedProfiles.first().name
                        } else {
                            "${parsedProfiles.size} Servers"
                        }
                    }
                    val res = cloudRepository.adminCreateEmailGrant(
                        targetEmail = normalizedEmail,
                        grantType = grantType,
                        title = resolvedTitle,
                        payload = trimmedInput
                    )
                    if (res.isSuccess) {
                        _adminStatusMessage.value = if (isPersian) {
                            "کاربر با ایمیل $normalizedEmail هنوز وارد نشده؛ دسترسی ذخیره شد و به محض ورود با گوگل خودکار به لیستش اضافه می‌شود."
                        } else {
                            "$normalizedEmail has not signed in yet; grant queued and will auto-apply upon Google Sign-In."
                        }
                    } else {
                        _adminStatusIsError.value = true
                        _adminStatusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to create grant"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _adminStatusIsError.value = true
                _adminStatusMessage.value = e.localizedMessage ?: "Operation failed"
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun deleteAdminUserProfile(targetUid: String, profileId: String, isPersian: Boolean = true) {
        viewModelScope.launch {
            _isAdminBusy.value = true
            try {
                val res = cloudRepository.adminDeleteUserProfile(targetUid, profileId)
                cloudRepository.adminCleanupAssociatedGrantForCloudItem(profileId)
                if (res.isSuccess) {
                    _adminStatusIsError.value = false
                    _adminStatusMessage.value = if (isPersian) {
                        "سرور اختصاصی از حساب کاربر حذف شد."
                    } else {
                        "Assigned server deleted from user account."
                    }
                } else {
                    _adminStatusIsError.value = true
                    _adminStatusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Delete failed"
                }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun deleteAdminUserSubscription(targetUid: String, subscriptionId: String, isPersian: Boolean = true) {
        viewModelScope.launch {
            _isAdminBusy.value = true
            try {
                val res = cloudRepository.adminDeleteUserSubscription(targetUid, subscriptionId)
                cloudRepository.adminCleanupAssociatedGrantForCloudItem(subscriptionId)
                // Clean up any synced child cloud profiles tied to this subscriptionId
                cloudRepository.fetchCloudProfilesServerFirst(targetUid).getOrNull()
                    ?.filter { it.subscriptionId == subscriptionId }
                    ?.forEach { cloudRepository.adminDeleteUserProfile(targetUid, it.id) }
                if (res.isSuccess) {
                    _adminStatusIsError.value = false
                    _adminStatusMessage.value = if (isPersian) {
                        "اشتراک و سرورهای وابسته از حساب کاربر حذف شدند."
                    } else {
                        "Subscription and child servers deleted from user account."
                    }
                } else {
                    _adminStatusIsError.value = true
                    _adminStatusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Delete failed"
                }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun clearAllAdminUserConfigs(targetUid: String, targetEmail: String?, isPersian: Boolean) {
        if (_isAdminBusy.value) return
        viewModelScope.launch {
            _isAdminBusy.value = true
            _adminStatusMessage.value = null
            _adminStatusIsError.value = false
            try {
                val res = cloudRepository.adminClearAllUserConfigs(targetUid, targetEmail)
                if (res.isSuccess) {
                    val count = res.getOrDefault(0)
                    _adminStatusIsError.value = false
                    _adminStatusMessage.value = if (isPersian) {
                        "تمام سرورها، اشتراک‌ها و حواله‌های حساب ($count مورد) با موفقیت پاکسازی شدند و با سینک کاربر دیگر برنمی‌گردند."
                    } else {
                        "Cleared $count assigned item(s) from user account; they will not restore on sync."
                    }
                } else {
                    _adminStatusIsError.value = true
                    _adminStatusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Clear failed"
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun deleteAdminEmailGrant(grantId: String, targetEmail: String? = null, isPersian: Boolean = true) {
        viewModelScope.launch {
            _isAdminBusy.value = true
            try {
                val res = cloudRepository.adminDeleteEmailGrantAndMaterialized(grantId, targetEmail)
                if (res.isSuccess) {
                    _adminStatusIsError.value = false
                    _adminStatusMessage.value = if (isPersian) {
                        "دسترسی ایمیل و سرورهای متصل به آن حذف شد."
                    } else {
                        "Email grant and linked configs deleted."
                    }
                } else {
                    _adminStatusIsError.value = true
                    _adminStatusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Delete failed"
                }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun addAdminEmail(targetEmail: String, isPersian: Boolean) {
        val normalized = targetEmail.trim().lowercase()
        if (normalized.isBlank() || !normalized.contains("@") || !normalized.contains(".")) {
            _adminStatusIsError.value = true
            _adminStatusMessage.value = if (isPersian) {
                "لطفاً یک آدرس جیمیل معتبر وارد کنید."
            } else {
                "Please enter a valid Google email address."
            }
            return
        }
        viewModelScope.launch {
            _isAdminBusy.value = true
            _adminStatusMessage.value = null
            _adminStatusIsError.value = false
            try {
                val res = cloudRepository.adminAddAdminEmail(normalized)
                if (res.isSuccess) {
                    _adminStatusMessage.value = if (isPersian) {
                        "جیمیل «$normalized» به عنوان ادمین اضافه شد."
                    } else {
                        "Admin access granted to $normalized."
                    }
                } else {
                    _adminStatusIsError.value = true
                    _adminStatusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to add admin"
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun removeAdminEmail(targetEmail: String, isPersian: Boolean) {
        val normalized = targetEmail.trim().lowercase()
        viewModelScope.launch {
            _isAdminBusy.value = true
            try {
                val res = cloudRepository.adminRemoveAdminEmail(normalized)
                if (res.isSuccess) {
                    _adminStatusIsError.value = false
                    _adminStatusMessage.value = if (isPersian) {
                        "دسترسی ادمین «$normalized» حذف شد."
                    } else {
                        "Removed admin access for $normalized."
                    }
                } else {
                    _adminStatusIsError.value = true
                    _adminStatusMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to remove admin"
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun clearAdminStatus() {
        _adminStatusMessage.value = null
        _adminStatusIsError.value = false
    }

    fun clearSyncMessage() {
        _syncMessage.value = null
    }

    private fun unwrapFirestoreErrorMessage(
        error: Throwable,
        logMessage: String,
        fallbackMessage: String
    ): String {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, logMessage, rootError)
        return rootError.localizedMessage ?: fallbackMessage
    }

    companion object {
        private const val TAG = "CloudSyncVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L

        internal fun computeProfileReconciliation(
            localProfiles: List<Profile>,
            remoteProfiles: List<CloudProfile>,
            knownProfileIds: Set<String>,
            locallyDeletedProfileIds: Set<String>,
            deletedSubIds: Set<String>,
            isServerConfirmed: Boolean
        ): ProfileReconcilePlan {
            val remoteIds = remoteProfiles.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
            val combinedKnown = knownProfileIds + remoteIds

            val idsToDelete = if (isServerConfirmed) {
                localProfiles.filter { p ->
                    val missingOnServer = p.id !in remoteIds
                    val trackedInCloud = p.id in combinedKnown ||
                        p.id.startsWith("grant_") ||
                        p.id.startsWith("adm_")
                    val belongsToDeletedSub = p.subscriptionId != null && p.subscriptionId in deletedSubIds
                    (missingOnServer && trackedInCloud) || belongsToDeletedSub
                }.map { it.id }
            } else {
                emptyList()
            }

            val updatedKnown = if (isServerConfirmed) {
                (combinedKnown - idsToDelete.toSet())
            } else {
                combinedKnown
            }

            val currentLocalIds = localProfiles.map { it.id }.toSet()
            val toInsert = remoteProfiles
                .filter {
                    it.id.isNotBlank() &&
                        it.id !in currentLocalIds &&
                        it.id !in locallyDeletedProfileIds
                }
                .map { it.toDomainProfile() }

            return ProfileReconcilePlan(
                idsToDeleteLocally = idsToDelete,
                profilesToInsertLocally = toInsert,
                updatedKnownIds = updatedKnown
            )
        }

        internal fun computeSubscriptionReconciliation(
            localSubs: List<Subscription>,
            remoteSubs: List<CloudSubscription>,
            knownSubIds: Set<String>,
            locallyDeletedSubIds: Set<String>,
            isServerConfirmed: Boolean
        ): SubscriptionReconcilePlan {
            val remoteIds = remoteSubs.mapNotNull { it.id.takeIf(String::isNotBlank) }.toSet()
            val combinedKnown = knownSubIds + remoteIds

            val idsToDelete = if (isServerConfirmed) {
                localSubs.filter { sub ->
                    sub.id !in remoteIds && (
                        sub.id in combinedKnown ||
                            sub.id.startsWith("grant_") ||
                            sub.id.startsWith("adm_")
                        )
                }.map { it.id }
            } else {
                emptyList()
            }

            val updatedKnown = if (isServerConfirmed) {
                (combinedKnown - idsToDelete.toSet())
            } else {
                combinedKnown
            }

            val currentLocalIds = localSubs.map { it.id }.toSet()
            val toInsert = remoteSubs
                .filter {
                    it.id.isNotBlank() &&
                        it.id !in currentLocalIds &&
                        it.id !in locallyDeletedSubIds
                }
                .map { it.toDomainSubscription() }

            return SubscriptionReconcilePlan(
                idsToDeleteLocally = idsToDelete,
                subscriptionsToInsertLocally = toInsert,
                updatedKnownIds = updatedKnown
            )
        }
    }
}
