package com.example.data.repository

import com.example.data.local.OrcaDatabase
import com.example.data.local.ProfileEntity
import com.example.data.parser.ShareLinkParser
import com.example.model.Profile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ProfileRepository(private val database: OrcaDatabase) {

    private val profileDao = database.profileDao()
    private val latencyDao = database.latencyDao()

    fun getAllProfiles(): Flow<List<Profile>> =
        profileDao.getAllProfilesFlow().map { list -> list.map { it.toDomain() } }

    fun getFavoriteProfiles(): Flow<List<Profile>> =
        profileDao.getFavoriteProfilesFlow().map { list -> list.map { it.toDomain() } }

    suspend fun getProfileById(id: String): Profile? =
        profileDao.getProfileById(id)?.toDomain()

    suspend fun insertProfiles(profiles: List<Profile>) {
        profileDao.insertProfiles(profiles.map { ProfileEntity.fromDomain(it) })
    }

    suspend fun insertProfile(profile: Profile) {
        profileDao.insertProfile(ProfileEntity.fromDomain(profile))
    }

    suspend fun updateProfile(profile: Profile) {
        profileDao.updateProfile(ProfileEntity.fromDomain(profile))
    }

    suspend fun toggleFavorite(id: String, isFavorite: Boolean) {
        profileDao.setFavorite(id, isFavorite)
    }

    suspend fun updateLatency(id: String, pingMs: Int, realDelayMs: Int) {
        val now = System.currentTimeMillis()
        profileDao.updateLatency(id, pingMs, realDelayMs, now)
    }

    suspend fun deleteProfile(id: String) {
        profileDao.deleteProfilesByIds(listOf(id))
    }

    suspend fun deleteProfiles(ids: List<String>) {
        profileDao.deleteProfilesByIds(ids)
    }

    suspend fun importFromText(text: String, subscriptionId: String? = null): Int {
        return importAndReturnFromText(text, subscriptionId).size
    }

    suspend fun importAndReturnFromText(text: String, subscriptionId: String? = null): List<Profile> {
        val parsed = ShareLinkParser.parse(text)
        if (parsed.isEmpty()) return emptyList()
        val assigned = if (subscriptionId != null) {
            parsed.map { it.copy(subscriptionId = subscriptionId) }
        } else {
            parsed
        }
        insertProfiles(assigned)
        return assigned
    }

    suspend fun clearAll() {
        profileDao.clearAll()
    }
}
