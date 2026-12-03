package com.pixelhealth.huaweisync.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EcgDao {
    @Query("SELECT * FROM ecg_records ORDER BY timestampMillis DESC")
    fun observeAllEcg(): Flow<List<EcgEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<EcgEntity>)

    @Query("SELECT COUNT(*) FROM ecg_records")
    suspend fun count(): Int
}
