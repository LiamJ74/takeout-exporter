package com.liam.takeout.app.data

import androidx.room.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

// No secrets in any entity (rule 4).
@Entity(primaryKeys = ["dest", "relPath"])
data class SentEntity(val dest: String, val relPath: String, val sha256: String)

@Entity
data class CampaignEntity(
    @PrimaryKey val id: Int = 0,
    val jobId: String?,
    val userId: String?,
    val partCount: Int,
    val currentPart: Int,
    val pending: Map<String, List<String>>,
)

@Dao
interface SentDao {
    @Upsert fun upsert(e: SentEntity)
    @Query("SELECT sha256 FROM SentEntity WHERE dest = :dest AND relPath = :relPath")
    fun hashFor(dest: String, relPath: String): String?
}

@Dao
interface CampaignDao {
    @Query("SELECT * FROM CampaignEntity WHERE id = 0") fun load(): CampaignEntity?
    @Upsert fun save(e: CampaignEntity)
}

// Pending map stored as JSON text.
class Converters {
    private val ser = MapSerializer(String.serializer(), ListSerializer(String.serializer()))
    @TypeConverter fun fromMap(m: Map<String, List<String>>): String = Json.encodeToString(ser, m)
    @TypeConverter fun toMap(s: String): Map<String, List<String>> = Json.decodeFromString(ser, s)
}

@Database(entities = [SentEntity::class, CampaignEntity::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sentDao(): SentDao
    abstract fun campaignDao(): CampaignDao
}
