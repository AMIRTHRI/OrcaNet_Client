package com.example.data.repository

import com.example.data.local.OrcaDatabase
import com.example.data.local.SubscriptionEntity
import com.example.data.subscription.SubscriptionSyncManager
import com.example.data.subscription.SubscriptionSyncResult
import com.example.model.Subscription
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class SubscriptionRepository(private val database: OrcaDatabase) {

    private val subscriptionDao = database.subscriptionDao()
    private val profileDao = database.profileDao()
    private val syncManager = SubscriptionSyncManager(database)

    fun getAllSubscriptions(): Flow<List<Subscription>> =
        subscriptionDao.getAllSubscriptionsFlow().map { list -> list.map { it.toDomain() } }

    suspend fun getSubscriptionById(id: String): Subscription? =
        subscriptionDao.getSubscriptionById(id)?.toDomain()

    suspend fun insertSubscription(subscription: Subscription) {
        subscriptionDao.insertSubscription(SubscriptionEntity.fromDomain(subscription))
    }

    suspend fun updateSubscription(subscription: Subscription) {
        subscriptionDao.updateSubscription(SubscriptionEntity.fromDomain(subscription))
    }

    suspend fun deleteSubscription(id: String, deleteNodes: Boolean = true) {
        if (deleteNodes) {
            profileDao.deleteProfilesBySubscription(id)
        }
        subscriptionDao.deleteSubscriptionById(id)
    }

    suspend fun syncSubscription(id: String, pruneDeadNodes: Boolean = false): SubscriptionSyncResult {
        return syncManager.sync(id, pruneDeadNodes = pruneDeadNodes)
    }

    suspend fun syncAll(
        pruneDeadNodes: Boolean = false,
        maxConcurrency: Int = 3,
        onSubCompleted: suspend (String, SubscriptionSyncResult) -> Unit = { _, _ -> }
    ): List<SubscriptionSyncResult> {
        val allSubs = subscriptionDao.getAllSubscriptions()
        return syncManager.syncAllConcurrently(
            subscriptionIds = allSubs.map { it.id },
            maxConcurrency = maxConcurrency,
            pruneDeadNodes = pruneDeadNodes,
            onCompleted = onSubCompleted
        )
    }
}
