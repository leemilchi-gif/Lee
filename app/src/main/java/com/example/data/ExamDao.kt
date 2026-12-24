package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ExamDao {
    @Query("SELECT * FROM exams ORDER BY createdAt DESC")
    fun observeAllExams(): Flow<List<ExamEntity>>

    @Query("SELECT * FROM exams WHERE id = :examId LIMIT 1")
    fun observeExam(examId: Long): Flow<ExamEntity?>

    @Query("SELECT * FROM exams WHERE id = :examId LIMIT 1")
    suspend fun getExamById(examId: Long): ExamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExam(exam: ExamEntity): Long

    @Update
    suspend fun updateExam(exam: ExamEntity)

    @Delete
    suspend fun deleteExam(exam: ExamEntity)

    // --- Answer Keys ---
    @Query("SELECT * FROM answer_keys WHERE examId = :examId ORDER BY examCode ASC")
    fun observeKeysForExam(examId: Long): Flow<List<AnswerKeyEntity>>

    @Query("SELECT * FROM answer_keys WHERE examId = :examId ORDER BY examCode ASC")
    suspend fun getKeysForExam(examId: Long): List<AnswerKeyEntity>

    @Query("SELECT * FROM answer_keys WHERE examId = :examId AND examCode = :examCode LIMIT 1")
    suspend fun getKeyByCode(examId: Long, examCode: String): AnswerKeyEntity?

    @Query("SELECT * FROM answer_keys WHERE id = :keyId LIMIT 1")
    suspend fun getKeyById(keyId: Long): AnswerKeyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKey(key: AnswerKeyEntity): Long

    @Delete
    suspend fun deleteKey(key: AnswerKeyEntity)

    // --- Scan Results ---
    @Query("SELECT * FROM scan_results WHERE examId = :examId ORDER BY scannedAt DESC")
    fun observeScansForExam(examId: Long): Flow<List<ScanResultEntity>>

    @Query("SELECT * FROM scan_results WHERE examId = :examId ORDER BY scannedAt DESC")
    suspend fun getScansForExam(examId: Long): List<ScanResultEntity>

    @Query("SELECT * FROM scan_results WHERE id = :scanId LIMIT 1")
    fun observeScanById(scanId: Long): Flow<ScanResultEntity?>

    @Query("SELECT * FROM scan_results WHERE id = :scanId LIMIT 1")
    suspend fun getScanById(scanId: Long): ScanResultEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(scan: ScanResultEntity): Long

    @Update
    suspend fun updateScan(scan: ScanResultEntity)

    @Delete
    suspend fun deleteScan(scan: ScanResultEntity)

    @Query("SELECT * FROM answer_keys")
    fun observeAllKeys(): Flow<List<AnswerKeyEntity>>

    @Query("SELECT * FROM scan_results")
    fun observeAllScans(): Flow<List<ScanResultEntity>>
}
