package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class DocumentSourceType {
    ORIGINAL,
    COPY,
    SCANNED,
    CREATED
}

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val filePath: String,
    val originalUri: String? = null,
    val fileSizeBytes: Long = 0L,
    val pageCount: Int = 0,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val lastModifiedAt: Long = System.currentTimeMillis(),
    val lastPageIndex: Int = 0,
    val isFavorite: Boolean = false,
    val collectionId: Long? = null,
    val sourceType: String = DocumentSourceType.COPY.name,
    val isPasswordProtected: Boolean = false,
    val hasSignatures: Boolean = false,
    val hasSearchableText: Boolean = true,
    val recoveryPath: String? = null,
    val hasUnsavedRecovery: Boolean = false
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorTag: Long = 0xFFC84735L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "annotations")
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val pageIndex: Int,
    val type: String, // HIGHLIGHT, UNDERLINE, STRIKETHROUGH, NOTE, FREEHAND, RECT, CIRCLE, ARROW, TEXTBOX, STAMP, REDACTION, SIGNATURE, MEASUREMENT
    val colorHex: Long = 0xFFFFD54FL,
    val opacity: Float = 0.45f,
    val strokeWidth: Float = 3f,
    val normalizedGeometryJson: String = "{}", // JSON of normalized [0..1] coords/points
    val textContent: String = "",
    val author: String = "Local User",
    val status: String = "OPEN", // OPEN, RESOLVED
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val title: String,
    val pageIndex: Int,
    val orderIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_signatures")
data class SavedSignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val imagePath: String,
    val createdAt: Long = System.currentTimeMillis()
)
