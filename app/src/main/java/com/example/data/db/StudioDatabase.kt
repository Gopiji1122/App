package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [
        DocumentEntity::class,
        CollectionEntity::class,
        AnnotationEntity::class,
        BookmarkEntity::class,
        SavedSignatureEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun collectionDao(): CollectionDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun signatureDao(): SignatureDao

    companion object {
        @Volatile
        private var INSTANCE: StudioDatabase? = null

        fun getInstance(context: Context): StudioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudioDatabase::class.java,
                    "pdf_studio_local.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class StudioRepository(private val db: StudioDatabase) {
    val allDocuments: Flow<List<DocumentEntity>> = db.documentDao().observeAllDocuments()
    val favoriteDocuments: Flow<List<DocumentEntity>> = db.documentDao().observeFavorites()
    val allCollections: Flow<List<CollectionEntity>> = db.collectionDao().observeCollections()
    val savedSignatures: Flow<List<SavedSignatureEntity>> = db.signatureDao().observeAll()

    suspend fun getDocumentById(id: Long): DocumentEntity? = db.documentDao().getById(id)
    suspend fun getDocumentByPath(path: String): DocumentEntity? = db.documentDao().getByPath(path)
    suspend fun upsertDocument(doc: DocumentEntity): Long = db.documentDao().insert(doc)
    suspend fun updateDocument(doc: DocumentEntity) = db.documentDao().update(doc)
    suspend fun updateReadingPosition(id: Long, pageIndex: Int) = db.documentDao().updateReadingPosition(id, pageIndex)
    suspend fun setFavorite(id: Long, favorite: Boolean) = db.documentDao().setFavorite(id, favorite)
    suspend fun setCollection(id: Long, collectionId: Long?) = db.documentDao().setCollection(id, collectionId)
    suspend fun updateRecovery(id: Long, hasRecovery: Boolean, recoveryPath: String?) =
        db.documentDao().updateRecovery(id, hasRecovery, recoveryPath)
    suspend fun removeDocumentRecord(id: Long) = db.documentDao().deleteById(id)

    suspend fun createCollection(name: String, colorTag: Long): Long =
        db.collectionDao().insert(CollectionEntity(name = name, colorTag = colorTag))
    suspend fun deleteCollection(id: Long) = db.collectionDao().deleteById(id)

    fun observeAnnotations(documentId: Long): Flow<List<AnnotationEntity>> =
        db.annotationDao().observeForDocument(documentId)
    suspend fun getAnnotations(documentId: Long): List<AnnotationEntity> =
        db.annotationDao().getForDocument(documentId)
    suspend fun addAnnotation(annotation: AnnotationEntity): Long = db.annotationDao().insert(annotation)
    suspend fun updateAnnotation(annotation: AnnotationEntity) = db.annotationDao().update(annotation)
    suspend fun deleteAnnotation(id: Long) = db.annotationDao().deleteById(id)
    suspend fun clearAnnotations(documentId: Long) = db.annotationDao().deleteAllForDocument(documentId)

    fun observeBookmarks(documentId: Long): Flow<List<BookmarkEntity>> =
        db.bookmarkDao().observeForDocument(documentId)
    suspend fun addBookmark(bookmark: BookmarkEntity): Long = db.bookmarkDao().insert(bookmark)
    suspend fun updateBookmark(bookmark: BookmarkEntity) = db.bookmarkDao().update(bookmark)
    suspend fun deleteBookmark(id: Long) = db.bookmarkDao().deleteById(id)

    suspend fun addSavedSignature(label: String, imagePath: String): Long =
        db.signatureDao().insert(SavedSignatureEntity(label = label, imagePath = imagePath))
    suspend fun deleteSavedSignature(id: Long) = db.signatureDao().deleteById(id)
}
