package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ScannerDao {

    @Transaction
    @Query("SELECT * FROM scanned_documents ORDER BY updatedAt DESC")
    fun observeAllDocuments(): Flow<List<DocumentWithPages>>

    @Transaction
    @Query("SELECT * FROM scanned_documents WHERE id = :documentId")
    fun observeDocumentWithPages(documentId: Long): Flow<DocumentWithPages?>

    @Transaction
    @Query("SELECT * FROM scanned_documents WHERE id = :documentId")
    suspend fun getDocumentWithPages(documentId: Long): DocumentWithPages?

    @Query("SELECT * FROM scanned_pages WHERE id = :pageId")
    suspend fun getPageById(pageId: Long): ScannedPageEntity?

    @Query("SELECT * FROM scanned_pages WHERE documentId = :documentId ORDER BY orderIndex ASC")
    suspend fun getPagesForDocument(documentId: Long): List<ScannedPageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: ScannedDocumentEntity): Long

    @Update
    suspend fun updateDocument(document: ScannedDocumentEntity)

    @Query("DELETE FROM scanned_documents WHERE id = :documentId")
    suspend fun deleteDocumentById(documentId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPage(page: ScannedPageEntity): Long

    @Update
    suspend fun updatePage(page: ScannedPageEntity)

    @Update
    suspend fun updatePages(pages: List<ScannedPageEntity>)

    @Query("DELETE FROM scanned_pages WHERE id = :pageId")
    suspend fun deletePageById(pageId: Long)
}

@Database(
    entities = [ScannedDocumentEntity::class, ScannedPageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scannerDao(): ScannerDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "pdf_scanner_studio.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
