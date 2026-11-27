package com.geoproof.pro.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Insert
    suspend fun insert(item: MediaEntity): Long

    @Update
    suspend fun update(item: MediaEntity)

    @Delete
    suspend fun delete(item: MediaEntity)

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun get(id: Long): MediaEntity?

    @Query("SELECT * FROM media WHERE id IN (:ids)")
    suspend fun getAll(ids: List<Long>): List<MediaEntity>

    @Query("SELECT * FROM media WHERE id = :id")
    fun observe(id: Long): Flow<MediaEntity?>

    @Query("SELECT * FROM media WHERE deletedAt IS NULL AND hidden = 0 ORDER BY createdAt DESC")
    fun observeActive(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeBin(): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media WHERE deletedAt IS NOT NULL AND deletedAt < :before")
    suspend fun binOlderThan(before: Long): List<MediaEntity>

    @Query("SELECT * FROM media WHERE deletedAt IS NULL AND hidden = 0 ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<MediaEntity>>

    @Query("SELECT * FROM media")
    suspend fun everything(): List<MediaEntity>

    @Query("SELECT displayName FROM media")
    suspend fun allNames(): List<String>

    @Query("UPDATE media SET deletedAt = :time WHERE id IN (:ids)")
    suspend fun moveToBin(ids: List<Long>, time: Long)

    @Query("UPDATE media SET deletedAt = NULL WHERE id IN (:ids)")
    suspend fun restore(ids: List<Long>)

    @Query("UPDATE media SET projectId = :projectId WHERE id IN (:ids)")
    suspend fun assignProject(ids: List<Long>, projectId: Long?)

    @Query("UPDATE media SET favorite = :fav WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean)

    @Query("SELECT COUNT(*) FROM media WHERE deletedAt IS NULL AND hidden = 0")
    suspend fun countActive(): Int
}

@Dao
interface ProjectDao {
    @Insert
    suspend fun insert(p: ProjectEntity): Long

    @Update
    suspend fun update(p: ProjectEntity)

    @Delete
    suspend fun delete(p: ProjectEntity)

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun get(id: Long): ProjectEntity?

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observe(id: Long): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects")
    suspend fun all(): List<ProjectEntity>

    @Query(
        """SELECT p.id, p.name, p.code, p.clientName, p.organization, p.location, p.logoPath, p.createdAt,
           (SELECT COUNT(*) FROM media m WHERE m.projectId = p.id AND m.deletedAt IS NULL AND m.hidden = 0) AS itemCount
           FROM projects p ORDER BY p.updatedAt DESC"""
    )
    fun observeWithCounts(): Flow<List<ProjectWithCount>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ProjectEntity>)
}

@Dao
interface StampTemplateDao {
    @Insert
    suspend fun insert(t: StampTemplateEntity): Long

    @Update
    suspend fun update(t: StampTemplateEntity)

    @Delete
    suspend fun delete(t: StampTemplateEntity)

    @Query("SELECT * FROM stamp_templates WHERE id = :id")
    suspend fun get(id: Long): StampTemplateEntity?

    @Query("SELECT * FROM stamp_templates ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<StampTemplateEntity>>

    @Query("SELECT * FROM stamp_templates")
    suspend fun all(): List<StampTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<StampTemplateEntity>)
}

@Dao
interface FrameAssetDao {
    @Insert
    suspend fun insert(f: FrameAssetEntity): Long

    @Update
    suspend fun update(f: FrameAssetEntity)

    @Delete
    suspend fun delete(f: FrameAssetEntity)

    @Query("SELECT * FROM frame_assets WHERE id = :id")
    suspend fun get(id: Long): FrameAssetEntity?

    @Query("SELECT * FROM frame_assets ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FrameAssetEntity>>

    @Query("SELECT * FROM frame_assets")
    suspend fun all(): List<FrameAssetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<FrameAssetEntity>)
}

@Dao
interface FrameTemplateDao {
    @Insert
    suspend fun insert(t: FrameTemplateEntity): Long

    @Update
    suspend fun update(t: FrameTemplateEntity)

    @Delete
    suspend fun delete(t: FrameTemplateEntity)

    @Query("SELECT * FROM frame_templates WHERE id = :id")
    suspend fun get(id: Long): FrameTemplateEntity?

    @Query("SELECT * FROM frame_templates ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<FrameTemplateEntity>>

    @Query("SELECT * FROM frame_templates")
    suspend fun all(): List<FrameTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<FrameTemplateEntity>)
}

@Dao
interface ScanSessionDao {
    @Insert
    suspend fun insert(s: ScanSessionEntity): Long

    @Update
    suspend fun update(s: ScanSessionEntity)

    @Query("DELETE FROM scan_sessions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM scan_sessions WHERE active = 1 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestActive(): ScanSessionEntity?

    @Query("SELECT * FROM scan_sessions WHERE id = :id")
    suspend fun get(id: Long): ScanSessionEntity?
}
