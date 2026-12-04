package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ImportBatchDao {
    @Query("SELECT * FROM import_batches WHERE marketplace = :marketplace AND fingerprint = :fingerprint LIMIT 1")
    fun find(marketplace: String, fingerprint: String): ImportBatchEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(batch: ImportBatchEntity): Long
}
