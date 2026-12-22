package com.liam.takeout.app.data

import com.liam.takeout.engine.SentStore

class RoomSentStore(private val dao: SentDao) : SentStore {
    override fun sentHash(dest: String, relPath: String): String? = dao.hashFor(dest, relPath)
    override fun recordSent(dest: String, relPath: String, sha256: String) =
        dao.upsert(SentEntity(dest, relPath, sha256))
}

data class CampaignState(
    val jobId: String?,
    val userId: String?,
    val partCount: Int,
    val currentPart: Int,
    val pending: Map<String, List<String>>,
)

fun CampaignState.toEntity() = CampaignEntity(0, jobId, userId, partCount, currentPart, pending)
fun CampaignEntity.toState() = CampaignState(jobId, userId, partCount, currentPart, pending)
