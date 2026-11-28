package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.license.IssuedLicenseEntity
import com.example.data.panel.PanelAccountEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY isFavorite DESC, sortOrder ASC, createdAt DESC")
    fun getAllProfilesFlow(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY isFavorite DESC, sortOrder ASC, createdAt DESC")
    suspend fun getAllProfiles(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: String): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE subscriptionId = :subId")
    suspend fun getProfilesBySubscription(subId: String): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE isFavorite = 1")
    fun getFavoriteProfilesFlow(): Flow<List<ProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfiles(profiles: List<ProfileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: ProfileEntity)

    @Update
    suspend fun updateProfile(profile: ProfileEntity)

    @Query("UPDATE profiles SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE profiles SET pingMs = :pingMs, realDelayMs = :realDelayMs, lastTestTime = :testTime WHERE id = :id")
    suspend fun updateLatency(id: String, pingMs: Int, realDelayMs: Int, testTime: Long)

    @Delete
    suspend fun deleteProfile(profile: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id IN (:ids)")
    suspend fun deleteProfilesByIds(ids: List<String>)

    @Query("DELETE FROM profiles WHERE subscriptionId = :subId")
    suspend fun deleteProfilesBySubscription(subId: String)

    @Query("DELETE FROM profiles")
    suspend fun clearAll()
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY lastUpdated DESC")
    fun getAllSubscriptionsFlow(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions ORDER BY lastUpdated DESC")
    suspend fun getAllSubscriptions(): List<SubscriptionEntity>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun getSubscriptionById(id: String): SubscriptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubscription(sub: SubscriptionEntity)

    @Update
    suspend fun updateSubscription(sub: SubscriptionEntity)

    @Delete
    suspend fun deleteSubscription(sub: SubscriptionEntity)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteSubscriptionById(id: String)
}

@Dao
interface LatencyDao {
    @Query("SELECT * FROM latency_records WHERE profileId = :profileId ORDER BY timestamp DESC LIMIT 20")
    fun getRecentLatencyRecords(profileId: String): Flow<List<LatencyRecordEntity>>

    @Insert
    suspend fun insertRecord(record: LatencyRecordEntity)

    @Query("DELETE FROM latency_records WHERE profileId = :profileId")
    suspend fun clearRecordsForProfile(profileId: String)
}

@Dao
interface PanelAccountDao {
    @Query("SELECT * FROM panel_accounts ORDER BY name ASC")
    fun getAllPanelsFlow(): Flow<List<PanelAccountEntity>>

    @Query("SELECT * FROM panel_accounts ORDER BY name ASC")
    suspend fun getAllPanels(): List<PanelAccountEntity>

    @Query("SELECT * FROM panel_accounts WHERE id = :id LIMIT 1")
    suspend fun getPanelById(id: String): PanelAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPanel(panel: PanelAccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPanels(panels: List<PanelAccountEntity>)

    @Query("DELETE FROM panel_accounts WHERE id = :id")
    suspend fun deletePanelById(id: String)
}

@Dao
interface IssuedLicenseDao {
    @Query("SELECT * FROM issued_licenses ORDER BY createdAtMs DESC")
    fun getAllLicensesFlow(): Flow<List<IssuedLicenseEntity>>

    @Query("SELECT * FROM issued_licenses ORDER BY createdAtMs DESC")
    suspend fun getAllLicenses(): List<IssuedLicenseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLicense(license: IssuedLicenseEntity)

    @Query("UPDATE issued_licenses SET revoked = :revoked WHERE code = :code")
    suspend fun setRevoked(code: String, revoked: Boolean)

    @Query("DELETE FROM issued_licenses WHERE code = :code")
    suspend fun deleteLicenseByCode(code: String)
}

