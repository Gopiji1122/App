package com.example.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.example.vision.CleanupStroke
import com.example.vision.ColorFilterMode
import com.example.vision.DocumentCategory
import com.example.vision.DocumentQuad
import com.example.vision.PageAdjustments
import com.example.vision.PageSizePreset
import com.example.vision.PaperProfile

@Entity(tableName = "scanned_documents")
data class ScannedDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val category: String = DocumentCategory.DOCUMENT.name,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val pdfPath: String? = null,
    val coverPath: String? = null,
    val pageCount: Int = 0,
    val fileSizeBytes: Long = 0L
) {
    fun documentCategory(): DocumentCategory =
        runCatching { DocumentCategory.valueOf(category) }.getOrDefault(DocumentCategory.DOCUMENT)
}

@Entity(
    tableName = "scanned_pages",
    foreignKeys = [
        ForeignKey(
            entity = ScannedDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["documentId"])]
)
data class ScannedPageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val documentId: Long,
    val orderIndex: Int,
    val rawImagePath: String,
    val processedImagePath: String,
    val quadSerialized: String = DocumentQuad.defaultCentered().toStorageString(),
    val pageSizePreset: String = PageSizePreset.AUTO.name,
    val rotationDegrees: Int = 0,
    val filterMode: String = ColorFilterMode.AUTO_COLOR.name,
    val detectedPaperProfile: String = PaperProfile.WHITE_PAPER.name,
    val adjustmentsSerialized: String = PageAdjustments().toStorageString(),
    val cleanupStrokesSerialized: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    fun quad(): DocumentQuad = DocumentQuad.fromStorageString(quadSerialized)
    fun pageSize(): PageSizePreset =
        runCatching { PageSizePreset.valueOf(pageSizePreset) }.getOrDefault(PageSizePreset.AUTO)
    fun filter(): ColorFilterMode =
        runCatching { ColorFilterMode.valueOf(filterMode) }.getOrDefault(ColorFilterMode.AUTO_COLOR)
    fun paperProfile(): PaperProfile =
        runCatching { PaperProfile.valueOf(detectedPaperProfile) }.getOrDefault(PaperProfile.WHITE_PAPER)
    fun adjustments(): PageAdjustments = PageAdjustments.fromStorageString(adjustmentsSerialized)
    fun cleanupStrokes(): List<CleanupStroke> = CleanupStroke.deserializeList(cleanupStrokesSerialized)
}

data class DocumentWithPages(
    @Embedded val document: ScannedDocumentEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "documentId"
    )
    val pages: List<ScannedPageEntity>
) {
    fun orderedPages(): List<ScannedPageEntity> = pages.sortedBy { it.orderIndex }
}
