package de.frechsack.simplescanner.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("documentId")],
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val position: Int,
    /** Dateiname relativ zu filesDir/documents/<documentId>/ */
    val fileName: String,
    val width: Int,
    val height: Int,
    /** OCR-Wörter als JSON; null = Texterkennung steht noch aus. */
    @ColumnInfo(defaultValue = "NULL") val ocrJson: String? = null,
    /** Reiner Text der Seite, für die Suche. */
    @ColumnInfo(defaultValue = "") val ocrText: String = "",
)

/** Listenzeile der Startseite. */
data class DocumentListItem(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pageCount: Int,
    val coverFileName: String?,
)
